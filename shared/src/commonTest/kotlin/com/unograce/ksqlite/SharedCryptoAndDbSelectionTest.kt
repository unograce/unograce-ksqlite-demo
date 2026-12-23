package com.unograce.ksqlite

import ksqlite.kapi.compress.CipherAlgorithm
import ksqlite.kapi.compress.CryptoRegistry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SharedCryptoAndDbSelectionTest {

    @Test
    fun availableAlgorithmsAreNonEmptyOnJvm() {
        val algorithms = CryptoRegistry.availableAlgorithms()
        assertTrue(algorithms.isNotEmpty())
        assertTrue(algorithms.contains(CipherAlgorithm.AES_GCM_256))
    }

    @Test
    fun dbSelectionFormatsKmpOuterVfsAssetFileName() {
        val selection = DbSelection(
            codec = DbCodecKind.ZSTD,
            useDictionary = true,
            dbName = "Chinook",
            prepMode = DbPrepMode.COMPRESSED_AND_ENCRYPTED,
            cipherAlgorithm = CipherAlgorithm.AES_GCM_256
        )
        assertEquals("chinook_comp_kmp_vfs_zstd_dic_aes_gcm_256.db", selection.assetFileName)
    }
}
