package net.samsside.craftedadminshop.store;

import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * The SQLite file ({@code data.db}): one connection owned by one single-thread executor ("CraftedAdminShop-DB").
 * Work runs in the order it was submitted (FIFO), so writes land in the order they were queued, and nothing
 * else ever touches the {@link Connection}. WAL, {@code busy_timeout=5000}, foreign keys on.
 *
 * <p>The main thread never waits on {@link #submit}: it gets a future and hops back with the scheduler.
 * {@link #open} and {@link #close} block and belong in {@code onEnable} / {@code onDisable} only.
 */
public final class Database implements AutoCloseable {

    /** A unit of work run on the database thread with the one connection. */
    @FunctionalInterface
    public interface SqlWork<T> {
        T run(Connection connection) throws SQLException;
    }

    private static final long CLOSE_WAIT_SECONDS = 5;

    private final Logger logger;
    private final ExecutorService executor;
    private final Connection connection;
    private volatile boolean closed;

    private Database(Logger logger, ExecutorService executor, Connection connection) {
        this.logger = logger;
        this.executor = executor;
        this.connection = connection;
    }

    /**
     * Opens (creating if needed) the file, sets the pragmas and migrates the schema, all on the database
     * thread; the caller waits for that (enable only).
     *
     * @throws SQLException when the file can't be opened or migrated; nothing is left running
     */
    public static Database open(File file, Logger logger) throws SQLException {
        ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "CraftedAdminShop-DB");
            t.setDaemon(true);
            return t;
        });
        try {
            Connection c = executor.submit(() -> connect(file, logger)).get();
            logger.info("Opened database " + file.getName() + " (schema v" + SchemaMigrator.CURRENT_VERSION + ")");
            return new Database(logger, executor, c);
        } catch (ExecutionException e) {
            executor.shutdownNow();
            Throwable cause = e.getCause();
            if (cause instanceof SQLException sql) throw sql;
            throw new SQLException("Opening database " + file.getAbsolutePath() + " failed", cause);
        } catch (InterruptedException e) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
            throw new SQLException("Interrupted while opening database " + file.getAbsolutePath(), e);
        }
    }

    private static Connection connect(File file, Logger logger) throws SQLException {
        File parent = file.getAbsoluteFile().getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
            throw new SQLException("Could not create folder " + parent);
        }
        Connection c = DriverManager.getConnection("jdbc:sqlite:" + file.getAbsolutePath());
        try {
            try (Statement st = c.createStatement()) {
                st.execute("PRAGMA busy_timeout=5000");
                st.execute("PRAGMA journal_mode=WAL");
                st.execute("PRAGMA foreign_keys=ON");
            }
            SchemaMigrator.migrate(c, logger);
            return c;
        } catch (SQLException e) {
            try {
                c.close();
            } catch (SQLException closeError) {
                e.addSuppressed(closeError);
            }
            throw e;
        }
    }

    /**
     * Queues work on the database thread. The future completes on that thread: hop back to the main thread
     * before touching Bukkit. After {@link #close} the future fails with {@link IllegalStateException}.
     */
    public <T> CompletableFuture<T> submit(SqlWork<T> work) {
        if (closed) return CompletableFuture.failedFuture(new IllegalStateException("database is closed"));
        try {
            return CompletableFuture.supplyAsync(() -> {
                try {
                    return work.run(connection);
                } catch (SQLException e) {
                    throw new CompletionException(e);
                }
            }, executor);
        } catch (RejectedExecutionException e) {
            return CompletableFuture.failedFuture(new IllegalStateException("database is closed", e));
        }
    }

    /**
     * Runs work inside one transaction: committed if it returns, rolled back if it throws (SQL or runtime).
     * Use for every change that must land together (a debit and its ledger row).
     */
    public <T> CompletableFuture<T> transaction(SqlWork<T> work) {
        return submit(c -> inTransaction(c, work));
    }

    static <T> T inTransaction(Connection c, SqlWork<T> work) throws SQLException {
        boolean auto = c.getAutoCommit();
        c.setAutoCommit(false);
        try {
            T result = work.run(c);
            c.commit();
            return result;
        } catch (SQLException | RuntimeException e) {
            try {
                c.rollback();
            } catch (SQLException rollbackError) {
                e.addSuppressed(rollbackError);
            }
            throw e;
        } finally {
            c.setAutoCommit(auto);
        }
    }

    public boolean isClosed() {
        return closed;
    }

    /**
     * Stops taking work, lets everything already queued finish (up to 5 s), then closes the connection on the
     * database thread. Blocks the caller: {@code onDisable} only. Safe to call twice.
     */
    @Override
    public void close() {
        if (closed) return;
        closed = true;
        CompletableFuture<Void> closing = CompletableFuture.runAsync(() -> {
            try {
                connection.close();
            } catch (SQLException e) {
                logger.log(Level.SEVERE, "Closing the database connection failed", e);
            }
        }, executor);
        executor.shutdown();
        try {
            closing.get(CLOSE_WAIT_SECONDS, TimeUnit.SECONDS);
            executor.awaitTermination(1, TimeUnit.SECONDS);
            logger.info("Closed database");
        } catch (TimeoutException e) {
            List<Runnable> dropped = executor.shutdownNow();
            logger.severe("Database work did not finish within " + CLOSE_WAIT_SECONDS + " s; " + dropped.size()
                    + " queued task(s) dropped and the connection left to the JVM. Unfinished purchases become"
                    + " REVIEW at the next start.");
        } catch (ExecutionException e) {
            logger.log(Level.SEVERE, "Closing the database failed", e.getCause());
        } catch (InterruptedException e) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
            logger.log(Level.WARNING, "Interrupted while closing the database", e);
        }
    }
}
