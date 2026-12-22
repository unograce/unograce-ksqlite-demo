package com.unograce.ksqlite

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChinookModelTest {

    @Test
    fun dbSelectionsUseChinookNamingAndCoverAllExpectedFiles() {
        val expectedFiles = ChinookBootstrapper.allExpectedFiles()
        assertTrue(expectedFiles.contains("chinook_default.db"))
        assertTrue(expectedFiles.contains("chinook_zstd.db"))
        assertTrue(expectedFiles.contains("chinook_zstd_dic.db"))
        assertTrue(expectedFiles.none { it.contains("spine", ignoreCase = true) })

        val selection = DbSelection(DbCodecKind.ZSTD, useDictionary = true)
        assertEquals("chinook_zstd_dic.db", selection.assetFileName)
        assertEquals("Zstd + Dictionary", selection.displayName)

        val defaultSelection = DbSelection(DbCodecKind.DEFAULT, useDictionary = true)
        assertEquals("chinook_default.db", defaultSelection.assetFileName)
        assertEquals("Default (Uncompressed)", defaultSelection.displayName)
    }

    @Test
    fun chinookTablesAndJoinQueriesMatchSchema() {
        assertEquals("Track", ChinookRepository.CHINOOK_TABLES.first())
        assertEquals(11, ChinookRepository.CHINOOK_TABLES.size)
        assertEquals(
            setOf(
                "Album",
                "Artist",
                "Customer",
                "Employee",
                "Genre",
                "Invoice",
                "InvoiceLine",
                "MediaType",
                "Playlist",
                "PlaylistTrack",
                "Track"
            ),
            ChinookRepository.CHINOOK_TABLES.toSet()
        )

        assertTrue(ChinookJoinQuery.entries.size >= 4)
        assertEquals(
            ChinookJoinQuery.entries.size,
            ChinookJoinQuery.entries.map { it.label }.toSet().size
        )
        ChinookJoinQuery.entries.forEach { query ->
            assertTrue(query.sql.contains("JOIN", ignoreCase = true))
        }
    }

    @Test
    fun containerDefaultsAreConfiguredForChinookAndCloudflare() {
        assertFalse(EncryptedCompressedDbContainer.KEY_TEXT.contains("spine", ignoreCase = true))
        assertEquals(500, EncryptedCompressedDbContainer.DEFAULT_MAX_MULTIPART_RANGES)
    }
}
