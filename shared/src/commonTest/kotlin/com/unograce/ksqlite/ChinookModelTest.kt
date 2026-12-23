package com.unograce.ksqlite

import ksqlite.kapi.compress.CipherAlgorithm
import ksqlite.kapi.compress.CryptoRegistry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ChinookModelTest {

    @Test
    fun dbSelectionsUseChinookNamingAndCoverAllExpectedFiles() {
        val kmpAlg = CipherAlgorithm.AES_GCM_256
        val kmpOuter = DbSelection(
            codec = DbCodecKind.ZSTD,
            useDictionary = true,
            dbName = "Northwind",
            prepMode = DbPrepMode.COMPRESSED_AND_ENCRYPTED,
            cipherAlgorithm = kmpAlg
        )
        assertEquals("northwind_comp_kmp_vfs_zstd_dic_${kmpAlg.id}.db", kmpOuter.assetFileName)
        assertEquals("Zstd + Dictionary + ${kmpAlg.label}", kmpOuter.displayName)
        assertTrue(kmpOuter.usesCompression)
        assertTrue(kmpOuter.usesEncryption)

        val compOnly = DbSelection(
            codec = DbCodecKind.DEFLATE,
            useDictionary = false,
            dbName = "Northwind",
            prepMode = DbPrepMode.COMPRESSION_ONLY
        )
        assertEquals("northwind_comp_deflate.db", compOnly.assetFileName)
        assertTrue(compOnly.usesCompression)
        assertFalse(compOnly.usesEncryption)

        val plainSelection = DbSelection(
            codec = DbCodecKind.DEFAULT,
            useDictionary = true,
            dbName = "Chinook",
            prepMode = DbPrepMode.PLAIN
        )
        assertEquals("chinook_plain.db", plainSelection.assetFileName)
        assertEquals("Plain (Uncompressed)", plainSelection.displayName)
        assertFalse(plainSelection.usesCompression)
        assertFalse(plainSelection.usesEncryption)

        assertTrue(CryptoRegistry.availableAlgorithms().isNotEmpty())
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
