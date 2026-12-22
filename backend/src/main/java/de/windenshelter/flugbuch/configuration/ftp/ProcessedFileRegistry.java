package de.windenshelter.flugbuch.configuration.ftp;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;

/**
 * Remembers which remote files (name + content hash) were already imported.
 * Stored as a plain text file on the import volume, which survives
 * redeployments (the deploy excludes backend/import-daten from rsync).
 *
 * Losing this file is harmless: the import itself is idempotent, files
 * would only be read once more.
 */
public class ProcessedFileRegistry {

    static final String FILE_NAME = "processed-files.txt";

    private final Path registryFile;

    public ProcessedFileRegistry(Path localDirectory) {
        this.registryFile = localDirectory.resolve(FILE_NAME);
    }

    /** True if a file with this name and exactly this content was imported before. */
    public synchronized boolean isProcessed(String remoteName, String sha256) {
        if (!Files.exists(registryFile)) {
            return false;
        }
        String entry = entry(remoteName, sha256);
        try {
            List<String> lines = Files.readAllLines(registryFile, StandardCharsets.UTF_8);
            return lines.contains(entry);
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read " + registryFile, e);
        }
    }

    public synchronized void markProcessed(String remoteName, String sha256) {
        if (isProcessed(remoteName, sha256)) {
            return;
        }
        try {
            Files.createDirectories(registryFile.getParent());
            Files.writeString(registryFile, entry(remoteName, sha256) + System.lineSeparator(),
                    StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            throw new UncheckedIOException("Could not write " + registryFile, e);
        }
    }

    private static String entry(String remoteName, String sha256) {
        return sha256 + " " + remoteName;
    }
}
