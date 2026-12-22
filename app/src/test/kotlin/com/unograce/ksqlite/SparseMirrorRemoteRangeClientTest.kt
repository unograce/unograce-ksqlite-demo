package com.unograce.ksqlite

import ksqlite.kapi.net.RemoteRangeClient
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.file.Files

class SparseMirrorRemoteRangeClientTest {

    private class FakeRemoteRangeClient(private val data: ByteArray) : RemoteRangeClient {
        var rangeCalls = 0
            private set

        override fun contentLength(uri: String): Long = data.size.toLong()

        override fun readRange(uri: String, startInclusive: Long, endInclusive: Long): ByteArray {
            rangeCalls++
            val start = startInclusive.toInt()
            val end = minOf(endInclusive.toInt(), data.lastIndex)
            return data.copyOfRange(start, end + 1)
        }
    }

    @Test
    fun mirrorsBlocksLocallyAndServesRepeatReadsFromDisk() {
        val tempDir = Files.createTempDirectory("sparse-mirror-test").toFile()
        try {
            val payload = ByteArray(16 * 1024) { i -> (i % 251).toByte() }
            val fake = FakeRemoteRangeClient(payload)
            SparseMirrorRemoteRangeClient(
                delegate = fake,
                cacheDir = tempDir,
                enabled = true,
                blockSize = 4096
            ).use { client ->
                val uri = "https://example.com/chinook.db"
                assertEquals(payload.size.toLong(), client.contentLength(uri))

                val first = client.readRange(uri, 0, 4095)
                assertArrayEquals(payload.copyOfRange(0, 4096), first)
                assertEquals(1, fake.rangeCalls)
                assertEquals(0, client.diskCacheHits)

                val second = client.readRange(uri, 0, 4095)
                assertArrayEquals(first, second)
                assertEquals(1, fake.rangeCalls)
                assertEquals(1, client.diskCacheHits)
            }
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
