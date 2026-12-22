package com.unograce.ksqlite.pageCodecs

import ksqlite.kapi.compress.PageCodec
import net.jpountz.util.SafeUtils.readIntBE
import org.tukaani.xz.BasicArrayCache
import org.tukaani.xz.FinishableWrapperOutputStream
import org.tukaani.xz.LZMA2Options
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream

class XZPageCodec2(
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
                presetDict = dict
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

    // Per-thread array cache eliminates lock contention & buffer reallocation across parallel queries

    private class ThreadState {
        val cache = BasicArrayCache()
        val options = LZMA2Options()
    }

    private val threadLocalState = ThreadLocal.withInitial { ThreadState() }

    override fun decompress(input: ByteArray, dictionary: ByteArray?): ByteArray {
        require(input.size >= 8) { "Invalid LZMA2 block: missing header" }

        val originalSize = readIntBE(input, 0)
        val dictSize = readIntBE(input, 4)
        require(originalSize >= 0) { "Invalid LZMA2 original size: $originalSize" }
        if (originalSize == 0) return ByteArray(0)

        val output = ByteArray(originalSize)
        val payloadIn = ByteArrayInputStream(input, 8, input.size - 8)
        val dict = dictionary?.takeIf { it.isNotEmpty() }

        val state = threadLocalState.get()
        state.options.dictSize = dictSize
        state.options.setPresetDict(dict) // Passing null clears any previous presetDict

        state.options.getInputStream(payloadIn, state.cache).use { lzma2In ->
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
}

