package com.unograce.ksqlite.pageCodecs

import ksqlite.kapi.compress.PageCodec
import java.io.ByteArrayOutputStream
import java.util.zip.Deflater
import java.util.zip.Inflater

/**
 * Android/JVM [ksqlite.kapi.compress.PageCodec] backed by `java.util.zip` [java.util.zip.Deflater] and [java.util.zip.Inflater].
 * Tracks [decompressCount] so the demo UI can verify LRU page cache hits.
 */
class DeflatePageCodec(
    private val level: Int = Deflater.DEFAULT_COMPRESSION,
    private val maxPoolSize: Int = 8
) : PageCodec, AutoCloseable {

    private class DeflaterSlot(level: Int) {
        val deflater = Deflater(level)
        val buffer = ByteArray(4096)
    }

    private class InflaterSlot {
        val inflater = Inflater()
        val buffer = ByteArray(4096)
    }

    private val deflaterPool = ArrayDeque<DeflaterSlot>(maxPoolSize)
    private val inflaterPool = ArrayDeque<InflaterSlot>(maxPoolSize)
    private val lock = Any()
    @Volatile private var closed = false

    private inline fun <T> withDeflater(block: (Deflater, ByteArray) -> T): T {
        val slot = synchronized(lock) { deflaterPool.removeLastOrNull() } ?: DeflaterSlot(level)
        try {
            slot.deflater.reset()
            return block(slot.deflater, slot.buffer)
        } finally {
            val returned = synchronized(lock) {
                if (!closed && deflaterPool.size < maxPoolSize) {
                    deflaterPool.addLast(slot)
                    true
                } else {
                    false
                }
            }
            if (!returned) slot.deflater.end()
        }
    }

    private inline fun <T> withInflater(block: (Inflater, ByteArray) -> T): T {
        val slot = synchronized(lock) { inflaterPool.removeLastOrNull() } ?: InflaterSlot()
        try {
            slot.inflater.reset()
            return block(slot.inflater, slot.buffer)
        } finally {
            val returned = synchronized(lock) {
                if (!closed && inflaterPool.size < maxPoolSize) {
                    inflaterPool.addLast(slot)
                    true
                } else {
                    false
                }
            }
            if (!returned) slot.inflater.end()
        }
    }

    override fun compress(input: ByteArray, dictionary: ByteArray?): ByteArray =
        withDeflater { deflater, buffer ->
            if (dictionary != null && dictionary.isNotEmpty()) {
                deflater.setDictionary(dictionary)
            }
            deflater.setInput(input)
            deflater.finish()

            val out = ByteArrayOutputStream(input.size.coerceAtLeast(32))
            while (!deflater.finished()) {
                val count = deflater.deflate(buffer)
                out.write(buffer, 0, count)
            }
            out.toByteArray()
        }

    override fun decompress(input: ByteArray, dictionary: ByteArray?): ByteArray =
        withInflater { inflater, buffer ->
            if (input.isEmpty()) return@withInflater ByteArray(0)
            inflater.setInput(input)

            val out = ByteArrayOutputStream((input.size * 2).coerceAtLeast(32))
            while (!inflater.finished()) {
                val count = inflater.inflate(buffer)
                if (count == 0) {
                    if (inflater.needsDictionary()) {
                        require(dictionary != null && dictionary.isNotEmpty()) {
                            "Deflate stream requires a dictionary, but none was provided"
                        }
                        inflater.setDictionary(dictionary)
                        continue
                    }
                    if (inflater.needsInput()) break
                }
                out.write(buffer, 0, count)
            }
            out.toByteArray()
        }

    override fun compress(input: ByteArray): ByteArray = compress(input, null)

    override fun decompress(input: ByteArray): ByteArray = decompress(input, null)

    override fun close() {
        val deflaters: List<DeflaterSlot>
        val inflaters: List<InflaterSlot>
        synchronized(lock) {
            closed = true
            deflaters = deflaterPool.toList()
            inflaters = inflaterPool.toList()
            deflaterPool.clear()
            inflaterPool.clear()
        }
        deflaters.forEach { it.deflater.end() }
        inflaters.forEach { it.inflater.end() }
    }
}