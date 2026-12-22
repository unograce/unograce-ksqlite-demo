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
import org.tukaani.xz.BasicArrayCache
import org.tukaani.xz.FinishableWrapperOutputStream
import org.tukaani.xz.LZMA2Options
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream

/**
 * JVM/Android [PageCodec] backed by `org.tukaani:xz` (pure Java, no native binaries required).
 */
class XZPageCodec(
    private val preset: Int = LZMA2Options.PRESET_DEFAULT,
    private val maxDictSize: Int? = null
) : PageCodec {

    init {
        LZMA2Options(preset)
    }

    override fun compress(input: ByteArray, dictionary: ByteArray?): ByteArray {
        val dict = dictionary?.takeIf { it.isNotEmpty() }
        val options = LZMA2Options(preset).apply {
            if (maxDictSize != null && maxDictSize > 0) {
                dictSize = minOf(
                    dictSize,
                    maxDictSize.coerceIn(LZMA2Options.DICT_SIZE_MIN, LZMA2Options.DICT_SIZE_MAX)
                )
            }
            if (dict != null) {
                setPresetDict(dict)
            }
        }

        val out = ByteArrayOutputStream(8 + input.size)
        DataOutputStream(out).use { dataOut ->
            dataOut.writeInt(input.size)
            dataOut.writeInt(options.dictSize)
            options.getOutputStream(
                FinishableWrapperOutputStream(dataOut),
                BasicArrayCache.getInstance()
            ).use { lzma2Out ->
                lzma2Out.write(input)
            }
        }
        return out.toByteArray()
    }

    override fun decompress(input: ByteArray, dictionary: ByteArray?): ByteArray {
        require(input.size >= 8) { "Invalid LZMA2 block: missing header" }
        val dict = dictionary?.takeIf { it.isNotEmpty() }

        val originalSize = readIntBE(input, 0)
        val dictSize = readIntBE(input, 4)
        require(originalSize >= 0) { "Invalid LZMA2 original size: $originalSize" }
        if (originalSize == 0) return ByteArray(0)

        val output = ByteArray(originalSize)
        val payloadIn = ByteArrayInputStream(input, 8, input.size - 8)
        val options = LZMA2Options().apply {
            this.dictSize = dictSize
            if (dict != null) {
                setPresetDict(dict)
            }
        }
        options.getInputStream(payloadIn, BasicArrayCache.getInstance()).use { lzma2In ->
            var offset = 0
            while (offset < originalSize) {
                val read = lzma2In.read(output, offset, originalSize - offset)
                require(read != -1) {
                    "Unexpected end of LZMA2 stream: expected $originalSize bytes, got $offset"
                }
                offset += read
            }
        }
        return output
    }

    private fun readIntBE(src: ByteArray, offset: Int): Int {
        return ((src[offset].toInt() and 0xFF) shl 24) or
            ((src[offset + 1].toInt() and 0xFF) shl 16) or
            ((src[offset + 2].toInt() and 0xFF) shl 8) or
            (src[offset + 3].toInt() and 0xFF)
    }
}