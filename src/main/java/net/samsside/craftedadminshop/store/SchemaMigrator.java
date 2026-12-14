package net.samsside.craftedadminshop.store;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.logging.Logger;

/**
 * Brings {@code data.db} up to {@link #CURRENT_VERSION}. The version lives in a one-row
 * {@code schema_version} table. Each step runs in its own transaction with the version bump inside it,
 * so a failed step leaves both the schema and the version as they were (SQLite DDL is transactional).
 *
 * <p>Steps are append-only: never edit a released step, add the next one.
 */
public final class SchemaMigrator {

    /** Step {@code i} takes the schema from version {@code i} to {@code i + 1}. */
    private static final List<List<String>> STEPS = List.of(
            // v0 -> v1: spec §6.
            List.of(
                    """
                    CREATE TABLE purchases (
                      id            INTEGER PRIMARY KEY AUTOINCREMENT,
                      player_uuid   TEXT NOT NULL,
                      player_name   TEXT NOT NULL,
                      shop_id       TEXT NOT NULL,
                      entry_id      TEXT NOT NULL,
                      item_name     TEXT NOT NULL,
                      currency_id   TEXT NOT NULL,
                      price         INTEGER NOT NULL,
                      status        TEXT NOT NULL,
                      detail        TEXT,
                      counts_limit  INTEGER NOT NULL DEFAULT 1,
                      created_at    INTEGER NOT NULL,
                      updated_at    INTEGER NOT NULL
                    )""",
                    "CREATE INDEX purchases_player ON purchases(player_uuid, shop_id, entry_id, created_at)",
                    "CREATE INDEX purchases_entry  ON purchases(shop_id, entry_id, created_at)",
                    "CREATE INDEX purchases_status ON purchases(status)",
                    """
                    CREATE TABLE virtual_balances (
                      currency_id TEXT NOT NULL, player_uuid TEXT NOT NULL,
                      balance INTEGER NOT NULL CHECK (balance >= 0),
                      PRIMARY KEY (currency_id, player_uuid))""",
                    """
                    CREATE TABLE virtual_ledger (
                      id INTEGER PRIMARY KEY AUTOINCREMENT, currency_id TEXT NOT NULL, player_uuid TEXT NOT NULL,
                      delta INTEGER NOT NULL, balance_after INTEGER NOT NULL, reason TEXT NOT NULL, actor TEXT NOT NULL,
                      created_at INTEGER NOT NULL)"""));

    public static final int CURRENT_VERSION = STEPS.size();

    private SchemaMigrator() {
    }

    /**
     * Migrates on the given connection (the database thread) and returns the resulting version.
     *
     * @throws SQLException when a step fails (rolled back) or the file is newer than this plugin knows
     */
    public static int migrate(Connection c, Logger logger) throws SQLException {
        try (Statement st = c.createStatement()) {
            st.execute("CREATE TABLE IF NOT EXISTS schema_version (version INTEGER NOT NULL)");
        }
        int version = readVersion(c);
        if (version > CURRENT_VERSION) {
            throw new SQLException("data.db is at schema version " + version + " but this plugin only knows up to "
                    + CURRENT_VERSION + "; refusing to touch it (was a newer CraftedAdminShop installed?)");
        }
        while (version < CURRENT_VERSION) {
            int target = version + 1;
            boolean auto = c.getAutoCommit();
            c.setAutoCommit(false);
            try (Statement st = c.createStatement()) {
                for (String sql : STEPS.get(version)) {
                    st.execute(sql);
                }
                st.execute("DELETE FROM schema_version");
                try (PreparedStatement ps = c.prepareStatement("INSERT INTO schema_version (version) VALUES (?)")) {
                    ps.setInt(1, target);
                    ps.executeUpdate();
                }
                c.commit();
            } catch (SQLException e) {
                c.rollback();
                throw new SQLException("Database migration to v" + target + " failed and was rolled back", e);
            } finally {
                c.setAutoCommit(auto);
            }
            version = target;
            logger.info("Migrated database to v" + version);
        }
        return version;
    }

    private static int readVersion(Connection c) throws SQLException {
        try (Statement st = c.createStatement();
             ResultSet rs = st.executeQuery("SELECT MAX(version) FROM schema_version")) {
            return rs.next() ? rs.getInt(1) : 0; // MAX over no rows is NULL -> getInt gives 0
        }
    }
}
