package de.windenshelter.flugbuch.configuration.ftp;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ProcessedFileRegistryTest {

    @TempDir
    Path tempDir;

    @Test
    void remembersNameAndHash() throws Exception {
        ProcessedFileRegistry registry = new ProcessedFileRegistry(tempDir.resolve("import"));
        assertThat(registry.isProcessed("a.csv", "111")).isFalse();

        registry.markProcessed("a.csv", "111");
        registry.markProcessed("a.csv", "111");

        assertThat(registry.isProcessed("a.csv", "111")).isTrue();
        assertThat(registry.isProcessed("a.csv", "222")).isFalse();
        assertThat(registry.isProcessed("b.csv", "111")).isFalse();
        assertThat(new ProcessedFileRegistry(tempDir.resolve("import")).isProcessed("a.csv", "111")).isTrue();
        assertThat(Files.readAllLines(tempDir.resolve("import").resolve(ProcessedFileRegistry.FILE_NAME)))
                .hasSize(1);
    }
}
