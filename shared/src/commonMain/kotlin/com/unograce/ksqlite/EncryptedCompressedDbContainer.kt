package com.unograce.ksqlite

import com.unograce.ksqlite.pageCodecs.DeflatePageCodec
import com.unograce.ksqlite.pageCodecs.LZ4PageCodec
import com.unograce.ksqlite.pageCodecs.XZPageCodec2
import com.unograce.ksqlite.pageCodecs.ZstdPageCodec2
import ksqlite.kapi.SQLite
import ksqlite.kapi.compress.CompressedPageVfs
import ksqlite.kapi.compress.CipherAlgorithm
import ksqlite.kapi.compress.CryptoRegistry
import ksqlite.kapi.compress.EncryptingVfs
import ksqlite.kapi.compress.PageCodec
import ksqlite.kapi.connection.DatabaseConnection
import ksqlite.kapi.net.RemoteRangeClient
import ksqlite.kapi.net.RemoteRangeVfs
import ksqlite.types.SqliteOpenFlag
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

enum class DbPrepMode(
    val id: String,
    val label: String
) {
    PLAIN("plain", "Plain"),
    COMPRESSION_ONLY("comp", "Compression Only"),
    COMPRESSED_AND_ENCRYPTED("comp_kmp_vfs", "Compressed + Encrypted")
}

