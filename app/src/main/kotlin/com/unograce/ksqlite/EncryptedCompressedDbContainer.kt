package com.unograce.ksqlite

import android.content.Context
import com.unograce.ksqlite.pageCodecs.DeflatePageCodec
import com.unograce.ksqlite.pageCodecs.LZ4PageCodec
import com.unograce.ksqlite.pageCodecs.XZPageCodec2
import com.unograce.ksqlite.pageCodecs.ZstdPageCodec2
import ksqlite.kapi.SQLite
import ksqlite.kapi.compress.CompressedPageVfs
import ksqlite.kapi.compress.PageCodec
import ksqlite.kapi.connection.DatabaseConnection
import ksqlite.kapi.net.RemoteRangeClient
import ksqlite.kapi.net.RemoteRangeVfs
import ksqlite.types.SqliteOpenFlag
import ksqlite.types.cipher.SqliteMcCodecType
import ksqlite.types.cipher.SqliteMcConfigParamPrefix
import java.io.File

enum class DbCodecKind(
    val id: String,
    val label: String,
    val supportsDictionary: Boolean
) {
    DEFAULT("default", "Default", false),
    DEFLATE("deflate", "Deflate", true),
    LZ4("lz4", "LZ4", false),
    XZ("xz", "XZ", true),
    ZSTD("zstd", "Zstd", true)
}

data class DbSelection(
    val codec: DbCodecKind = DbCodecKind.ZSTD,
    val useDictionary: Boolean = true
) {
    val assetFileName: String
        get() = when {
            codec == DbCodecKind.DEFAULT -> "chinook_default.db"
            useDictionary && codec.supportsDictionary -> "chinook_${codec.id}_dic.db"
            else -> "chinook_${codec.id}.db"
        }

    val displayName: String
        get() = when {
            codec == DbCodecKind.DEFAULT -> "Default (Uncompressed)"
            useDictionary && codec.supportsDictionary -> "${codec.label} + Dictionary"
            else -> codec.label
        }
}

sealed interface DbSource {
    data object LocalAsset : DbSource
    data class RemoteHttps(val url: String? = null) : DbSource
}

data class OuterContainerInfo(
    val dbFileName: String,
    val uncompressedSizeBytes: Long,
    val compressedSizeBytes: Long,
    val pageSize: Int,
    val outerPageCount: Long,
    val dictSizeBytes: Long,
    val cipherName: String,
    val transportLabel: String,
    val httpRangeRequests: () -> Int,
    val httpRangesCount: () -> Int = httpRangeRequests,
    val diskCacheHits: () -> Int = { 0 }
)

/**
 * Encapsulates all outer-container complexity:
 * - Asset extraction/bootstrapping for any selected `chinook_*.db`
 * - Optional HTTP(S) Byte-Range transport (`OkRemoteRangeClient` + `DiskCachedRemoteRangeClient` + `RemoteRangeVfs` + `LocalRangeHttpServer`)
 * - `SQLite3MultipleCiphers` ChaCha20 decryption (for compressed DBs)
 * - `CompressedPageVfs` decompression + implicit `dicts` dictionary lookup & LRU caching
 */
object EncryptedCompressedDbContainer {

    const val DEFAULT_REMOTE_CHUNK_SIZE: Int = RemoteRangeVfs.DEFAULT_CHUNK_SIZE
    const val DEFAULT_MAX_MULTIPART_RANGES: Int = SparseMirrorRemoteRangeClient.DEFAULT_MAX_MULTIPART_RANGES
    const val DEFAULT_INITIAL_PREFETCH_BYTES: Long = 131072L
    internal const val KEY_TEXT = "ksqlite-chinook-demo-key-2026"
    private const val COMPRESSED_VFS_NAME = "chinook_container_ro_vfs"
    private const val HTTPS_VFS_NAME = "chinook_https_vfs"
    private const val REMOTE_URI_KEY = "chinook_remote.db"
    private val ENCRYPTION_KEY = KEY_TEXT.encodeToByteArray()

    fun ensureExtracted(context: Context, assetName: String): File {
        ChinookBootstrapper.ensureBootstrapped(context)
        return ChinookBootstrapper.dbFile(context, assetName)
    }

