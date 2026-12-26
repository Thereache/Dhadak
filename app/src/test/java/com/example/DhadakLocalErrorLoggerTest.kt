package com.example

import com.example.data.logging.LocalErrorLogger
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class DhadakLocalErrorLoggerTest {

    @Test
    fun sanitize_redactsKeyedAndPairCoordinates() {
        val raw = "Failed at lat=23.0225, lon=72.5714 near 23.0315, 72.5790 with latitude: -12.3456 longitude: 144.9631"
        val safe = LocalErrorLogger.sanitize(raw)

        assertFalse(safe.contains("23.0225"))
        assertFalse(safe.contains("72.5714"))
        assertFalse(safe.contains("23.0315"))
        assertFalse(safe.contains("72.5790"))
        assertFalse(safe.contains("-12.3456"))
        assertFalse(safe.contains("144.9631"))
        assertTrue(safe.contains("<redacted>"))
        assertTrue(safe.contains("[coords-redacted]"))
    }

    @Test
    fun sanitize_redactsJsonCompactCoordsAndTilePaths() {
        val raw = """{"lat": 37.7749, "la":23.0225, "lo":72.5714} pos=19.07 72.87 url=https://tiles.openfreemap.org/planet/14/11495/7130.pbf"""
        val safe = LocalErrorLogger.sanitize(raw)

        assertFalse(safe.contains("37.7749"))
        assertFalse(safe.contains("23.0225"))
        assertFalse(safe.contains("72.5714"))
        assertFalse(safe.contains("19.07"))
        assertFalse(safe.contains("72.87"))
        assertFalse(safe.contains("14/11495/7130"))
        assertTrue(safe.contains("/<tile>"))
    }

    @Test
    fun appendToFile_capsSizeAndDropsOldestEntries() {
        val dir = createTempDirectory("dhadak_log_test").toFile()
        try {
            val file = File(dir, "dhadak_errors.log")
            val cap = 1024L
            repeat(40) { idx ->
                LocalErrorLogger.appendToFile(
                    file = file,
                    level = "E",
                    tag = "TestTag",
                    message = "Entry #$idx occurred at 23.0225, 72.5714 with detail payload",
                    maxBytes = cap
                )
            }
            assertTrue("Expected log file <= $cap bytes, got ${file.length()}", file.length() <= cap)
            val content = file.readText(Charsets.UTF_8)
            assertFalse("Expected coordinate pair to be redacted", content.contains("23.0225"))
            assertFalse("Expected oldest entry to be trimmed", content.contains("Entry #0 "))
            assertTrue("Expected newest entry to remain", content.contains("Entry #39 "))
        } finally {
            dir.deleteRecursively()
        }
    }
}