data class DbSelection(
    val codec: DbCodecKind = DbCodecKind.ZSTD,
    val useDictionary: Boolean = true,
    val dbName: String = "Chinook",
    val prepMode: DbPrepMode = DbPrepMode.COMPRESSED_AND_ENCRYPTED,
    val cipherAlgorithm: CipherAlgorithm = CryptoRegistry.availableAlgorithms().firstOrNull()
        ?: CipherAlgorithm.AES_GCM_256
) {
    val usesCompression: Boolean
        get() = prepMode == DbPrepMode.COMPRESSION_ONLY ||
            prepMode == DbPrepMode.COMPRESSED_AND_ENCRYPTED

    val usesEncryption: Boolean
        get() = prepMode == DbPrepMode.COMPRESSED_AND_ENCRYPTED

    val effectiveCodec: DbCodecKind
        get() = when {
            !usesCompression -> DbCodecKind.DEFAULT
            codec == DbCodecKind.DEFAULT -> DbCodecKind.ZSTD
            else -> codec
        }

    val assetFileName: String
        get() {
            val prefix = dbName.lowercase()
            return when (prepMode) {
                DbPrepMode.PLAIN -> "${prefix}_plain.db"
                DbPrepMode.COMPRESSION_ONLY -> {
                    val c = effectiveCodec
                    val dictSuffix = if (useDictionary && c.supportsDictionary) "_dic" else ""
                    "${prefix}_${prepMode.id}_${c.id}$dictSuffix.db"
                }
                DbPrepMode.COMPRESSED_AND_ENCRYPTED -> {
                    val c = effectiveCodec
                    val dictSuffix = if (useDictionary && c.supportsDictionary) "_dic" else ""
                    "${prefix}_${prepMode.id}_${c.id}${dictSuffix}_${cipherAlgorithm.id}.db"
                }
            }
        }

    val displayName: String
        get() = when (prepMode) {
            DbPrepMode.PLAIN -> "Plain (Uncompressed)"
            DbPrepMode.COMPRESSION_ONLY,
            DbPrepMode.COMPRESSED_AND_ENCRYPTED -> {
                val c = effectiveCodec
                val dictLabel = if (useDictionary && c.supportsDictionary) " + Dictionary" else ""
                val encLabel = if (usesEncryption) {
                    " + ${cipherAlgorithm.label}"
                } else {
                    " (No Encryption)"
                }
                "${c.label}$dictLabel$encLabel"
            }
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
 * Encapsulates all outer-container complexity in pure KMP:
 * - Asset preparation & caching via [PlatformDbEnvironment]
 * - Optional HTTP(S) Byte-Range transport (`KtorRemoteRangeClient` + `SparseMirrorRemoteRangeClient` + `RemoteRangeVfs`)
 * - C (`SQLite3MultipleCiphers`) or KMP (`whyoleg/cryptography-kotlin` via `EncryptingPageCodec`) encryption
 * - `CompressedPageVfs` decompression + implicit `dicts` dictionary lookup & LRU caching
 */
object EncryptedCompressedDbContainer {

    const val DEFAULT_REMOTE_CHUNK_SIZE: Int = RemoteRangeVfs.DEFAULT_CHUNK_SIZE
    const val DEFAULT_MAX_MULTIPART_RANGES: Int = SparseMirrorRemoteRangeClient.DEFAULT_MAX_MULTIPART_RANGES
    const val DEFAULT_INITIAL_PREFETCH_BYTES: Long = 131072L
    internal const val KEY_TEXT = "ksqlite-chinook-demo-key-2026"
    private const val COMPRESSED_VFS_NAME = "chinook_container_ro_vfs"
    private const val ENCRYPTED_VFS_NAME = "chinook_kmp_outer_ro_vfs"
    private const val HTTPS_VFS_NAME = "chinook_https_vfs"
    private const val REMOTE_URI_KEY = "chinook_remote.db"
    internal val ENCRYPTION_KEY = KEY_TEXT.encodeToByteArray()

    fun remoteCacheDir(env: PlatformDbEnvironment): File =
        File(env.cacheDir, "remote_range_cache").apply { mkdirs() }

    fun clearRemoteRangeCache(env: PlatformDbEnvironment) {
        File(env.cacheDir, "remote_range_cache").deleteRecursively()
    }

    fun ensurePrepped(
        env: PlatformDbEnvironment,
        selection: DbSelection,
        forceRebuild: Boolean = false,
        onProgress: (String) -> Unit = {}
    ): File {
        val asset = DbAssetScanner.discoverAssets(env)
            .firstOrNull { it.name.equals(selection.dbName, ignoreCase = true) }
            ?: AssetDbEntry(selection.dbName, "${selection.dbName}.db", isSqlScript = false)
        return DbAssetPrepper.ensurePrepped(
            env = env,
            asset = asset,
            selection = selection,
            forceRebuild = forceRebuild,
            onProgress = onProgress
        )
    }

    internal val sqliteLock = Any()

    fun <T> withInnerConnection(
        env: PlatformDbEnvironment,
        selection: DbSelection,
        source: DbSource = DbSource.LocalAsset,
        readOuterMeta: Boolean = true,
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
            is DbSource.LocalAsset -> withLocalConnection(env, selection, readOuterMeta, block)
            is DbSource.RemoteHttps -> withHttpsConnection(
                env = env,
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
        env: PlatformDbEnvironment,
        selection: DbSelection,
        readOuterMeta: Boolean,
        block: (DatabaseConnection, OuterContainerInfo, () -> Int) -> T
    ): T {
        val dbFile = ensurePrepped(env, selection)
        return withLocalFileConnection(
            dbFile = dbFile,
            selection = selection,
            readOuterMeta = readOuterMeta,
            transportPrefix = "Local File (${env.platformName} OS VFS)",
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
            if (!selection.usesCompression) {
                val size = dbFile.length()
                val outerInfo = OuterContainerInfo(
                    dbFileName = selection.assetFileName,
                    uncompressedSizeBytes = size,
                    compressedSizeBytes = size,
                    pageSize = 4096,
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

            val rawCodec = createCodec(selection.effectiveCodec)
            val codec = CountingPageCodec(rawCodec)
            try {
                val encryptingVfs = if (selection.usesEncryption) {
                    EncryptingVfs(
                        name = ENCRYPTED_VFS_NAME,
                        client = LocalFileRangeClient(dbFile),
                        cipher = CryptoRegistry.createCipher(selection.cipherAlgorithm, ENCRYPTION_KEY)
                    ).also { sqlite.virtualFileSystems.register(it, makeDefault = false) }
                } else null
                val outerVfsName = if (encryptingVfs != null) ENCRYPTED_VFS_NAME else null
                val cipherLabel = if (selection.usesEncryption) {
                    selection.cipherAlgorithm.label
                } else {
                    "None"
                }
                val chainLabel = if (selection.usesEncryption) {
                    "$transportPrefix -> ${selection.cipherAlgorithm.label} -> ${selection.displayName}"
                } else {
                    "$transportPrefix -> ${selection.displayName}"
                }
                val compressedSizeBytes = dbFile.length()
                var capturedOuterInfo: OuterContainerInfo? = null

                val vfs = CompressedPageVfs(
                    name = COMPRESSED_VFS_NAME,
                    codec = codec,
                    cacheCapacity = 32,
                    ownsOuterConnection = true,
                    outerOpener = { fileName ->
                        val path = requireNotNull(fileName) { "Outer database fileName must not be null" }
                        val outerDb = if (selection.usesEncryption) {
                            sqlite.open(fileName = path, flags = SqliteOpenFlag.READONLY, vfs = requireNotNull(outerVfsName))
                        } else {
                            sqlite.open(fileName = path, flags = SqliteOpenFlag.READONLY)
                        }
                        if (readOuterMeta && capturedOuterInfo == null) {
                            capturedOuterInfo = extractOuterInfoFromOpenDb(
                                outerDb = outerDb,
                                dbFileName = selection.assetFileName,
                                compressedSizeBytes = compressedSizeBytes,
                                transportLabel = chainLabel,
                                cipherName = cipherLabel,
                                httpRangeRequests = { 0 },
                                diskCacheHits = diskCacheHits
                            )
                        }
                        outerDb
                    }
                )
                sqlite.virtualFileSystems.register(vfs, makeDefault = false)
                try {
                    sqlite.open(
                        fileName = dbFile.absolutePath,
                        flags = SqliteOpenFlag.READONLY,
                        vfs = COMPRESSED_VFS_NAME
                    ).use { innerDb ->
                        val outerInfo = capturedOuterInfo ?: OuterContainerInfo(
                            dbFileName = selection.assetFileName,
                            uncompressedSizeBytes = 0L,
                            compressedSizeBytes = compressedSizeBytes,
                            pageSize = 0,
                            outerPageCount = 0L,
                            dictSizeBytes = 0L,
                            cipherName = cipherLabel,
                            transportLabel = chainLabel,
                            httpRangeRequests = { 0 },
                            diskCacheHits = diskCacheHits
                        )
                        return block(innerDb, outerInfo) { codec.decompressCount }
                    }
                } finally {
                    sqlite.virtualFileSystems.unregister(vfs)
                    vfs.close()
                    if (encryptingVfs != null) {
                        sqlite.virtualFileSystems.unregister(encryptingVfs)
                        encryptingVfs.close()
                    }
                }
            } finally {
                if (rawCodec is AutoCloseable) rawCodec.close()
            }
        } finally {
            sqlite.close()
        }
    }

    private fun <T> withHttpsConnection(
        env: PlatformDbEnvironment,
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
        val ktorClient = KtorRemoteRangeClient()
        var localServer: LocalRangeHttpServer? = null
        val mappedDelegate = object : RemoteRangeClient {
            private fun resolveUrl(uri: String): String {
                if (uri == REMOTE_URI_KEY || uri == cacheKeyPrefix) {
                    return cleanRemoteUrl ?: localServer!!.url
                }
                return uri
            }

            override fun contentLength(uri: String): Long =
                ktorClient.contentLength(resolveUrl(uri))

            override fun readRange(uri: String, startInclusive: Long, endInclusive: Long): ByteArray =
                ktorClient.readRange(resolveUrl(uri), startInclusive, endInclusive)

            override fun openWithFirstChunk(uri: String, firstChunkSize: Int): Pair<Long, ByteArray>? =
                ktorClient.openWithFirstChunk(resolveUrl(uri), firstChunkSize)
        }
        val useSessionMirror = !useDiskCache && prefetchRanges.isNotEmpty()
        val sessionTempDir = if (useSessionMirror) {
            File(env.cacheDir, "prefetch_session_tmp").apply {
                deleteRecursively()
                mkdirs()
            }
        } else null
        val diskClient = SparseMirrorRemoteRangeClient(
            delegate = mappedDelegate,
            cacheDir = sessionTempDir ?: remoteCacheDir(env),
            enabled = useDiskCache || useSessionMirror
        )

        val fullyMirrored = if (useDiskCache) diskClient.fullyMirroredFile(cacheKeyPrefix) else null
        if (fullyMirrored != null) {
            diskClient.close()
            ktorClient.close()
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
                file = ensurePrepped(env, selection),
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
                ktorClient.readRanges(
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
                if (!selection.usesCompression) {
                    val size = if (readOuterMeta) client.contentLength(REMOTE_URI_KEY) else 0L
                    val outerInfo = OuterContainerInfo(
                        dbFileName = selection.assetFileName,
                        uncompressedSizeBytes = size,
                        compressedSizeBytes = size,
                        pageSize = 4096,
                        outerPageCount = 0L,
                        dictSizeBytes = 0L,
                        cipherName = "None (Plain SQLite)",
                        transportLabel = if (localServer != null) {
                            "Ktor HTTP Range (chunk=${chunkSize / 1024}KB)"
                        } else {
                            "Ktor HTTPS Range (chunk=${chunkSize / 1024}KB)"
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

                val rawCodec = createCodec(selection.effectiveCodec)
                val codec = CountingPageCodec(rawCodec)
                try {
                    val encryptingVfs = if (selection.usesEncryption) {
                        val effectiveChunk = if (prefetchRanges.isNotEmpty()) 4096 else chunkSize
                        val effectiveReadAhead = if (prefetchRanges.isNotEmpty()) 1 else RemoteRangeVfs.DEFAULT_MAX_READ_AHEAD_CHUNKS
                        EncryptingVfs(
                            name = ENCRYPTED_VFS_NAME,
                            client = ChunkedRemoteRangeClient(
                                delegate = client,
                                chunkSize = effectiveChunk,
                                maxReadAheadChunks = effectiveReadAhead
                            ),
                            cipher = CryptoRegistry.createCipher(selection.cipherAlgorithm, ENCRYPTION_KEY)
                        ).also { sqlite.virtualFileSystems.register(it, makeDefault = false) }
                    } else null
                    val outerVfsName = if (encryptingVfs != null) ENCRYPTED_VFS_NAME else HTTPS_VFS_NAME
                    val cipherLabel = if (selection.usesEncryption) {
                        selection.cipherAlgorithm.label
                    } else {
                        "None"
                    }
                    val encHop = if (selection.usesEncryption) {
                        " -> ${selection.cipherAlgorithm.label}"
                    } else {
                        ""
                    }
                    val transportLabel = if (localServer != null) {
                        "Ktor HTTP Range (${chunkSize / 1024}KB)$encHop -> ${selection.displayName}"
                    } else {
                        "Ktor HTTPS Range (${chunkSize / 1024}KB)$encHop -> ${selection.displayName}"
                    }
                    val compressedSizeBytes = if (readOuterMeta) client.contentLength(REMOTE_URI_KEY) else 0L
                    var capturedOuterInfo: OuterContainerInfo? = null

                    val vfs = CompressedPageVfs(
                        name = COMPRESSED_VFS_NAME,
                        codec = codec,
                        cacheCapacity = 32,
                        ownsOuterConnection = true,
                        outerOpener = { uri ->
                            val targetUri = requireNotNull(uri) { "Outer database URL must not be null" }
                            val outerDb = sqlite.open(
                                fileName = targetUri,
                                flags = SqliteOpenFlag.READONLY,
                                vfs = outerVfsName
                            )
                            if (readOuterMeta && capturedOuterInfo == null) {
                                capturedOuterInfo = extractOuterInfoFromOpenDb(
                                    outerDb = outerDb,
                                    dbFileName = selection.assetFileName,
                                    compressedSizeBytes = compressedSizeBytes,
                                    transportLabel = transportLabel,
                                    cipherName = cipherLabel,
                                    httpRangeRequests = { diskClient.networkRangeRequests },
                                    httpRangesCount = { diskClient.networkRangesCount },
                                    diskCacheHits = { diskClient.diskCacheHits }
                                )
                            }
                            outerDb
                        }
                    )
                    sqlite.virtualFileSystems.register(vfs, makeDefault = false)
                    try {
                        sqlite.open(
                            fileName = REMOTE_URI_KEY,
                            flags = SqliteOpenFlag.READONLY,
                            vfs = COMPRESSED_VFS_NAME
                        ).use { innerDb ->
                            val outerInfo = capturedOuterInfo ?: OuterContainerInfo(
                                dbFileName = selection.assetFileName,
                                uncompressedSizeBytes = 0L,
                                compressedSizeBytes = compressedSizeBytes,
                                pageSize = 0,
                                outerPageCount = 0L,
                                dictSizeBytes = 0L,
                                cipherName = cipherLabel,
                                transportLabel = transportLabel,
                                httpRangeRequests = { diskClient.networkRangeRequests },
                                httpRangesCount = { diskClient.networkRangesCount },
                                diskCacheHits = { diskClient.diskCacheHits }
                            )
                            return block(innerDb, outerInfo) { codec.decompressCount }
                        }
                    } finally {
                        sqlite.virtualFileSystems.unregister(vfs)
                        vfs.close()
                        if (encryptingVfs != null) {
                            sqlite.virtualFileSystems.unregister(encryptingVfs)
                            encryptingVfs.close()
                        }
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
            ktorClient.close()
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

    private fun extractOuterInfoFromOpenDb(
        outerDb: DatabaseConnection,
        dbFileName: String,
        compressedSizeBytes: Long,
        transportLabel: String,
        cipherName: String,
        httpRangeRequests: () -> Int,
        httpRangesCount: () -> Int = httpRangeRequests,
        diskCacheHits: () -> Int = { 0 }
    ): OuterContainerInfo {
        var uncompressedSizeBytes = 0L
        var pageSize = 0
        var outerPageCount = 0L
        var dictSizeBytes = 0L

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

        return OuterContainerInfo(
            dbFileName = dbFileName,
            uncompressedSizeBytes = uncompressedSizeBytes,
            compressedSizeBytes = compressedSizeBytes,
            pageSize = pageSize,
            outerPageCount = outerPageCount,
            dictSizeBytes = dictSizeBytes,
            cipherName = cipherName,
            transportLabel = transportLabel,
            httpRangeRequests = httpRangeRequests,
            httpRangesCount = httpRangesCount,
            diskCacheHits = diskCacheHits
        )
    }

    fun <T> withOuterConnection(
        env: PlatformDbEnvironment,
        selection: DbSelection,
        block: (DatabaseConnection) -> T
    ): T = synchronized(sqliteLock) {
        val dbFile = ensurePrepped(env, selection)
        val sqlite = SQLite.initialize()
        try {
            if (selection.usesEncryption) {
                val encryptingVfs = EncryptingVfs(
                    name = ENCRYPTED_VFS_NAME,
                    client = LocalFileRangeClient(dbFile),
                    cipher = CryptoRegistry.createCipher(selection.cipherAlgorithm, ENCRYPTION_KEY)
                )
                sqlite.virtualFileSystems.register(encryptingVfs, makeDefault = false)
                try {
                    sqlite.open(
                        fileName = dbFile.absolutePath,
                        flags = SqliteOpenFlag.READONLY,
                        vfs = ENCRYPTED_VFS_NAME
                    ).use(block)
                } finally {
                    sqlite.virtualFileSystems.unregister(encryptingVfs)
                    encryptingVfs.close()
                }
            } else {
                sqlite.open(
                    fileName = dbFile.absolutePath,
                    flags = SqliteOpenFlag.READONLY
                ).use(block)
            }
        } finally {
            sqlite.close()
        }
    }

    fun prefetchMultipartAndMeasure(
        env: PlatformDbEnvironment,
        selection: DbSelection,
        remoteUrl: String?,
        ranges: List<LongRange>,
        throttle: NetworkThrottleProfile
    ): Pair<Int, Long> = synchronized(sqliteLock) {
        val cleanRemoteUrl = remoteUrl?.takeIf { it.isNotBlank() }
        val localServer = if (cleanRemoteUrl == null) {
            LocalRangeHttpServer(
                file = ensurePrepped(env, selection),
                latencyMs = throttle.latencyMs,
                bytesPerSecond = throttle.bytesPerSecond
            )
        } else null

        val targetUrl = cleanRemoteUrl ?: localServer!!.url
        val ktorClient = KtorRemoteRangeClient()
        val tempDir = File(env.cacheDir, "multipart_demo_tmp").apply {
            deleteRecursively()
            mkdirs()
        }
        val mirror = SparseMirrorRemoteRangeClient(
            delegate = ktorClient,
            cacheDir = tempDir,
            enabled = true
        )
        try {
            val httpCount = mirror.prefetchRanges(targetUrl, ranges) { uri, merged ->
                ktorClient.readRanges(uri, merged)
            }
            val bytesServed = localServer?.bytesServed?.get() ?: ranges.sumOf { it.last - it.first + 1L }
            return httpCount to bytesServed
        } finally {
            mirror.close()
            ktorClient.close()
            tempDir.deleteRecursively()
            localServer?.close()
        }
    }
}

internal class CountingPageCodec(
    private val delegate: PageCodec
) : PageCodec, AutoCloseable {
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

    override fun close() {
        if (delegate is AutoCloseable) {
            delegate.close()
        }
    }
}

private class LocalFileRangeClient(private val file: File) : RemoteRangeClient {
    private val raf = java.io.RandomAccessFile(file, "r")
    private val lock = Any()

    override fun contentLength(uri: String): Long = file.length()

    override fun readRange(uri: String, startInclusive: Long, endInclusive: Long): ByteArray = synchronized(lock) {
        val len = (endInclusive - startInclusive + 1L).toInt().coerceAtLeast(0)
        if (len == 0) return ByteArray(0)
        val buf = ByteArray(len)
        raf.seek(startInclusive)
        var off = 0
        while (off < len) {
            val read = raf.read(buf, off, len - off)
            if (read <= 0) break
            off += read
        }
        if (off == len) buf else buf.copyOf(off)
    }
}

private class ChunkedRemoteRangeClient(
    private val delegate: RemoteRangeClient,
    private val chunkSize: Int,
    private val cacheCapacity: Int = 128,
    private val maxReadAheadChunks: Int = RemoteRangeVfs.DEFAULT_MAX_READ_AHEAD_CHUNKS
) : RemoteRangeClient {
    private val cache = LinkedHashMap<Long, ByteArray>(cacheCapacity, 0.75f, true)
    private var totalLength: Long = -1L
    private var lastChunkIndex: Long = -1L
    private var readAheadChunks: Int = 1

    override fun contentLength(uri: String): Long {
        if (totalLength < 0L) {
            val first = delegate.openWithFirstChunk(uri, chunkSize)
            if (first != null) {
                totalLength = first.first
                putChunk(0L, first.second)
            } else {
                totalLength = delegate.contentLength(uri)
            }
        }
        return totalLength
    }

    override fun readRange(uri: String, startInclusive: Long, endInclusive: Long): ByteArray {
        val len = (endInclusive - startInclusive + 1L).toInt().coerceAtLeast(0)
        if (len == 0) return ByteArray(0)
        val total = contentLength(uri)
        val safeEnd = minOf(endInclusive, total - 1L)
        if (safeEnd < startInclusive) return ByteArray(0)
        val actualLen = (safeEnd - startInclusive + 1L).toInt()
        val out = ByteArray(actualLen)
        var written = 0
        val cs = chunkSize.toLong()
        val totalChunks = (total + cs - 1L) / cs
        while (written < actualLen) {
            val pos = startInclusive + written
            val chunkIdx = pos / cs
            val chunkOffset = (pos % cs).toInt()
            val cached = cache[chunkIdx]
            val chunk = if (cached != null) {
                if (chunkIdx != lastChunkIndex && chunkIdx != lastChunkIndex + 1L) {
                    readAheadChunks = 1
                }
                lastChunkIndex = chunkIdx
                cached
            } else {
                readAheadChunks = if (chunkIdx == lastChunkIndex + 1L) {
                    (readAheadChunks * 2).coerceAtMost(maxReadAheadChunks)
                } else {
                    1
                }
                val chunksToFetch = minOf(readAheadChunks.toLong(), totalChunks - chunkIdx).coerceAtLeast(1L)
                val fetchStart = chunkIdx * cs
                val fetchEnd = minOf(fetchStart + chunksToFetch * cs - 1L, total - 1L)
                val fetched = delegate.readRange(uri, fetchStart, fetchEnd)
                var sliceOff = 0
                for (i in 0 until chunksToFetch.toInt()) {
                    if (sliceOff >= fetched.size) break
                    val sliceEnd = minOf(sliceOff + chunkSize, fetched.size)
                    putChunk(chunkIdx + i, fetched.copyOfRange(sliceOff, sliceEnd))
                    sliceOff = sliceEnd
                }
                lastChunkIndex = chunkIdx
                cache[chunkIdx] ?: fetched
            }
            val toCopy = minOf(actualLen - written, chunk.size - chunkOffset)
            if (toCopy <= 0) break
            chunk.copyInto(out, written, chunkOffset, chunkOffset + toCopy)
            written += toCopy
        }
        return if (written == actualLen) out else out.copyOf(written)
    }

    private fun putChunk(index: Long, data: ByteArray) {
        if (cache.size >= cacheCapacity && !cache.containsKey(index)) {
            cache.keys.firstOrNull()?.let { cache.remove(it) }
        }
        cache[index] = data
    }
}
