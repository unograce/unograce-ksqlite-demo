/*
 * Copyright (C) 2026 Maanrifa Bacar Ali
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.unograce.ksqlite.pageCodecs

import com.aayushatharva.brotli4j.Brotli4jLoader
import com.aayushatharva.brotli4j.decoder.BrotliInputStream
import com.aayushatharva.brotli4j.decoder.Decoder
import com.aayushatharva.brotli4j.decoder.DecoderJNI
import com.aayushatharva.brotli4j.decoder.DirectDecompress
import com.aayushatharva.brotli4j.encoder.BrotliOutputStream
import com.aayushatharva.brotli4j.encoder.Encoder
import com.aayushatharva.brotli4j.encoder.PreparedDictionaryGenerator
import ksqlite.kapi.compress.PageCodec
import org.brotli.dec.BrotliInputStream as PureJavaBrotliInputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer

/**
 * JVM/Android [ksqlite.kapi.compress.PageCodec] backed by `brotli4j` on desktop JVM and
 * pure-Java `org.brotli:dec` on Android.
 */
class BrotliPageCodec(
    private val quality: Int = 6
) : PageCodec {

    private val isAndroid: Boolean =
        System.getProperty("java.vm.name")?.equals("Dalvik", ignoreCase = true) == true ||
            System.getProperty("java.vendor")?.contains("Android", ignoreCase = true) == true

    private val hasBrotli4jNatives: Boolean = !isAndroid && runCatching {
        Brotli4jLoader.ensureAvailability()
        true
    }.getOrDefault(false)

    override fun compress(input: ByteArray, dictionary: ByteArray?): ByteArray {
        check(hasBrotli4jNatives) {
            "Brotli compression requires brotli4j native libraries (desktop JVM)"
        }
        val params = Encoder.Parameters().setQuality(quality)
        val dict = dictionary?.takeIf { it.isNotEmpty() } ?: return Encoder.compress(input, params)

        val directDict = ByteBuffer.allocateDirect(dict.size).put(dict).apply { flip() }
        val prepared = PreparedDictionaryGenerator.generate(directDict)
        val out = ByteArrayOutputStream(input.size)
        BrotliOutputStream(out, params).use { brotliOut ->
            brotliOut.attachDictionary(prepared)
            brotliOut.write(input)
        }
        return out.toByteArray()
    }

    override fun decompress(input: ByteArray, dictionary: ByteArray?): ByteArray {
        val dict = dictionary?.takeIf { it.isNotEmpty() }
        if (hasBrotli4jNatives) {
            if (dict == null) {
                val result: DirectDecompress = Decoder.decompress(input)
                check(result.resultStatus == DecoderJNI.Status.DONE) {
                    "Brotli decompression failed with status=${result.resultStatus}"
                }
                return result.decompressedData
            }
            val directDict = ByteBuffer.allocateDirect(dict.size).put(dict).apply { flip() }
            BrotliInputStream(ByteArrayInputStream(input)).use { brotliIn ->
                brotliIn.attachDictionary(directDict)
                return brotliIn.readBytes()
            }
        }

        PureJavaBrotliInputStream(
            ByteArrayInputStream(input),
            PureJavaBrotliInputStream.DEFAULT_INTERNAL_BUFFER_SIZE,
            dict
        ).use { brotliIn ->
            return brotliIn.readBytes()
        }
    }
}
