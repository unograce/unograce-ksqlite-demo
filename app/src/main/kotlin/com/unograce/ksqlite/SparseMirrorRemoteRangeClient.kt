package com.unograce.ksqlite

import ksqlite.kapi.net.RemoteRangeClient
import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest

/**
 * Page-level progressive mirroring [RemoteRangeClient] backed by a pre-sized sparse local file
 * (`.sparse`) and a presence bitmask (`.mask`) where 1 bit = [blockSize] bytes (default 4 KiB).
 *
 * - Reads hitting already-mirrored blocks (`bit == 1`) are served from local disk with 0 network calls.
 * - Reads hitting missing blocks (`bit == 0`) coalesce contiguous missing block runs, fetch only
 *   the missing byte ranges from [delegate], write them at their exact offsets in `.sparse`, and
 *   flip their bits to `1`.
 */
class SparseMirrorRemoteRangeClient(
    private val delegate: RemoteRangeClient,
    private val cacheDir: File,
    private val enabled: Boolean = true,
    private val blockSize: Int = DEFAULT_BLOCK_SIZE
) : RemoteRangeClient, Closeable {

    init {
        require(blockSize > 0 && (blockSize and (blockSize - 1)) == 0) {
            "blockSize must be a positive power of 2, got $blockSize"
        }
        if (enabled) {
            cacheDir.mkdirs()
        }
    }

    @Volatile
    var networkRangeRequests: Int = 0
        private set

    @Volatile
    var networkRangesCount: Int = 0
        private set

    @Volatile
    var diskCacheHits: Int = 0
        private set

    private val lock = Any()
    private val openStates = HashMap<String, MirrorState>()

    private class MirrorState(
        val totalSize: Long,
        val blockSize: Int,
        val blockCount: Int,
        val bitmask: ByteArray,
        val maskFile: File,
        val raf: RandomAccessFile
    ) : Closeable {
        fun isBlockPresent(blockIdx: Int): Boolean {
            val byteIdx = blockIdx ushr 3
            val bit = 1 shl (blockIdx and 7)
            return (bitmask[byteIdx].toInt() and bit) != 0
        }

        fun setBlockPresent(blockIdx: Int) {
            val byteIdx = blockIdx ushr 3
            val bit = 1 shl (blockIdx and 7)
            bitmask[byteIdx] = (bitmask[byteIdx].toInt() or bit).toByte()
        }

        fun persistMask() {
            DataOutputStream(maskFile.outputStream().buffered()).use { out ->
                out.writeLong(totalSize)
                out.writeInt(blockSize)
                out.write(bitmask)
            }
        }

        fun mirroredBlockCount(): Int {
            var count = 0
            for (i in 0 until blockCount) {
                if (isBlockPresent(i)) count++
            }
            return count
        }

        override fun close() {
            raf.close()
        }
    }

    override fun contentLength(uri: String): Long {
        if (!enabled) return delegate.contentLength(uri)
        synchronized(lock) {
            openStates[uri]?.let {
                diskCacheHits++
                return it.totalSize
            }
            tryLoadExistingState(uri)?.let { state ->
                openStates[uri] = state
                diskCacheHits++
                return state.totalSize
            }
        }
        val length = delegate.contentLength(uri)
        synchronized(lock) {
            val state = getOrCreateState(uri, length)
            return state.totalSize
        }
    }

    override fun readRange(uri: String, startInclusive: Long, endInclusive: Long): ByteArray {
        if (!enabled) {
            networkRangeRequests++
            networkRangesCount++
            return delegate.readRange(uri, startInclusive, endInclusive)
        }
        if (endInclusive < startInclusive) return ByteArray(0)

        synchronized(lock) {
            val state = openStates[uri]
                ?: tryLoadExistingState(uri)?.also { openStates[uri] = it }
                ?: run {
                    val len = delegate.contentLength(uri)
                    getOrCreateState(uri, len)
                }

            val clampedEnd = minOf(endInclusive, state.totalSize - 1L)
            if (clampedEnd < startInclusive) return ByteArray(0)

            val firstBlock = (startInclusive / state.blockSize).toInt()
            val lastBlock = (clampedEnd / state.blockSize).toInt()

            var allPresent = true
            for (b in firstBlock..lastBlock) {
                if (!state.isBlockPresent(b)) {
                    allPresent = false
                    break
                }
            }

            if (allPresent) {
                diskCacheHits++
                val len = (clampedEnd - startInclusive + 1L).toInt()
                val out = ByteArray(len)
                state.raf.seek(startInclusive)
                state.raf.readFully(out)
                return out
            }

            // Coalesce contiguous missing block runs and fetch only missing ranges
            var singleFetched: ByteArray? = null
            var singleFetchedStart = -1L
            var singleFetchedEnd = -1L
            var missRuns = 0

            var b = firstBlock
            while (b <= lastBlock) {
                if (state.isBlockPresent(b)) {
                    diskCacheHits++
                    b++
                    continue
                }
                val runStartBlock = b
                while (b <= lastBlock && !state.isBlockPresent(b)) {
                    b++
                }
                val runEndBlock = b - 1
                val missStartByte = runStartBlock.toLong() * state.blockSize
                val missEndByte = minOf((runEndBlock + 1L) * state.blockSize - 1L, state.totalSize - 1L)

                networkRangeRequests++
                networkRangesCount++
                val fetched = delegate.readRange(uri, missStartByte, missEndByte)
                state.raf.seek(missStartByte)
                state.raf.write(fetched)

                val fullBlocksCovered = if (missStartByte + fetched.size >= state.totalSize) {
                    runEndBlock - runStartBlock + 1
                } else {
                    fetched.size / state.blockSize
                }
                for (i in 0 until fullBlocksCovered) {
                    state.setBlockPresent(runStartBlock + i)
                }

                missRuns++
                if (missRuns == 1) {
                    singleFetched = fetched
                    singleFetchedStart = missStartByte
                    singleFetchedEnd = missStartByte + fetched.size - 1L
                }
            }

            state.persistMask()

            if (missRuns == 1 && singleFetched != null &&
                singleFetchedStart == startInclusive && singleFetchedEnd >= clampedEnd
            ) {
                val needed = (clampedEnd - startInclusive + 1L).toInt()
                return if (singleFetched.size == needed) singleFetched else singleFetched.copyOf(needed)
            }

            val len = (clampedEnd - startInclusive + 1L).toInt()
            val out = ByteArray(len)
            state.raf.seek(startInclusive)
            state.raf.readFully(out)
            return out
        }
    }

    override fun openWithFirstChunk(uri: String, firstChunkSize: Int): Pair<Long, ByteArray>? {
        if (!enabled) {
            networkRangeRequests++
            networkRangesCount++
            return delegate.openWithFirstChunk(uri, firstChunkSize)
        }

        synchronized(lock) {
            val existing = openStates[uri] ?: tryLoadExistingState(uri)?.also { openStates[uri] = it }
            if (existing != null && existing.totalSize > 0L) {
                val endInclusive = minOf((firstChunkSize - 1).coerceAtLeast(0).toLong(), existing.totalSize - 1L)
                val lastBlock = (endInclusive / existing.blockSize).toInt()
                var allPresent = true
                for (b in 0..lastBlock) {
                    if (!existing.isBlockPresent(b)) {
                        allPresent = false
                        break
                    }
                }
                if (allPresent) {
                    diskCacheHits++
                    val len = (endInclusive + 1L).toInt()
                    val out = ByteArray(len)
                    existing.raf.seek(0L)
                    existing.raf.readFully(out)
                    return existing.totalSize to out
                }
            }
        }

        networkRangeRequests++
        networkRangesCount++
        val result = delegate.openWithFirstChunk(uri, firstChunkSize) ?: return null
        val (totalSize, firstBytes) = result

        synchronized(lock) {
            val state = getOrCreateState(uri, totalSize)
            if (firstBytes.isNotEmpty()) {
                state.raf.seek(0L)
                state.raf.write(firstBytes)
                val fullBlocks = if (firstBytes.size.toLong() >= totalSize) {
                    state.blockCount
                } else {
                    firstBytes.size / state.blockSize
                }
                for (b in 0 until fullBlocks) {
                    state.setBlockPresent(b)
                }
                state.persistMask()
            }
        }
        return result
    }

    fun mirrorProgress(uri: String): Pair<Long, Long>? = synchronized(lock) {
        val state = openStates[uri] ?: tryLoadExistingState(uri)?.also { openStates[uri] = it } ?: return null
        val mirrored = minOf(state.mirroredBlockCount().toLong() * state.blockSize, state.totalSize)
        return mirrored to state.totalSize
    }

    fun prefetchRanges(
        uri: String,
        ranges: List<LongRange>,
        maxRangesPerRequest: Int = DEFAULT_MAX_MULTIPART_RANGES,
        multiRangeFetcher: (String, List<LongRange>) -> List<ByteArray>
    ): Int {
        if (!enabled || ranges.isEmpty()) return 0
        require(maxRangesPerRequest >= 1) { "maxRangesPerRequest must be >= 1, got $maxRangesPerRequest" }
        synchronized(lock) {
            val state = openStates[uri]
                ?: tryLoadExistingState(uri)?.also { openStates[uri] = it }
                ?: run {
                    val len = delegate.contentLength(uri)
                    getOrCreateState(uri, len)
                }

            val missingBlocks = ArrayList<LongRange>()
            for (r in ranges) {
                val start = r.first.coerceAtLeast(0L)
                val end = minOf(r.last, state.totalSize - 1L)
                if (end < start) continue
                val firstB = (start / state.blockSize).toInt()
                val lastB = (end / state.blockSize).toInt()
                var b = firstB
                while (b <= lastB) {
                    if (state.isBlockPresent(b)) {
                        b++
                        continue
                    }
                    val runStart = b
                    while (b <= lastB && !state.isBlockPresent(b)) b++
                    val runEnd = b - 1
                    val sByte = runStart.toLong() * state.blockSize
                    val eByte = minOf((runEnd + 1L) * state.blockSize - 1L, state.totalSize - 1L)
                    missingBlocks.add(sByte..eByte)
                }
            }
            if (missingBlocks.isEmpty()) return 0

            // Sort ascending and merge overlapping/adjacent ranges (required by RFC 9110 & Cloudflare Origin Range Requests)
            val sorted = missingBlocks.sortedBy { it.first }
            val merged = ArrayList<LongRange>()
            for (r in sorted) {
                val prev = merged.lastOrNull()
                if (prev != null && r.first <= prev.last + 1L) {
                    merged[merged.lastIndex] = prev.first..maxOf(prev.last, r.last)
                } else {
                    merged.add(r)
                }
            }

            var requestCount = 0
            for (batch in merged.chunked(maxRangesPerRequest)) {
                networkRangeRequests++
                networkRangesCount += batch.size
                requestCount++
                val parts = multiRangeFetcher(uri, batch)
                require(parts.size == batch.size) {
                    "Expected ${batch.size} multipart parts, got ${parts.size}"
                }
                for (i in batch.indices) {
                    val range = batch[i]
                    val data = parts[i]
                    state.raf.seek(range.first)
                    state.raf.write(data)
                    val startBlock = (range.first / state.blockSize).toInt()
                    val fullBlocks = if (range.first + data.size >= state.totalSize) {
                        state.blockCount - startBlock
                    } else {
                        data.size / state.blockSize
                    }
                    for (k in 0 until fullBlocks) {
                        state.setBlockPresent(startBlock + k)
                    }
                }
            }
            state.persistMask()
            return requestCount
        }
    }

    fun fullyMirroredFile(uri: String): Pair<File, Int>? {
        if (!enabled) return null
        return synchronized(lock) {
            val state = openStates[uri] ?: tryLoadExistingState(uri)?.also { openStates[uri] = it } ?: return null
            if (state.mirroredBlockCount() == state.blockCount) {
                File(cacheDir, "${sha256(uri)}.sparse") to state.blockCount
            } else {
                null
            }
        }
    }

    override fun close() {
        synchronized(lock) {
            openStates.values.forEach { runCatching { it.close() } }
            openStates.clear()
        }
    }

    private fun tryLoadExistingState(uri: String): MirrorState? {
        val key = sha256(uri)
        val maskFile = File(cacheDir, "$key.mask")
        val sparseFile = File(cacheDir, "$key.sparse")
        if (!maskFile.exists() || !sparseFile.exists()) return null

        return runCatching {
            DataInputStream(maskFile.inputStream().buffered()).use { input ->
                val totalSize = input.readLong()
                val storedBlockSize = input.readInt()
                if (totalSize <= 0L || storedBlockSize != blockSize || sparseFile.length() != totalSize) {
                    return null
                }
                val blockCount = ((totalSize + blockSize - 1L) / blockSize).toInt()
                val maskLen = (blockCount + 7) ushr 3
                val bitmask = ByteArray(maskLen)
                input.readFully(bitmask)
                val raf = RandomAccessFile(sparseFile, "rw")
                MirrorState(totalSize, blockSize, blockCount, bitmask, maskFile, raf)
            }
        }.getOrNull()
    }

    private fun getOrCreateState(uri: String, totalSize: Long): MirrorState {
        openStates[uri]?.let { existing ->
            if (existing.totalSize == totalSize) return existing
            runCatching { existing.close() }
            openStates.remove(uri)
        }
        tryLoadExistingState(uri)?.let { existing ->
            if (existing.totalSize == totalSize) {
                openStates[uri] = existing
                return existing
            }
            runCatching { existing.close() }
        }

        val key = sha256(uri)
        val maskFile = File(cacheDir, "$key.mask")
        val sparseFile = File(cacheDir, "$key.sparse")
        val raf = RandomAccessFile(sparseFile, "rw")
        raf.setLength(totalSize)

        val blockCount = ((totalSize + blockSize - 1L) / blockSize).toInt()
        val bitmask = ByteArray((blockCount + 7) ushr 3)
        val state = MirrorState(totalSize, blockSize, blockCount, bitmask, maskFile, raf)
        state.persistMask()
        openStates[uri] = state
        return state
    }

    private fun sha256(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(24)
    }

    companion object {
        const val DEFAULT_BLOCK_SIZE: Int = 4096
        const val DEFAULT_MAX_MULTIPART_RANGES: Int = 500
    }
}
