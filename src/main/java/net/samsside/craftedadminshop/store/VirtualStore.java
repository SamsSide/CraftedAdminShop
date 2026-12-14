package net.samsside.craftedadminshop.store;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Balances of {@code virtual} currencies ({@code virtual_balances}) and their ledger ({@code virtual_ledger}).
 * Whole numbers only. Every change is one transaction holding the balance change and its ledger row;
 * a balance can never go below zero ({@code CHECK (balance >= 0)} and a conditional debit) or overflow.
 *
 * <p>Every method returns a future completed on the database thread. Bad arguments (amount out of range,
 * blank currency) give a future failed with {@link IllegalArgumentException}; nothing is written.
 */
public final class VirtualStore {

    private final Database db;
    private final Clock clock;

    public VirtualStore(Database db) {
        this(db, Clock.systemUTC());
    }

    public VirtualStore(Database db, Clock clock) {
        this.db = Objects.requireNonNull(db, "db");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /** The balance, 0 when the player has never held this currency. */
    public CompletableFuture<Long> balance(String currency, UUID player) {
        IllegalArgumentException bad = check(currency, player, 0, 0, "-", "-");
        if (bad != null) return CompletableFuture.failedFuture(bad);
        return db.submit(c -> read(c, currency, player));
    }

    /**
     * Takes {@code amount} (≥ 1) if the balance covers it: one conditional UPDATE plus a ledger row, in one
     * transaction. True when paid; false when the balance is too low (nothing written).
     */
    public CompletableFuture<Boolean> debit(String currency, UUID player, long amount, String reason, String actor) {
        IllegalArgumentException bad = check(currency, player, amount, 1, reason, actor);
        if (bad != null) return CompletableFuture.failedFuture(bad);
        long now = clock.millis();
        return db.transaction(c -> {
            try (PreparedStatement ps = c.prepareStatement("UPDATE virtual_balances SET balance = balance - ? "
                    + "WHERE currency_id = ? AND player_uuid = ? AND balance >= ?")) {
                ps.setLong(1, amount);
                ps.setString(2, currency);
                ps.setString(3, player.toString());
                ps.setLong(4, amount);
                if (ps.executeUpdate() != 1) return false;
            }
            ledger(c, currency, player, -amount, read(c, currency, player), reason, actor, now);
            return true;
        });
    }

    /**
     * Adds {@code amount} (≥ 1): an upsert plus a ledger row, in one transaction. Returns the new balance.
     * Fails with {@link ArithmeticException} (nothing written) if the balance would pass {@link Long#MAX_VALUE}.
     */
    public CompletableFuture<Long> credit(String currency, UUID player, long amount, String reason, String actor) {
        IllegalArgumentException bad = check(currency, player, amount, 1, reason, actor);
        if (bad != null) return CompletableFuture.failedFuture(bad);
        long now = clock.millis();
        return db.transaction(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "INSERT INTO virtual_balances (currency_id, player_uuid, balance) VALUES (?, ?, ?) "
                            + "ON CONFLICT (currency_id, player_uuid) DO UPDATE "
                            + "SET balance = balance + excluded.balance WHERE balance <= ?")) {
                ps.setString(1, currency);
                ps.setString(2, player.toString());
                ps.setLong(3, amount);
                ps.setLong(4, Long.MAX_VALUE - amount);
                if (ps.executeUpdate() != 1) {
                    throw new ArithmeticException("Crediting " + amount + " " + currency + " to " + player
                            + " would overflow the balance");
                }
            }
            long after = read(c, currency, player);
            ledger(c, currency, player, amount, after, reason, actor, now);
            return after;
        });
    }

    /**
     * Sets the balance to {@code amount} (≥ 0), writing a ledger row with the difference (even 0: the
     * admin action is still recorded). Returns the new balance.
     */
    public CompletableFuture<Long> set(String currency, UUID player, long amount, String reason, String actor) {
        IllegalArgumentException bad = check(currency, player, amount, 0, reason, actor);
        if (bad != null) return CompletableFuture.failedFuture(bad);
        long now = clock.millis();
        return db.transaction(c -> {
            long before = read(c, currency, player);
            try (PreparedStatement ps = c.prepareStatement(
                    "INSERT INTO virtual_balances (currency_id, player_uuid, balance) VALUES (?, ?, ?) "
                            + "ON CONFLICT (currency_id, player_uuid) DO UPDATE SET balance = excluded.balance")) {
                ps.setString(1, currency);
                ps.setString(2, player.toString());
                ps.setLong(3, amount);
                ps.executeUpdate();
            }
            ledger(c, currency, player, amount - before, amount, reason, actor, now);
            return amount;
        });
    }

    private static long read(Connection c, String currency, UUID player) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT balance FROM virtual_balances WHERE currency_id = ? AND player_uuid = ?")) {
            ps.setString(1, currency);
            ps.setString(2, player.toString());
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getLong(1) : 0L;
            }
        }
    }

    private static void ledger(Connection c, String currency, UUID player, long delta, long after, String reason,
                               String actor, long now) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO virtual_ledger (currency_id, player_uuid, delta, balance_after, reason, actor, created_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?)")) {
            ps.setString(1, currency);
            ps.setString(2, player.toString());
            ps.setLong(3, delta);
            ps.setLong(4, after);
            ps.setString(5, reason);
            ps.setString(6, actor);
            ps.setLong(7, now);
            ps.executeUpdate();
        }
    }

    private static IllegalArgumentException check(String currency, UUID player, long amount, long min,
                                                  String reason, String actor) {
        if (currency == null || currency.isBlank()) return new IllegalArgumentException("blank currency id");
        if (player == null) return new IllegalArgumentException("no player");
        if (amount < min) return new IllegalArgumentException("amount " + amount + " below " + min);
        if (reason == null || actor == null) return new IllegalArgumentException("reason and actor are required");
        return null;
    }
}