    private val sqliteLock = Any()

    fun <T> withInnerConnection(
        context: Context,
        selection: DbSelection,
        source: DbSource,
        readOuterMeta: Boolean = false,
        chunkSize: Int = DEFAULT_REMOTE_CHUNK_SIZE,
        useDiskCache: Boolean = true,
        throttle: NetworkThrottleProfile = NetworkThrottleProfile.NONE,
        prefetchRanges: List<LongRange> = emptyList(),
        maxMultipartRanges: Int = DEFAULT_MAX_MULTIPART_RANGES,
        initialPrefetchBytes: Long = DEFAULT_INITIAL_PREFETCH_BYTES,
        block: (
            innerDb: DatabaseConnection,
            outerInfo: OuterContainerInfo,
            decompressCount: () -> Int
        ) -> T
    ): T = synchronized(sqliteLock) {
        when (source) {
            is DbSource.LocalAsset -> withLocalConnection(context, selection, readOuterMeta, block)
            is DbSource.RemoteHttps -> withHttpsConnection(
                context = context,
                selection = selection,
                remoteUrl = source.url,
                readOuterMeta = readOuterMeta,
                chunkSize = chunkSize,
                useDiskCache = useDiskCache,
                throttle = throttle,
                prefetchRanges = prefetchRanges,
                maxMultipartRanges = maxMultipartRanges,
                initialPrefetchBytes = initialPrefetchBytes,
                block = block
            )
        }
    }

    private fun <T> withLocalConnection(
        context: Context,
        selection: DbSelection,
        readOuterMeta: Boolean,
        block: (DatabaseConnection, OuterContainerInfo, () -> Int) -> T
    ): T {
        val dbFile = ensureExtracted(context, selection.assetFileName)
        return withLocalFileConnection(
            dbFile = dbFile,
            selection = selection,
            readOuterMeta = readOuterMeta,
            transportPrefix = "Local File (OS VFS)",
            diskCacheHits = { 0 },
            block = block
        )
    }

    private fun <T> withLocalFileConnection(
        dbFile: File,
        selection: DbSelection,
        readOuterMeta: Boolean,
        transportPrefix: String,
        diskCacheHits: () -> Int,
        block: (DatabaseConnection, OuterContainerInfo, () -> Int) -> T
    ): T {
        val sqlite = SQLite.initialize()
        try {
            if (selection.codec == DbCodecKind.DEFAULT) {
                val size = dbFile.length()
                val outerInfo = OuterContainerInfo(
                    dbFileName = selection.assetFileName,
                    uncompressedSizeBytes = size,
                    compressedSizeBytes = size,
                    pageSize = 16384,
                    outerPageCount = 0L,
                    dictSizeBytes = 0L,
                    cipherName = "None (Plain SQLite)",
                    transportLabel = transportPrefix,
                    httpRangeRequests = { 0 },
                    diskCacheHits = diskCacheHits
                )
                sqlite.open(
                    fileName = dbFile.absolutePath,
                    flags = SqliteOpenFlag.READONLY
                ).use { innerDb ->
                    return block(innerDb, outerInfo) { 0 }
                }
            }

            val rawCodec = createCodec(selection.codec)
            val codec = CountingPageCodec(rawCodec)
            try {
                val baseVfs = requireNotNull(sqlite.virtualFileSystems.default) {
                    "Default SQLite VFS is not available"
                }
                val cipherVfs = sqlite.ciphers.virtualFileSystems.create(baseVfs, makeDefault = false)
                val cipherVfsName = cipherVfs.zName

                val outerInfo = if (readOuterMeta) {
                    readOuterInfo(
                        sqlite = sqlite,
                        dbFileName = selection.assetFileName,
                        cipherVfsName = cipherVfsName,
                        fileKey = dbFile.absolutePath,
                        compressedSizeBytes = dbFile.length(),
                        transportLabel = "$transportPrefix -> ChaCha20 -> ${selection.displayName}",
                        httpRangeRequests = { 0 },
                        diskCacheHits = diskCacheHits
                    )
                } else {
                    OuterContainerInfo(
                        dbFileName = selection.assetFileName,
                        uncompressedSizeBytes = 0L,
                        compressedSizeBytes = dbFile.length(),
                        pageSize = 0,
                        outerPageCount = 0L,
                        dictSizeBytes = 0L,
                        cipherName = "ChaCha20 (SQLite3MultipleCiphers)",
                        transportLabel = "$transportPrefix -> ChaCha20 -> ${selection.displayName}",
                        httpRangeRequests = { 0 },
                        diskCacheHits = diskCacheHits
                    )
                }

                val vfs = CompressedPageVfs(
                    name = COMPRESSED_VFS_NAME,
                    codec = codec,
                    cacheCapacity = 32,
                    ownsOuterConnection = true,
                    outerOpener = { fileName ->
                        val path = requireNotNull(fileName) { "Outer database fileName must not be null" }
                        openEncryptedOuter(sqlite, cipherVfsName, path)
                    }
                )
                sqlite.virtualFileSystems.register(vfs, makeDefault = false)
                try {
                    sqlite.open(
                        fileName = dbFile.absolutePath,
                        flags = SqliteOpenFlag.READONLY,
                        vfs = COMPRESSED_VFS_NAME
                    ).use { innerDb ->
                        return block(innerDb, outerInfo) { codec.decompressCount }
                    }
                } finally {
                    sqlite.virtualFileSystems.unregister(vfs)
                    vfs.close()
                    cipherVfs.close()
                }
            } finally {
                if (rawCodec is AutoCloseable) rawCodec.close()
            }
        } finally {
            sqlite.close()
        }
    }

