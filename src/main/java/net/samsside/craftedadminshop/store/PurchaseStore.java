package net.samsside.craftedadminshop.store;

import net.samsside.craftedadminshop.limit.Counts;
import net.samsside.craftedadminshop.limit.EntryKey;
import net.samsside.craftedadminshop.limit.LimitWindow;
import net.samsside.craftedadminshop.limit.Period;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * The {@code purchases} table: one row per purchase, the source of history, review and limit counts.
 * Every method returns a future completed on the database thread.
 *
 * <p>Limits are counted from these rows (status PENDING, CHARGED, COMPLETE or REVIEW with
 * {@code counts_limit = 1}), never from a separate counter.
 */
public final class PurchaseStore {

    /** {@code /cas review} page size (spec §3). */
    public static final int REVIEW_PAGE_SIZE = 10;

    /** Detail written by {@link #markStaleAsReview()}, followed by the status the row was left in. */
    public static final String STALE_DETAIL = "found unfinished at startup";

    private static final String COLUMNS = "id, player_uuid, player_name, shop_id, entry_id, item_name, currency_id, "
            + "price, status, detail, counts_limit, created_at, updated_at";

    /** {@code status IN ('PENDING','CHARGED','COMPLETE','REVIEW')}, built from the enum (no user input). */
    private static final String COUNTING_SQL = inList(PurchaseStatus.COUNTING);

    private final Database db;
    private final Clock clock;

    public PurchaseStore(Database db) {
        this(db, Clock.systemUTC());
    }

