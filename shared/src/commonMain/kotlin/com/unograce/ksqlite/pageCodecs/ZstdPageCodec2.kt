package com.unograce.ksqlite.pageCodecs

import com.github.luben.zstd.Zstd
import com.github.luben.zstd.ZstdCompressCtx
import com.github.luben.zstd.ZstdDecompressCtx
import com.github.luben.zstd.ZstdDictCompress
import com.github.luben.zstd.ZstdDictDecompress
import ksqlite.kapi.compress.PageCodec
import java.util.concurrent.ConcurrentHashMap

class ZstdPageCodec2(
    private val level: Int = 19
) : PageCodec {

    private class DictKey(val bytes: ByteArray) {
        private val hash = bytes.contentHashCode()
        override fun hashCode(): Int = hash
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is DictKey) return false
            return bytes === other.bytes || bytes.contentEquals(other.bytes)
        }
    }

    private val decompressDictCache = ConcurrentHashMap<DictKey, ZstdDictDecompress>()
    private val threadLocalDecompressCtx = ThreadLocal.withInitial { ZstdDecompressCtx() }

    override fun compress(input: ByteArray, dictionary: ByteArray?): ByteArray {
        val dict = dictionary?.takeIf { it.isNotEmpty() }
        if (dict != null) {
            return ZstdDictCompress(dict, level).use { cdict ->
                ZstdCompressCtx().use { ctx ->
                    ctx.setLevel(level)
                    ctx.setChecksum(false) // Saves 4 bytes per page; outer SQLite/ChaCha20 handles integrity
                    ctx.loadDict(cdict)
                    ctx.compress(input)
                }
            }
        }
        return ZstdCompressCtx().use { ctx ->
            ctx.setLevel(level)
            ctx.setChecksum(false) // Saves 4 bytes per page; outer SQLite/ChaCha20 handles integrity
            ctx.compress(input)
        }
    }

    override fun decompress(input: ByteArray, dictionary: ByteArray?): ByteArray {
        val decompressedSize = Zstd.getFrameContentSize(input)
        require(decompressedSize in 0L..Int.MAX_VALUE) {
            "Unable to determine Zstd frame content size (code=$decompressedSize)"
        }
        val size = decompressedSize.toInt()
        if (size == 0) return ByteArray(0)

        val output = ByteArray(size)
        val dict = dictionary?.takeIf { it.isNotEmpty() }

        val ctx = threadLocalDecompressCtx.get()
        ctx.reset()
        if (dict != null) {
            val ddict = decompressDictCache.computeIfAbsent(DictKey(dict)) {
                ZstdDictDecompress(dict)
            }
            ctx.loadDict(ddict)
        }

        val actual = ctx.decompressByteArray(output, 0, size, input, 0, input.size)
        require(actual == size) {
            "Zstd decompressed $actual bytes, expected $size"
        }
        return output
    }

    override fun compress(input: ByteArray): ByteArray = compress(input, null)

    override fun decompress(input: ByteArray): ByteArray = decompress(input, null)
}