    private fun <T> withHttpsConnection(
        context: Context,
        selection: DbSelection,
        remoteUrl: String?,
        readOuterMeta: Boolean,
        chunkSize: Int,
        useDiskCache: Boolean,
        throttle: NetworkThrottleProfile,
        prefetchRanges: List<LongRange>,
        maxMultipartRanges: Int,
        initialPrefetchBytes: Long,
        block: (DatabaseConnection, OuterContainerInfo, () -> Int) -> T
    ): T {
        val cleanRemoteUrl = remoteUrl?.takeIf { it.isNotBlank() }
        val cacheKeyPrefix = if (cleanRemoteUrl == null) "local:${selection.assetFileName}" else cleanRemoteUrl
        val okHttpClient = OkRemoteRangeClient()
        var localServer: LocalRangeHttpServer? = null
        val mappedDelegate = object : RemoteRangeClient {
            private fun resolveUrl(uri: String): String {
                if (uri == REMOTE_URI_KEY || uri == cacheKeyPrefix) {
                    return cleanRemoteUrl ?: localServer!!.url
                }
                return uri
            }

            override fun contentLength(uri: String): Long =
                okHttpClient.contentLength(resolveUrl(uri))

            override fun readRange(uri: String, startInclusive: Long, endInclusive: Long): ByteArray =
                okHttpClient.readRange(resolveUrl(uri), startInclusive, endInclusive)

            override fun openWithFirstChunk(uri: String, firstChunkSize: Int): Pair<Long, ByteArray>? =
                okHttpClient.openWithFirstChunk(resolveUrl(uri), firstChunkSize)
        }
        val useSessionMirror = !useDiskCache && prefetchRanges.isNotEmpty()
        val sessionTempDir = if (useSessionMirror) {
            File(context.cacheDir, "prefetch_session_tmp").apply {
                deleteRecursively()
                mkdirs()
            }
        } else null
        val diskClient = DiskCachedRemoteRangeClient(
            delegate = mappedDelegate,
            cacheDir = sessionTempDir ?: DiskCachedRemoteRangeClient.cacheDir(context),
            enabled = useDiskCache || useSessionMirror
        )

        val fullyMirrored = if (useDiskCache) diskClient.fullyMirroredFile(cacheKeyPrefix) else null
        if (fullyMirrored != null) {
            diskClient.close()
            return withLocalFileConnection(
                dbFile = fullyMirrored.first,
                selection = selection,
                readOuterMeta = readOuterMeta,
                transportPrefix = "Mirrored Cache (100% OS VFS)",
                diskCacheHits = { fullyMirrored.second },
                block = block
            )
        }

        if (cleanRemoteUrl == null) {
            localServer = LocalRangeHttpServer(
                file = ensureExtracted(context, selection.assetFileName),
                latencyMs = throttle.latencyMs,
                bytesPerSecond = throttle.bytesPerSecond
            )
        }
        if (prefetchRanges.isNotEmpty()) {
            val combined = if (initialPrefetchBytes > 0L) {
                listOf(0L until initialPrefetchBytes) + prefetchRanges
            } else {
                prefetchRanges
            }
            diskClient.prefetchRanges(
                uri = cacheKeyPrefix,
                ranges = combined,
                maxRangesPerRequest = maxMultipartRanges
            ) { uri, merged ->
                okHttpClient.readRanges(
                    if (uri == REMOTE_URI_KEY || uri == cacheKeyPrefix) (cleanRemoteUrl ?: localServer!!.url) else uri,
                    merged
                )
            }
        }
        val client = object : RemoteRangeClient {
            private fun cacheUri(uri: String): String =
                if (uri == REMOTE_URI_KEY) cacheKeyPrefix else uri

            override fun contentLength(uri: String): Long = diskClient.contentLength(cacheUri(uri))
            override fun readRange(uri: String, startInclusive: Long, endInclusive: Long): ByteArray =
                diskClient.readRange(cacheUri(uri), startInclusive, endInclusive)
            override fun openWithFirstChunk(uri: String, firstChunkSize: Int): Pair<Long, ByteArray>? =
                diskClient.openWithFirstChunk(cacheUri(uri), firstChunkSize)
        }

        val sqlite = SQLite.initialize()
        try {
            val httpsVfs = RemoteRangeVfs(
                name = HTTPS_VFS_NAME,
                client = client,
                chunkSize = if (prefetchRanges.isNotEmpty()) 4096 else chunkSize,
                cacheCapacity = 128,
                maxReadAheadChunks = if (prefetchRanges.isNotEmpty()) 1 else RemoteRangeVfs.DEFAULT_MAX_READ_AHEAD_CHUNKS
            )
            sqlite.virtualFileSystems.register(httpsVfs, makeDefault = false)
            try {
                val baseVfs = requireNotNull(sqlite.virtualFileSystems.find(HTTPS_VFS_NAME)) {
                    "HTTPS VFS not registered"
                }

                if (selection.codec == DbCodecKind.DEFAULT) {
                    val size = if (readOuterMeta) client.contentLength(REMOTE_URI_KEY) else 0L
                    val outerInfo = OuterContainerInfo(
                        dbFileName = selection.assetFileName,
                        uncompressedSizeBytes = size,
                        compressedSizeBytes = size,
                        pageSize = 16384,
                        outerPageCount = 0L,
                        dictSizeBytes = 0L,
                        cipherName = "None (Plain SQLite)",
                        transportLabel = if (localServer != null) {
                            "HTTP Range (chunk=${chunkSize / 1024}KB)"
                        } else {
                            "HTTPS Range (chunk=${chunkSize / 1024}KB)"
                        },
                        httpRangeRequests = { diskClient.networkRangeRequests },
                        httpRangesCount = { diskClient.networkRangesCount },
                        diskCacheHits = { diskClient.diskCacheHits }
                    )
                    sqlite.open(
                        fileName = REMOTE_URI_KEY,
                        flags = SqliteOpenFlag.READONLY,
                        vfs = HTTPS_VFS_NAME
                    ).use { innerDb ->
                        return block(innerDb, outerInfo) { 0 }
                    }
                }

                val rawCodec = createCodec(selection.codec)
                val codec = CountingPageCodec(rawCodec)
                try {
                    val cipherVfs = sqlite.ciphers.virtualFileSystems.create(baseVfs, makeDefault = false)
                    val cipherVfsName = cipherVfs.zName
                    val transportLabel = if (localServer != null) {
                        "HTTP Range (${chunkSize / 1024}KB) -> ChaCha20 -> ${selection.displayName}"
                    } else {
                        "HTTPS Range (${chunkSize / 1024}KB) -> ChaCha20 -> ${selection.displayName}"
                    }

                    val outerInfo = if (readOuterMeta) {
                        val compressedSizeBytes = client.contentLength(REMOTE_URI_KEY)
                        readOuterInfo(
                            sqlite = sqlite,
                            dbFileName = selection.assetFileName,
                            cipherVfsName = cipherVfsName,
                            fileKey = REMOTE_URI_KEY,
                            compressedSizeBytes = compressedSizeBytes,
                            transportLabel = transportLabel,
                            httpRangeRequests = { diskClient.networkRangeRequests },
                            httpRangesCount = { diskClient.networkRangesCount },
                            diskCacheHits = { diskClient.diskCacheHits }
                        )
                    } else {
                        OuterContainerInfo(
                            dbFileName = selection.assetFileName,
                            uncompressedSizeBytes = 0L,
                            compressedSizeBytes = 0L,
                            pageSize = 0,
                            outerPageCount = 0L,
                            dictSizeBytes = 0L,
                            cipherName = "ChaCha20 (SQLite3MultipleCiphers)",
                            transportLabel = transportLabel,
                            httpRangeRequests = { diskClient.networkRangeRequests },
                            httpRangesCount = { diskClient.networkRangesCount },
                            diskCacheHits = { diskClient.diskCacheHits }
                        )
                    }

                    val vfs = CompressedPageVfs(
                        name = COMPRESSED_VFS_NAME,
                        codec = codec,
                        cacheCapacity = 32,
                        ownsOuterConnection = true,
                        outerOpener = { uri ->
                            val targetUri = requireNotNull(uri) { "Outer database URL must not be null" }
                            openEncryptedOuter(sqlite, cipherVfsName, targetUri)
                        }
                    )
                    sqlite.virtualFileSystems.register(vfs, makeDefault = false)
                    try {
                        sqlite.open(
                            fileName = REMOTE_URI_KEY,
                            flags = SqliteOpenFlag.READONLY,
                            vfs = COMPRESSED_VFS_NAME
                        ).use { innerDb ->
                            return block(innerDb, outerInfo) { codec.decompressCount }
                        }
                    } finally {
                        sqlite.virtualFileSystems.unregister(vfs)
                        vfs.close()
                        cipherVfs.close()
                    }
                } finally {
                    if (rawCodec is AutoCloseable) rawCodec.close()
                }
            } finally {
                sqlite.virtualFileSystems.unregister(httpsVfs)
                httpsVfs.close()
            }
        } finally {
            sqlite.close()
            diskClient.close()
            sessionTempDir?.deleteRecursively()
            localServer?.close()
        }
    }

