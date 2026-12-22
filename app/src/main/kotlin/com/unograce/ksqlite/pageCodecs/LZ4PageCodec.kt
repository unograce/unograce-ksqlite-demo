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

import ksqlite.kapi.compress.PageCodec
import net.jpountz.lz4.LZ4Compressor
import net.jpountz.lz4.LZ4Factory
import net.jpountz.lz4.LZ4SafeDecompressor
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * JVM/Android [ksqlite.kapi.compress.PageCodec] backed by `lz4-java`.
 *
 * Stores a 4-byte little-endian original-length prefix before the LZ4 block payload.
 */
class LZ4PageCodec(
    highCompression: Boolean = false,
    compressionLevel: Int = 9
) : PageCodec {

    private val factory: LZ4Factory = LZ4Factory.fastestInstance()
    private val compressor: LZ4Compressor = if (highCompression) {
        factory.highCompressor(compressionLevel)
    } else {
        factory.fastCompressor()
    }

    // fastDecompressor() is deprecated on JNI instances
    // because malformed compressed input can read past buffer bounds
    private val decompressor: LZ4SafeDecompressor = factory.safeDecompressor()

    override fun compress(input: ByteArray, dictionary: ByteArray?): ByteArray {
        require(dictionary == null || dictionary.isEmpty()) {
            "LZ4PageCodec does not support preset dictionaries"
        }
        val maxCompressedLen = compressor.maxCompressedLength(input.size)
        val buffer = ByteBuffer.allocate(Int.SIZE_BYTES + maxCompressedLen)
            .order(ByteOrder.LITTLE_ENDIAN)
        buffer.putInt(input.size)

        val compressedLen = compressor.compress(
            input,
            0,
            input.size,
            buffer.array(),
            Int.SIZE_BYTES,
            maxCompressedLen
        )
        return buffer.array().copyOf(Int.SIZE_BYTES + compressedLen)
    }

    override fun decompress(input: ByteArray, dictionary: ByteArray?): ByteArray {
        require(dictionary == null || dictionary.isEmpty()) {
            "LZ4PageCodec does not support preset dictionaries"
        }
        require(input.size >= Int.SIZE_BYTES) {
            "Invalid LZ4 block: missing length header"
        }
        val originalSize = ByteBuffer.wrap(input, 0, Int.SIZE_BYTES)
            .order(ByteOrder.LITTLE_ENDIAN)
            .int
        require(originalSize >= 0) {
            "Invalid LZ4 original size: $originalSize"
        }
        if (originalSize == 0) return ByteArray(0)

        val output = ByteArray(originalSize)
        val decompressedLen = decompressor.decompress(
            input,
            Int.SIZE_BYTES,
            input.size - Int.SIZE_BYTES,
            output,
            0,
            originalSize
        )
        require(decompressedLen == originalSize) {
            "Decompressed size mismatch: expected $originalSize, got $decompressedLen"
        }
        return output
    }

    override fun compress(input: ByteArray): ByteArray = compress(input, null)

    override fun decompress(input: ByteArray): ByteArray = decompress(input, null)
}