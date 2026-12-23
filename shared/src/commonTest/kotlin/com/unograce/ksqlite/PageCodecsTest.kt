package com.unograce.ksqlite

import com.unograce.ksqlite.pageCodecs.DeflatePageCodec
import com.unograce.ksqlite.pageCodecs.LZ4PageCodec
import com.unograce.ksqlite.pageCodecs.XZPageCodec2
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PageCodecsTest {

    private val samplePayload =
        "Chinook SQLite page payload for codec verification. ".repeat(80).encodeToByteArray()

    @Test
    fun deflateWithDictionaryRoundTrip() {
        val dict = "Chinook SQLite page payload for codec verification. ".encodeToByteArray()
        val codec = DeflatePageCodec()
        val compressed = codec.compress(samplePayload, dict)
        assertTrue(compressed.size < samplePayload.size)
        val decompressed = codec.decompress(compressed, dict)
        assertContentEquals(samplePayload, decompressed)
    }

    @Test
    fun lz4RawRoundTrip() {
        val codec = LZ4PageCodec()
        val compressed = codec.compress(samplePayload)
        assertTrue(compressed.size < samplePayload.size)
        val decompressed = codec.decompress(compressed)
        assertContentEquals(samplePayload, decompressed)
    }

    @Test
    fun xzRawAndDictionaryRoundTrip() {
        val dict = "Chinook SQLite page payload for codec verification. ".encodeToByteArray()
        val codec = XZPageCodec2()

        val compressedRaw = codec.compress(samplePayload)
        assertTrue(compressedRaw.size < samplePayload.size)
        assertContentEquals(samplePayload, codec.decompress(compressedRaw))

        val compressedDict = codec.compress(samplePayload, dict)
        assertTrue(compressedDict.size < samplePayload.size)
        assertContentEquals(samplePayload, codec.decompress(compressedDict, dict))
        assertEquals(0, CountingPageCodec(codec).decompressCount)
    }
}
