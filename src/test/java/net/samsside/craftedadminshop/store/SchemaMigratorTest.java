package net.samsside.craftedadminshop.store;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SchemaMigratorTest {

    private static final Logger LOG = Logger.getLogger("SchemaMigratorTest");

    private static Path freshFile(String prefix) throws Exception {
        Path dir = Path.of("target", "test-db");
        Files.createDirectories(dir);
        Path file = Files.createTempFile(dir, prefix, ".db");
        Files.delete(file);
        return file;
    }

    private static boolean tableExists(Connection c, String name) throws SQLException {
        try (Statement st = c.createStatement();
             ResultSet rs = st.executeQuery("SELECT name FROM sqlite_master WHERE type='table' AND name='" + name + "'")) {
            return rs.next();
        }
    }

    @Test
    void failedStepRollsBackSchemaAndVersion() throws Exception {
        Path file = freshFile("migrate-fail");
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + file.toAbsolutePath())) {
            // A stray index name makes the v1 step fail half-way, after purchases was created.
            try (Statement st = c.createStatement()) {
                st.execute("CREATE TABLE other (x INTEGER)");
                st.execute("CREATE INDEX purchases_entry ON other(x)");
            }
            assertThrows(SQLException.class, () -> SchemaMigrator.migrate(c, LOG));
            assertFalse(tableExists(c, "purchases"), "the half-done step was rolled back");
            try (Statement st = c.createStatement();
                 ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM schema_version")) {
                rs.next();
                assertEquals(0, rs.getInt(1), "version not bumped");
            }
            // Fix the cause and it migrates cleanly.
            try (Statement st = c.createStatement()) {
                st.execute("DROP INDEX purchases_entry");
            }
            assertEquals(SchemaMigrator.CURRENT_VERSION, SchemaMigrator.migrate(c, LOG));
            assertEquals(SchemaMigrator.CURRENT_VERSION, SchemaMigrator.migrate(c, LOG), "second run is a no-op");
        } finally {
            Files.deleteIfExists(file);
        }
    }

    @Test
    void newerSchemaIsRefused() throws Exception {
        Path file = freshFile("migrate-newer");
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + file.toAbsolutePath())) {
            try (Statement st = c.createStatement()) {
                st.execute("CREATE TABLE schema_version (version INTEGER NOT NULL)");
                st.execute("INSERT INTO schema_version VALUES (" + (SchemaMigrator.CURRENT_VERSION + 1) + ")");
            }
            assertThrows(SQLException.class, () -> SchemaMigrator.migrate(c, LOG));
        } finally {
            Files.deleteIfExists(file);
        }
    }
}
