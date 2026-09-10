package com.empyrean.elide.datastore;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;

import java.net.URI;
import java.net.URL;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Covers the {@code file:} URL to filesystem path conversion used when resolving the analytics
 * HJSON config directory. These run on any platform: they assert on how the URL is decomposed,
 * not on the host's path syntax, so the Windows case stays covered when tests run on Linux/macOS.
 */
class AnalyticsConfigPathTest {

    /**
     * On Windows, {@code URL.getPath()} yields {@code /C:/...} — a leading slash ahead of the drive
     * letter, which {@code Path.of(String)} rejects with "Illegal char &lt;:&gt; at index 2".
     * Going through {@code URI} lets the Windows {@code FileSystemProvider} strip that slash.
     * <p>
     * Windows-only: drive-letter handling lives in the Windows provider, so on a Unix JVM the same
     * URI legitimately resolves to a literal {@code /C:/...} POSIX path and this assertion cannot
     * be exercised. {@link #percentEscapesAreDecoded()} covers the same conversion everywhere.
     */
    @Test
    @EnabledOnOs(OS.WINDOWS)
    void windowsFileUrlDropsLeadingSlashBeforeDriveLetter() throws Exception {
        URL url = URI.create("file:/C:/Work/Development/notes-api/build/resources/main/analytics").toURL();

        String resolved = AnalyticsDataStoreProducer.toFilesystemPath(url);

        assertFalse(resolved.startsWith("/"),
                "Windows path must not keep the URL's leading slash, was: " + resolved);
        assertTrue(resolved.startsWith("C:"),
                "Windows path must start at the drive letter, was: " + resolved);
    }

    /**
     * {@code URL.getPath()} leaves percent-escapes encoded, so a project directory containing a
     * space resolves to a literal {@code %20} and the config directory is never found.
     */
    @Test
    void percentEscapesAreDecoded() throws Exception {
        URL url = URI.create("file:/Users/me/My%20Projects/notes-api/analytics").toURL();

        String resolved = AnalyticsDataStoreProducer.toFilesystemPath(url);

        assertFalse(resolved.contains("%20"),
                "Percent-escapes must be decoded, was: " + resolved);
        assertTrue(resolved.contains("My Projects"),
                "Decoded path should contain the spaced directory name, was: " + resolved);
    }

    /**
     * The ordinary POSIX case must keep working unchanged.
     */
    @Test
    void plainPosixPathIsUnchanged() throws Exception {
        URL url = URI.create("file:/home/dev/notes-api/build/resources/main/analytics").toURL();

        assertEquals("/home/dev/notes-api/build/resources/main/analytics",
                AnalyticsDataStoreProducer.toFilesystemPath(url));
    }
}