    private fun createCodec(kind: DbCodecKind): PageCodec = when (kind) {
        DbCodecKind.DEFLATE -> DeflatePageCodec()
        DbCodecKind.LZ4 -> LZ4PageCodec(highCompression = true)
        DbCodecKind.XZ -> XZPageCodec2()
        DbCodecKind.ZSTD -> ZstdPageCodec2()
        DbCodecKind.DEFAULT -> error("DEFAULT does not use a PageCodec")
    }

    private fun openEncryptedOuter(
        sqlite: SQLite,
        cipherVfsName: String,
        path: String
    ): DatabaseConnection = sqlite.open(
        fileName = path,
        flags = SqliteOpenFlag.READONLY,
        vfs = cipherVfsName
    ).also { outerDb ->
        outerDb.cipherConfig.setCipher(
            SqliteMcCodecType.CHACHA20,
            SqliteMcConfigParamPrefix.None
        )
        outerDb.setKey(ENCRYPTION_KEY)
    }

    private fun readOuterInfo(
        sqlite: SQLite,
        dbFileName: String,
        cipherVfsName: String,
        fileKey: String,
        compressedSizeBytes: Long,
        transportLabel: String,
        httpRangeRequests: () -> Int,
        httpRangesCount: () -> Int = httpRangeRequests,
        diskCacheHits: () -> Int = { 0 }
    ): OuterContainerInfo {
        var uncompressedSizeBytes = 0L
        var pageSize = 0
        var outerPageCount = 0L
        var dictSizeBytes = 0L

        openEncryptedOuter(sqlite, cipherVfsName, fileKey).use { outerDb ->
            outerDb.prepare("SELECT value FROM meta WHERE key = 'file_size';").use { stmt ->
                uncompressedSizeBytes = checkNotNull(stmt.step()).getLong(0)
            }
            outerDb.prepare("SELECT value FROM meta WHERE key = 'page_size';").use { stmt ->
                pageSize = checkNotNull(stmt.step()).getLong(0).toInt()
            }
            outerDb.prepare("SELECT COUNT(*) FROM pages;").use { stmt ->
                outerPageCount = checkNotNull(stmt.step()).getLong(0)
            }
            val hasDicts = outerDb.prepare(
                "SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = 'dicts';"
            ).use { it.step() != null }
            if (hasDicts) {
                outerDb.prepare("SELECT COALESCE(SUM(length(data)), 0) FROM dicts;").use { stmt ->
                    dictSizeBytes = checkNotNull(stmt.step()).getLong(0)
                }
            }
        }

        return OuterContainerInfo(
            dbFileName = dbFileName,
            uncompressedSizeBytes = uncompressedSizeBytes,
            compressedSizeBytes = compressedSizeBytes,
            pageSize = pageSize,
            outerPageCount = outerPageCount,
            dictSizeBytes = dictSizeBytes,
            cipherName = "ChaCha20 (SQLite3MultipleCiphers)",
            transportLabel = transportLabel,
            httpRangeRequests = httpRangeRequests,
            httpRangesCount = httpRangesCount,
            diskCacheHits = diskCacheHits
        )
    }

