package com.unograce.ksqlite

import android.content.Context
import ksqlite.kapi.net.RemoteRangeClient
import java.io.Closeable
import java.io.File

/**
 * Android wrapper around [SparseMirrorRemoteRangeClient] storing sparse `.sparse` + `.mask`
 * mirror files under `context.cacheDir/remote_range_cache`.
 */
class DiskCachedRemoteRangeClient(
    delegate: RemoteRangeClient,
    cacheDir: File,
    enabled: Boolean = true
) : RemoteRangeClient, Closeable {

    private val mirror = SparseMirrorRemoteRangeClient(
        delegate = delegate,
        cacheDir = cacheDir,
        enabled = enabled
    )

    val networkRangeRequests: Int
        get() = mirror.networkRangeRequests

    val networkRangesCount: Int
        get() = mirror.networkRangesCount

    val diskCacheHits: Int
        get() = mirror.diskCacheHits

    override fun contentLength(uri: String): Long = mirror.contentLength(uri)

    override fun readRange(uri: String, startInclusive: Long, endInclusive: Long): ByteArray =
        mirror.readRange(uri, startInclusive, endInclusive)

    override fun openWithFirstChunk(uri: String, firstChunkSize: Int): Pair<Long, ByteArray>? =
        mirror.openWithFirstChunk(uri, firstChunkSize)

    fun fullyMirroredFile(uri: String): Pair<File, Int>? = mirror.fullyMirroredFile(uri)

    fun prefetchRanges(
        uri: String,
        ranges: List<LongRange>,
        maxRangesPerRequest: Int = SparseMirrorRemoteRangeClient.DEFAULT_MAX_MULTIPART_RANGES,
        multiRangeFetcher: (String, List<LongRange>) -> List<ByteArray>
    ): Int = mirror.prefetchRanges(uri, ranges, maxRangesPerRequest, multiRangeFetcher)

    override fun close() = mirror.close()

    companion object {
        fun cacheDir(context: Context): File =
            File(context.cacheDir, "remote_range_cache")

        fun clearCache(context: Context) {
            cacheDir(context).deleteRecursively()
        }
    }
}
