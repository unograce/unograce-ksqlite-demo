package com.unograce.ksqlite

import com.unograce.ksqlite.pageCodecs.DeflatePageCodec
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DeflatePageCodecTest {

    @Test
    fun roundTripCompressesAndTracksDecompressions() {
        val codec = CountingPageCodec(DeflatePageCodec())
        val original = "Repeated SQLite page payload for compression testing. ".repeat(100).encodeToByteArray()

        val compressed = codec.compress(original)
        assertTrue(compressed.size < original.size)

        val decompressed = codec.decompress(compressed)
        assertContentEquals(original, decompressed)
        assertEquals(1, codec.decompressCount)
    }
}