    fun <T> withOuterConnection(
        context: Context,
        selection: DbSelection,
        block: (DatabaseConnection) -> T
    ): T = synchronized(sqliteLock) {
        val dbFile = ensureExtracted(context, selection.assetFileName)
        val sqlite = SQLite.initialize()
        try {
            if (selection.codec == DbCodecKind.DEFAULT) {
                sqlite.open(
                    fileName = dbFile.absolutePath,
                    flags = SqliteOpenFlag.READONLY
                ).use(block)
            } else {
                val baseVfs = requireNotNull(sqlite.virtualFileSystems.default) {
                    "Default SQLite VFS is not available"
                }
                val cipherVfs = sqlite.ciphers.virtualFileSystems.create(baseVfs, makeDefault = false)
                try {
                    openEncryptedOuter(sqlite, cipherVfs.zName, dbFile.absolutePath).use(block)
                } finally {
                    cipherVfs.close()
                }
            }
        } finally {
            sqlite.close()
        }
    }

    fun prefetchMultipartAndMeasure(
        context: Context,
        selection: DbSelection,
        remoteUrl: String?,
        ranges: List<LongRange>,
        throttle: NetworkThrottleProfile
    ): Pair<Int, Long> = synchronized(sqliteLock) {
        val cleanRemoteUrl = remoteUrl?.takeIf { it.isNotBlank() }
        val localServer = if (cleanRemoteUrl == null) {
            LocalRangeHttpServer(
                file = ensureExtracted(context, selection.assetFileName),
                latencyMs = throttle.latencyMs,
                bytesPerSecond = throttle.bytesPerSecond
            )
        } else null

        val targetUrl = cleanRemoteUrl ?: localServer!!.url
        val okClient = OkRemoteRangeClient()
        val tempDir = File(context.cacheDir, "multipart_demo_tmp").apply {
            deleteRecursively()
            mkdirs()
        }
        val mirror = SparseMirrorRemoteRangeClient(
            delegate = okClient,
            cacheDir = tempDir,
            enabled = true
        )
        try {
            val httpCount = mirror.prefetchRanges(targetUrl, ranges) { uri, merged ->
                okClient.readRanges(uri, merged)
            }
            val bytesServed = localServer?.bytesServed?.get() ?: ranges.sumOf { it.last - it.first + 1L }
            return httpCount to bytesServed
        } finally {
            mirror.close()
            tempDir.deleteRecursively()
            localServer?.close()
        }
    }
}

internal class CountingPageCodec(
    private val delegate: PageCodec
) : PageCodec {
    @Volatile
    var decompressCount: Int = 0
        private set

    fun resetStats() {
        decompressCount = 0
    }

    override fun compress(input: ByteArray, dictionary: ByteArray?): ByteArray =
        delegate.compress(input, dictionary)

    override fun decompress(input: ByteArray, dictionary: ByteArray?): ByteArray {
        decompressCount++
        return delegate.decompress(input, dictionary)
    }
}
