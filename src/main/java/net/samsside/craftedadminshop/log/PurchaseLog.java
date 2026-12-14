package net.samsside.craftedadminshop.log;

import net.samsside.craftedadminshop.config.Settings;
import net.samsside.craftedadminshop.store.PurchaseStatus;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * One line per finished purchase (spec §9.8): {@code Purchase #<id> <STATUS>: <player> bought <shop>/<entry> for
 * <plain price>}, to the console when {@code logging.console} and appended to {@code logs/purchases-YYYY-MM-DD.log}
 * (date in the configured zone) when {@code logging.file}. File writes run on the log's own single thread, in order,
 * never on the main thread. {@link #record} is safe from any thread.
 */
public final class PurchaseLog implements AutoCloseable {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ISO_LOCAL_DATE;
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final Pattern FILE = Pattern.compile("purchases-(\\d{4}-\\d{2}-\\d{2})\\.log");

    private final Logger logger;
    private final Path dir;
    private final Supplier<Settings> settings;
    private final Clock clock;
    private final Executor writer;
    private final ExecutorService owned;

    /** Writes on its own daemon thread; {@link #close} shuts it down. */
    public PurchaseLog(Logger logger, Path logsDir, Supplier<Settings> settings, Clock clock) {
        this(logger, logsDir, settings, clock, Executors.newSingleThreadExecutor(runnable -> {
            Thread thread = new Thread(runnable, "CraftedAdminShop-purchase-log");
            thread.setDaemon(true);
            return thread;
        }), true);
    }

    /** Writes on {@code writer} (tests pass {@code Runnable::run}). */
    public PurchaseLog(Logger logger, Path logsDir, Supplier<Settings> settings, Clock clock, Executor writer) {
        this(logger, logsDir, settings, clock, writer, false);
    }

    private PurchaseLog(Logger logger, Path logsDir, Supplier<Settings> settings, Clock clock, Executor writer,
                        boolean own) {
        this.logger = Objects.requireNonNull(logger, "logger");
        this.dir = Objects.requireNonNull(logsDir, "logsDir");
        this.settings = Objects.requireNonNull(settings, "settings");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.writer = Objects.requireNonNull(writer, "writer");
        this.owned = own ? (ExecutorService) writer : null;
    }

    /** {@code Purchase #12 COMPLETE: Steve bought shards/tag_apex for 28 shards}; an id of 0 or less shows as {@code ?}. */
    public static String line(long id, PurchaseStatus status, String player, String shop, String entry,
                              String pricePlain) {
        return "Purchase #" + (id > 0 ? Long.toString(id) : "?") + " " + status + ": " + player + " bought " + shop
                + "/" + entry + " for " + pricePlain;
    }

    /** The daily file for {@code date}: {@code <dir>/purchases-YYYY-MM-DD.log}. */
    public static Path fileFor(Path dir, LocalDate date) {
        return dir.resolve("purchases-" + DAY.format(date) + ".log");
    }

    /** Logs one finished purchase. Any thread. */
    public void record(long id, PurchaseStatus status, String player, String shop, String entry, String pricePlain) {
        Settings current = settings.get();
        String text = line(id, status, player, shop, entry, pricePlain);
        if (current.logConsole()) {
            logger.info(text);
        }
        if (current.logFile()) {
            ZonedDateTime now = ZonedDateTime.now(clock.withZone(current.zone()));
            Path file = fileFor(dir, now.toLocalDate());
            String stamped = STAMP.format(now) + " " + text + System.lineSeparator();
            try {
                writer.execute(() -> append(file, stamped, text));
            } catch (RuntimeException e) {
                logger.log(Level.WARNING, "Could not queue the purchase log line: " + text, e);
            }
        }
    }

    private void append(Path file, String stamped, String text) {
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, stamped, StandardCharsets.UTF_8, StandardOpenOption.CREATE,
                    StandardOpenOption.APPEND);
        } catch (IOException | RuntimeException e) {
            logger.log(Level.WARNING, "Could not write " + file.getFileName() + ": " + text, e);
        }
    }

    /**
     * Deletes daily files older than {@code logging.keep-days} (dated before today minus keep-days, in the configured
     * zone). Runs on the log thread; call once at enable. Completes with how many files were deleted.
     */
    public CompletableFuture<Integer> pruneOldFiles() {
        Settings current = settings.get();
        LocalDate today = LocalDate.now(clock.withZone(current.zone()));
        LocalDate oldestKept = today.minusDays(current.logKeepDays());
        CompletableFuture<Integer> result = new CompletableFuture<>();
        try {
            writer.execute(() -> {
                try {
                    result.complete(deleteBefore(dir, oldestKept, logger));
                } catch (RuntimeException e) {
                    result.completeExceptionally(e);
                }
            });
        } catch (RuntimeException e) {
            result.completeExceptionally(e);
        }
        return result;
    }

    /** Deletes {@code purchases-YYYY-MM-DD.log} files dated before {@code oldestKept}; other files are left alone. */
    static int deleteBefore(Path dir, LocalDate oldestKept, Logger logger) {
        if (!Files.isDirectory(dir)) {
            return 0;
        }
        int deleted = 0;
        try (DirectoryStream<Path> files = Files.newDirectoryStream(dir, "purchases-*.log")) {
            for (Path file : files) {
                Matcher matcher = FILE.matcher(file.getFileName().toString());
                if (!matcher.matches()) {
                    continue;
                }
                LocalDate date;
                try {
                    date = LocalDate.parse(matcher.group(1), DAY);
                } catch (DateTimeParseException notADate) {
                    continue;
                }
                if (date.isBefore(oldestKept)) {
                    try {
                        Files.deleteIfExists(file);
                        deleted++;
                    } catch (IOException e) {
                        logger.log(Level.WARNING, "Could not delete old purchase log " + file.getFileName(), e);
                    }
                }
            }
        } catch (IOException e) {
            logger.log(Level.WARNING, "Could not list the purchase logs in " + dir, e);
        }
        if (deleted > 0) {
            logger.info("Deleted " + deleted + " purchase log file(s) older than " + oldestKept + ".");
        }
        return deleted;
    }

    /** Finishes queued writes (up to 5 seconds) and stops the log thread. */
    @Override
    public void close() {
        if (owned == null) {
            return;
        }
        owned.shutdown();
        try {
            if (!owned.awaitTermination(5, TimeUnit.SECONDS)) {
                logger.warning("Purchase log writes did not finish within 5 seconds; some lines may be missing.");
                owned.shutdownNow();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            owned.shutdownNow();
        }
    }
}
