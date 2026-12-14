package net.samsside.craftedadminshop.store;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.logging.Logger;

/** A throwaway SQLite file under {@code target/test-db/}, opened through {@link Database#open}. */
final class TempDb implements AutoCloseable {

    final File file;
    final Database db;

    private TempDb(File file, Database db) {
        this.file = file;
        this.db = db;
    }

    static TempDb open(String prefix) throws Exception {
        Path dir = Path.of("target", "test-db");
        Files.createDirectories(dir);
        File file = Files.createTempFile(dir, prefix, ".db").toFile();
        // An empty file is a valid empty SQLite database, but start from nothing to exercise creation.
        Files.delete(file.toPath());
        return new TempDb(file, Database.open(file, Logger.getLogger("TempDb")));
    }

    @Override
    public void close() throws IOException {
        db.close();
        for (String suffix : new String[] {"", "-wal", "-shm", "-journal"}) {
            Files.deleteIfExists(Path.of(file.getPath() + suffix));
        }
    }
}
