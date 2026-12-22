/*
 * Copyright (C) 2026 Maanrifa Bacar Ali
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://apache.org
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.unograce.ksqlite.pageCodecs

import com.github.luben.zstd.Zstd
import ksqlite.kapi.compress.PageCodec

class ZstdPageCodec(
    private val level: Int = Zstd.defaultCompressionLevel(),
    private val maxPoolSize: Int = 8
) : PageCodec {

    private val bufferPool = ArrayDeque<ByteArray>(maxPoolSize)
    private val lock = Any()

    private inline fun <T> withScratchBuffer(minSize: Int, block: (ByteArray) -> T): T {
        var buf = synchronized(lock) { bufferPool.removeLastOrNull() }
        if (buf == null || buf.size < minSize) {
            buf = ByteArray(minSize)
        }
        try {
            return block(buf)
        } finally {
            if (buf.size <= 1024 * 1024) {
                synchronized(lock) {
                    if (bufferPool.size < maxPoolSize) {
                        bufferPool.addLast(buf)
                    }
                }
            }
        }
    }

    override fun compress(input: ByteArray, dictionary: ByteArray?): ByteArray {
        val dict = dictionary?.takeIf { it.isNotEmpty() }
        return if (dict != null) {
            val maxSize = Zstd.compressBound(input.size.toLong()).toInt()
            withScratchBuffer(maxSize) { buffer ->
                val compressedSize = Zstd.compress(buffer, input, dict, level)
                buffer.copyOf(compressedSize.toInt())
            }
        } else {
            Zstd.compress(input, level)
        }
    }

    override fun decompress(input: ByteArray, dictionary: ByteArray?): ByteArray {
        val decompressedSize = Zstd.getFrameContentSize(input)
        require(decompressedSize >= 0L && decompressedSize <= Int.MAX_VALUE) {
            "Unable to determine Zstd frame content size (code=$decompressedSize)"
        }
        val size = decompressedSize.toInt()
        if (size == 0) return ByteArray(0)

        val dict = dictionary?.takeIf { it.isNotEmpty() }
        return if (dict != null) {
            val output = ByteArray(size)
            Zstd.decompress(output, input, dict)
            output
        } else {
            Zstd.decompress(input, size)
        }
    }

    override fun compress(input: ByteArray): ByteArray = compress(input, null)

    override fun decompress(input: ByteArray): ByteArray = decompress(input, null)
}

