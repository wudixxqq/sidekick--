package io.github.lqb9.sidekicktool.resolver;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public final class FileDigestsTest {
    @Test
    public void hashesActualFileContent() throws Exception {
        Path file = Files.createTempFile("sidekick-tool-digest", ".bin");
        try {
            Files.write(file, "alpha".getBytes(StandardCharsets.UTF_8));
            String first = FileDigests.sha256(file.toFile());
            assertEquals(
                    "8ed3f6ad685b959ead7022518e1af76cd816f8e8ec7ccdda1ed4018e8f2223f8",
                    first);

            Files.write(file, "bravo".getBytes(StandardCharsets.UTF_8));
            assertNotEquals(first, FileDigests.sha256(file.toFile()));
        } finally {
            Files.deleteIfExists(file);
        }
    }
}