    public PurchaseStore(Database db, Clock clock) {
        this.db = Objects.requireNonNull(db, "db");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /**
     * Inserts a row and returns its id. The row's {@code id} is ignored. Callers write PENDING before an
     * async charge, or COMPLETE for an item-currency purchase that finished in the tick.
     */
    public CompletableFuture<Long> insert(PurchaseRow row) {
        Objects.requireNonNull(row, "row");
        return db.submit(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "INSERT INTO purchases (player_uuid, player_name, shop_id, entry_id, item_name, currency_id, "
                            + "price, status, detail, counts_limit, created_at, updated_at) "
                            + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                    Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, row.playerUuid().toString());
                ps.setString(2, row.playerName());
                ps.setString(3, row.shopId());
                ps.setString(4, row.entryId());
                ps.setString(5, row.itemName());
                ps.setString(6, row.currencyId());
                ps.setLong(7, row.price());
                ps.setString(8, row.status().name());
                ps.setString(9, row.detail());
                ps.setInt(10, row.countsLimit() ? 1 : 0);
                ps.setLong(11, row.createdAt());
                ps.setLong(12, row.updatedAt());
                ps.executeUpdate();
                try (ResultSet keys = ps.getGeneratedKeys()) {
                    if (!keys.next()) throw new SQLException("No id returned for purchase insert");
                    return keys.getLong(1);
                }
            }
        });
    }

    /**
     * Sets a row's status and detail ({@code null} keeps the current detail) and stamps {@code updated_at}.
     * Fails with {@link IllegalArgumentException} when there is no such row.
     */
    public CompletableFuture<Void> updateStatus(long id, PurchaseStatus status, String detail) {
        Objects.requireNonNull(status, "status");
        long now = clock.millis();
        return db.submit(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "UPDATE purchases SET status = ?, detail = COALESCE(?, detail), updated_at = ? WHERE id = ?")) {
                ps.setString(1, status.name());
                ps.setString(2, detail);
                ps.setLong(3, now);
                ps.setLong(4, id);
                if (ps.executeUpdate() != 1) throw new IllegalArgumentException("No purchase #" + id);
            }
            return null;
        });
    }

    /**
     * Moves a row from {@code expected} to {@code next} only if it is still {@code expected}, in one statement.
     * True when this call made the change; false when the row is missing or someone else changed it first
     * (two staff resolving the same purchase: only one refund).
     */
    public CompletableFuture<Boolean> updateStatusIf(long id, PurchaseStatus expected, PurchaseStatus next,
                                                     String detail) {
        Objects.requireNonNull(expected, "expected");
        Objects.requireNonNull(next, "next");
        long now = clock.millis();
        return db.submit(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "UPDATE purchases SET status = ?, detail = COALESCE(?, detail), updated_at = ? "
                            + "WHERE id = ? AND status = ?")) {
                ps.setString(1, next.name());
                ps.setString(2, detail);
                ps.setLong(3, now);
                ps.setLong(4, id);
                ps.setString(5, expected.name());
                return ps.executeUpdate() == 1;
            }
        });
    }

    /** A player's purchases, newest first. {@code page} starts at 1 (values below 1 read as 1). */
    public CompletableFuture<List<PurchaseRow>> history(UUID player, int page, int size) {
        Objects.requireNonNull(player, "player");
        if (size < 1) throw new IllegalArgumentException("page size " + size);
        long offset = (long) (Math.max(page, 1) - 1) * size;
        return db.submit(c -> {
            try (PreparedStatement ps = c.prepareStatement("SELECT " + COLUMNS + " FROM purchases "
                    + "WHERE player_uuid = ? ORDER BY created_at DESC, id DESC LIMIT ? OFFSET ?")) {
                ps.setString(1, player.toString());
                ps.setInt(2, size);
                ps.setLong(3, offset);
                return readRows(ps);
            }
        });
    }

    /** How many purchases a player has (for history page counts). */
    public CompletableFuture<Integer> count(UUID player) {
        Objects.requireNonNull(player, "player");
        return db.submit(c -> {
            try (PreparedStatement ps = c.prepareStatement("SELECT COUNT(*) FROM purchases WHERE player_uuid = ?")) {
                ps.setString(1, player.toString());
                return singleInt(ps);
            }
        });
    }

    /** Purchases in REVIEW, oldest first, {@link #REVIEW_PAGE_SIZE} a page. {@code page} starts at 1. */
    public CompletableFuture<List<PurchaseRow>> inReview(int page) {
        long offset = (long) (Math.max(page, 1) - 1) * REVIEW_PAGE_SIZE;
        return db.submit(c -> {
            try (PreparedStatement ps = c.prepareStatement("SELECT " + COLUMNS + " FROM purchases "
                    + "WHERE status = ? ORDER BY id ASC LIMIT ? OFFSET ?")) {
                ps.setString(1, PurchaseStatus.REVIEW.name());
                ps.setInt(2, REVIEW_PAGE_SIZE);
                ps.setLong(3, offset);
                return readRows(ps);
            }
        });
    }

    /** How many purchases are in REVIEW (for review page counts). */
    public CompletableFuture<Integer> reviewCount() {
        return db.submit(c -> {
            try (PreparedStatement ps = c.prepareStatement("SELECT COUNT(*) FROM purchases WHERE status = ?")) {
                ps.setString(1, PurchaseStatus.REVIEW.name());
                return singleInt(ps);
            }
        });
    }

    public CompletableFuture<Optional<PurchaseRow>> get(long id) {
        return db.submit(c -> {
            try (PreparedStatement ps = c.prepareStatement("SELECT " + COLUMNS + " FROM purchases WHERE id = ?")) {
                ps.setLong(1, id);
                List<PurchaseRow> rows = readRows(ps);
                return rows.isEmpty() ? Optional.<PurchaseRow>empty() : Optional.of(rows.getFirst());
            }
        });
    }

    /**
     * At enable: every PENDING or CHARGED row (a crash or a disable that didn't wait it out) becomes REVIEW,
     * detail {@code "found unfinished at startup (was <STATUS>)"} followed by any earlier detail. Returns how
     * many rows moved. Run it before any purchase can start.
     */
    public CompletableFuture<Integer> markStaleAsReview() {
        long now = clock.millis();
        return db.submit(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "UPDATE purchases SET "
                            + "detail = ? || ' (was ' || status || ')' "
                            + "|| CASE WHEN detail IS NULL OR detail = '' THEN '' ELSE '; ' || detail END, "
                            + "status = ?, updated_at = ? "
                            + "WHERE " + inList(PurchaseStatus.UNFINISHED))) {
                ps.setString(1, STALE_DETAIL);
                ps.setString(2, PurchaseStatus.REVIEW.name());
                ps.setLong(3, now);
                return ps.executeUpdate();
            }
        });
    }

    /**
     * A player's limit counts for the given entries, per period, as of {@code now}. Entries with no counting
     * purchases read as 0.
     */
    public CompletableFuture<Counts> countsForPlayer(UUID player, Collection<EntryKey> keys, LimitWindow window,
                                                     Instant now) {
        Objects.requireNonNull(player, "player");
        Set<EntryKey> wanted = Set.copyOf(keys);
        long[] starts = starts(window, now);
        return db.submit(c -> {
            Counts.Builder out = Counts.builder(now);
            if (wanted.isEmpty()) return out.build();
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT shop_id, entry_id, "
                            + "SUM(created_at >= ?), SUM(created_at >= ?), SUM(created_at >= ?), COUNT(*) "
                            + "FROM purchases WHERE player_uuid = ? AND counts_limit = 1 AND " + COUNTING_SQL + " "
                            + "GROUP BY shop_id, entry_id")) {
                ps.setLong(1, starts[0]);
                ps.setLong(2, starts[1]);
                ps.setLong(3, starts[2]);
                ps.setString(4, player.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        EntryKey key = new EntryKey(rs.getString(1), rs.getString(2));
                        if (wanted.contains(key)) put(out, key, rs, 3);
                    }
                }
            }
            return out.build();
        });
    }

    /** Everyone's limit counts for the given entries (global stock), per period, as of {@code now}. */
    public CompletableFuture<Counts> globalCounts(Collection<EntryKey> keys, LimitWindow window, Instant now) {
        List<EntryKey> wanted = List.copyOf(new HashSet<>(keys));
        long[] starts = starts(window, now);
        return db.submit(c -> {
            Counts.Builder out = Counts.builder(now);
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT SUM(created_at >= ?), SUM(created_at >= ?), SUM(created_at >= ?), COUNT(*) "
                            + "FROM purchases WHERE shop_id = ? AND entry_id = ? AND counts_limit = 1 AND "
                            + COUNTING_SQL)) {
                for (EntryKey key : wanted) {
                    ps.setLong(1, starts[0]);
                    ps.setLong(2, starts[1]);
                    ps.setLong(3, starts[2]);
                    ps.setString(4, key.shop());
                    ps.setString(5, key.entry());
                    try (ResultSet rs = ps.executeQuery()) {
                        if (rs.next()) put(out, key, rs, 1);
                    }
                }
            }
            return out.build();
        });
    }

    /**
     * {@code /cas limits reset}: the player's past purchases of the entry stop counting towards its limits
     * ({@code counts_limit = 0}); history is kept. Returns how many rows changed.
     */
    public CompletableFuture<Integer> resetLimits(UUID player, String shop, String entry) {
        Objects.requireNonNull(player, "player");
        Objects.requireNonNull(shop, "shop");
        Objects.requireNonNull(entry, "entry");
        long now = clock.millis();
        return db.submit(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "UPDATE purchases SET counts_limit = 0, updated_at = ? "
                            + "WHERE player_uuid = ? AND shop_id = ? AND entry_id = ? AND counts_limit = 1")) {
                ps.setLong(1, now);
                ps.setString(2, player.toString());
                ps.setString(3, shop);
                ps.setString(4, entry);
                return ps.executeUpdate();
            }
        });
    }

    // ---- helpers ----

    private static long[] starts(LimitWindow window, Instant now) {
        Objects.requireNonNull(window, "window");
        Objects.requireNonNull(now, "now");
        return new long[] {
                window.start(Period.DAY, now).toEpochMilli(),
                window.start(Period.WEEK, now).toEpochMilli(),
                window.start(Period.MONTH, now).toEpochMilli()};
    }

    /** Reads DAY, WEEK, MONTH, TOTAL from four consecutive columns starting at {@code col}. */
    private static void put(Counts.Builder out, EntryKey key, ResultSet rs, int col) throws SQLException {
        out.set(key, Period.DAY, rs.getLong(col));
        out.set(key, Period.WEEK, rs.getLong(col + 1));
        out.set(key, Period.MONTH, rs.getLong(col + 2));
        out.set(key, Period.TOTAL, rs.getLong(col + 3));
    }

    private static String inList(Set<PurchaseStatus> statuses) {
        StringBuilder sb = new StringBuilder("status IN (");
        statuses.stream().sorted().forEach(s -> sb.append('\'').append(s.name()).append("',"));
        sb.setCharAt(sb.length() - 1, ')');
        return sb.toString();
    }

    private static int singleInt(PreparedStatement ps) throws SQLException {
        try (ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getInt(1) : 0;
        }
    }

    private static List<PurchaseRow> readRows(PreparedStatement ps) throws SQLException {
        List<PurchaseRow> rows = new ArrayList<>();
        try (ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                rows.add(new PurchaseRow(
                        rs.getLong("id"),
                        UUID.fromString(rs.getString("player_uuid")),
                        rs.getString("player_name"),
                        rs.getString("shop_id"),
                        rs.getString("entry_id"),
                        rs.getString("item_name"),
                        rs.getString("currency_id"),
                        rs.getLong("price"),
                        PurchaseStatus.valueOf(rs.getString("status")),
                        rs.getString("detail"),
                        rs.getInt("counts_limit") != 0,
                        rs.getLong("created_at"),
                        rs.getLong("updated_at")));
            }
        }
        return rows;
    }
}
