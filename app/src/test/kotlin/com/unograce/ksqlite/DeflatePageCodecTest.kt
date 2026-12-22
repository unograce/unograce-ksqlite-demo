package com.unograce.ksqlite

import com.unograce.ksqlite.pageCodecs.DeflatePageCodec
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DeflatePageCodecTest {

    @Test
    fun roundTripCompressesAndTracksDecompressions() {
        val codec = CountingPageCodec(DeflatePageCodec())
        val original = "Repeated SQLite page payload for compression testing. ".repeat(100).encodeToByteArray()

        val compressed = codec.compress(original)
        assertTrue(compressed.size < original.size)

        val decompressed = codec.decompress(compressed)
        assertArrayEquals(original, decompressed)
        assertEquals(1, codec.decompressCount)
    }
}
