package com.unograce.ksqlite.benchmark

import com.unograce.ksqlite.LocalRangeHttpServer
import com.unograce.ksqlite.NetworkThrottleProfile
import com.unograce.ksqlite.OkRemoteRangeClient
import com.unograce.ksqlite.SparseMirrorRemoteRangeClient
import com.unograce.ksqlite.pageCodecs.BrotliPageCodec
import com.unograce.ksqlite.pageCodecs.DeflatePageCodec
import com.unograce.ksqlite.pageCodecs.LZ4PageCodec
import com.unograce.ksqlite.pageCodecs.XZPageCodec
import com.unograce.ksqlite.pageCodecs.ZstdPageCodec
import ksqlite.kapi.SQLite
import ksqlite.kapi.compress.CompressedPageVfs
import ksqlite.kapi.compress.PageCodec
import ksqlite.kapi.connection.DatabaseConnection
import ksqlite.kapi.net.RemoteRangeVfs
import ksqlite.types.SqliteOpenFlag
import ksqlite.types.cipher.SqliteMcCodecType
import ksqlite.types.cipher.SqliteMcConfigParamPrefix
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

private val ENCRYPTION_KEY = "ksqlite-spine-demo-key-2026".encodeToByteArray()

private data class DbSpec(
    val name: String,
    val fileName: String,
    val codecKind: String
)

private class CountingCodec(private val delegate: PageCodec) : PageCodec {
    val decompressCalls = AtomicInteger(0)
    override fun compress(input: ByteArray, dictionary: ByteArray?): ByteArray =
        delegate.compress(input, dictionary)
    override fun decompress(input: ByteArray, dictionary: ByteArray?): ByteArray {
        decompressCalls.incrementAndGet()
        return delegate.decompress(input, dictionary)
    }
}

private data class BenchResult(
    val elapsedMs: Long,
    val decompressCount: Int,
    val httpRanges: Int,
    val bytesDownloaded: Long
)

fun main(args: Array<String>) {
    val dbDir = File("databases").takeIf { it.isDirectory }
        ?: File("../databases").takeIf { it.isDirectory }
        ?: error("Could not locate databases directory from ${File(".").absolutePath}")

    val specs = listOf(
        DbSpec("Default", "spine_default.db", "default"),
        DbSpec("Brotli", "spine_brotli.db", "brotli"),
        DbSpec("Brotli+Dict", "spine_brotli_dic.db", "brotli"),
        DbSpec("Deflate", "spine_deflate.db", "deflate"),
        DbSpec("Deflate+Dict", "spine_deflate_dic.db", "deflate"),
        DbSpec("LZ4", "spine_lz4.db", "lz4"),
        DbSpec("LZ4+Dict", "spine_lz4_dic.db", "lz4"),
        DbSpec("XZ", "spine_xz.db", "xz"),
        DbSpec("XZ+Dict", "spine_xz_dic.db", "xz"),
        DbSpec("Zstd", "spine_zstd.db", "zstd"),
        DbSpec("Zstd+Dict", "spine_zstd_dic.db", "zstd")
    ).filter { File(dbDir, it.fileName).exists() }

    val defaultSize = File(dbDir, "spine_default.db").length()

    println("=== 1. Local Mode Benchmark (All DBs) ===")
    println("| Database | Size (KB) | Saved | Stats (ms) | Decompressions | Tokens 60 (ms) | Tokens 1000 (ms) |")
    println("|---|---:|---:|---:|---:|---:|---:|")
    for (spec in specs) {
        val file = File(dbDir, spec.fileName)
        val sizeKb = file.length() / 1024.0
        val savedPct = 100.0 * (defaultSize - file.length()) / defaultSize
        val stats = runLocal(file, spec.codecKind) { db -> queryStats(db) }
        val t60 = runLocal(file, spec.codecKind) { db -> queryTokens(db, 60) }
        val t1000 = runLocal(file, spec.codecKind) { db -> queryTokens(db, 1000) }
        println(
            "| ${spec.name} | ${"%.1f".format(sizeKb)} | ${"%.1f".format(savedPct)}% | " +
                "${stats.elapsedMs} | ${stats.decompressCount} | ${t60.elapsedMs} | ${t1000.elapsedMs} |"
        )
    }

    println()
    println("=== 2. Remote Mode Sweep (No Throttle: Chunk Size x MaxReadAhead) ===")
    println("| Database | Chunk | ReadAhead | Query | Time (ms) | HTTP Ranges | Downloaded (KB) | Decompressions |")
    println("|---|---:|---:|---|---:|---:|---:|---:|")
    val remoteSpecs = specs.filter { it.codecKind in setOf("default", "zstd", "xz") && !it.name.endsWith("Zstd") && !it.name.endsWith("XZ") }
    for (spec in remoteSpecs) {
        val file = File(dbDir, spec.fileName)
        for (chunkKb in listOf(16, 64, 256)) {
            for (readAhead in listOf(1, 8)) {
                val rStats = runRemote(file, spec.codecKind, chunkKb * 1024, readAhead, NetworkThrottleProfile.NONE) { queryStats(it) }
                val r60 = runRemote(file, spec.codecKind, chunkKb * 1024, readAhead, NetworkThrottleProfile.NONE) { queryTokens(it, 60) }
                val r1000 = runRemote(file, spec.codecKind, chunkKb * 1024, readAhead, NetworkThrottleProfile.NONE) { queryTokens(it, 1000) }
                println("| ${spec.name} | ${chunkKb}KB | $readAhead | Stats | ${rStats.elapsedMs} | ${rStats.httpRanges} | ${rStats.bytesDownloaded / 1024} | ${rStats.decompressCount} |")
                println("| ${spec.name} | ${chunkKb}KB | $readAhead | Tokens60 | ${r60.elapsedMs} | ${r60.httpRanges} | ${r60.bytesDownloaded / 1024} | ${r60.decompressCount} |")
                println("| ${spec.name} | ${chunkKb}KB | $readAhead | Tokens1000 | ${r1000.elapsedMs} | ${r1000.httpRanges} | ${r1000.bytesDownloaded / 1024} | ${r1000.decompressCount} |")
            }
        }
    }

    println()
    println("=== 3. Throttled Remote (64KB chunk, ReadAhead=1 vs 8, Tokens60 vs Tokens1000) ===")
    println("| Database | Throttle | ReadAhead | Query | Time (ms) | HTTP Ranges | Downloaded (KB) |")
    println("|---|---|---:|---|---:|---:|---:|")
    for (spec in remoteSpecs) {
        val file = File(dbDir, spec.fileName)
        for (profile in listOf(NetworkThrottleProfile.WIFI_FAST, NetworkThrottleProfile.THREE_G)) {
            for (readAhead in listOf(1, 8)) {
                val r60 = runRemote(file, spec.codecKind, 64 * 1024, readAhead, profile) { queryTokens(it, 60) }
                val r1000 = runRemote(file, spec.codecKind, 64 * 1024, readAhead, profile) { queryTokens(it, 1000) }
                println("| ${spec.name} | ${profile.label} | $readAhead | Tokens60 | ${r60.elapsedMs} | ${r60.httpRanges} | ${r60.bytesDownloaded / 1024} |")
                println("| ${spec.name} | ${profile.label} | $readAhead | Tokens1000 | ${r1000.elapsedMs} | ${r1000.httpRanges} | ${r1000.bytesDownloaded / 1024} |")
            }
        }
    }

    println()
    println("=== 4. Sparse-File Progressive Mirroring (Zstd+Dict, 64KB chunk, 3G 400Kbps) ===")
    val zstdDictFile = File(dbDir, "spine_zstd_dic.db")
    if (zstdDictFile.exists()) {
        val mirrorDir = File("build/tmp/sparse_mirror_bench").apply { deleteRecursively(); mkdirs() }
        val r1 = runRemoteMirrored(zstdDictFile, "zstd", mirrorDir, 64 * 1024, 8, NetworkThrottleProfile.THREE_G) { queryTokens(it, 60) }
        val r2 = runRemoteMirrored(zstdDictFile, "zstd", mirrorDir, 64 * 1024, 8, NetworkThrottleProfile.THREE_G) { queryTokens(it, 60) }
        val r3 = runRemoteMirrored(zstdDictFile, "zstd", mirrorDir, 64 * 1024, 8, NetworkThrottleProfile.THREE_G) { queryStats(it) }
        val r4 = runRemoteMirrored(zstdDictFile, "zstd", mirrorDir, 64 * 1024, 8, NetworkThrottleProfile.THREE_G) { queryStats(it) }
        println("| Step | Time (ms) | HTTP Ranges | Downloaded (KB) | Disk Hits | Mirrored |")
        println("|---|---:|---:|---:|---:|---|")
        listOf("1. Cold Tokens60" to r1, "2. Warm Tokens60" to r2, "3. Cold Stats (complete mirror)" to r3, "4. Warm Stats (100% local)" to r4)
            .forEach { (label, res) ->
                println("| $label | ${res.first.elapsedMs} | ${res.first.httpRanges} | ${res.first.bytesDownloaded / 1024} | ${res.second.first} | ${res.second.second} |")
            }
        mirrorDir.deleteRecursively()
    }
}

private fun createCodec(kind: String): PageCodec = when (kind) {
    "brotli" -> BrotliPageCodec(quality = 6)
    "deflate" -> DeflatePageCodec()
    "lz4" -> LZ4PageCodec(highCompression = true)
    "xz" -> XZPageCodec()
    "zstd" -> ZstdPageCodec()
    else -> error("No codec for $kind")
}

private fun runLocal(
    file: File,
    codecKind: String,
    block: (DatabaseConnection) -> Unit
): BenchResult {
    val startMs = System.currentTimeMillis()
    val sqlite = SQLite.initialize()
    try {
        if (codecKind == "default") {
            sqlite.open(file.absolutePath, SqliteOpenFlag.READONLY).use(block)
            return BenchResult(System.currentTimeMillis() - startMs, 0, 0, 0L)
        }
        val raw = createCodec(codecKind)
        val codec = CountingCodec(raw)
        try {
            val baseVfs = requireNotNull(sqlite.virtualFileSystems.default)
            val cipherVfs = sqlite.ciphers.virtualFileSystems.create(baseVfs, makeDefault = false)
            val vfs = CompressedPageVfs(
                name = "bench_local_vfs",
                codec = codec,
                cacheCapacity = 32,
                ownsOuterConnection = true,
                outerOpener = { path ->
                    sqlite.open(requireNotNull(path), SqliteOpenFlag.READONLY, cipherVfs.zName).also { outer ->
                        outer.cipherConfig.setCipher(SqliteMcCodecType.CHACHA20, SqliteMcConfigParamPrefix.None)
                        outer.setKey(ENCRYPTION_KEY)
                    }
                }
            )
            sqlite.virtualFileSystems.register(vfs, makeDefault = false)
            try {
                sqlite.open(file.absolutePath, SqliteOpenFlag.READONLY, "bench_local_vfs").use(block)
            } finally {
                sqlite.virtualFileSystems.unregister(vfs)
                vfs.close()
                cipherVfs.close()
            }
            return BenchResult(System.currentTimeMillis() - startMs, codec.decompressCalls.get(), 0, 0L)
        } finally {
            if (raw is AutoCloseable) raw.close()
        }
    } finally {
        sqlite.close()
    }
}

private fun runRemote(
    file: File,
    codecKind: String,
    chunkSize: Int,
    maxReadAheadChunks: Int,
    throttle: NetworkThrottleProfile,
    block: (DatabaseConnection) -> Unit
): BenchResult {
    val startMs = System.currentTimeMillis()
    LocalRangeHttpServer(file, throttle.latencyMs, throttle.bytesPerSecond).use { server ->
        val client = OkRemoteRangeClient()
        val sqlite = SQLite.initialize()
        try {
            val httpsVfs = RemoteRangeVfs(
                name = "bench_https_vfs",
                client = client,
                chunkSize = chunkSize,
                cacheCapacity = 128,
                maxReadAheadChunks = maxReadAheadChunks
            )
            sqlite.virtualFileSystems.register(httpsVfs, makeDefault = false)
            try {
                if (codecKind == "default") {
                    sqlite.open(server.url, SqliteOpenFlag.READONLY, "bench_https_vfs").use(block)
                    return BenchResult(
                        System.currentTimeMillis() - startMs,
                        0,
                        server.rangeRequestCount.get(),
                        server.bytesServed.get()
                    )
                }
                val raw = createCodec(codecKind)
                val codec = CountingCodec(raw)
                try {
                    val baseVfs = requireNotNull(sqlite.virtualFileSystems.find("bench_https_vfs"))
                    val cipherVfs = sqlite.ciphers.virtualFileSystems.create(baseVfs, makeDefault = false)
                    val vfs = CompressedPageVfs(
                        name = "bench_remote_vfs",
                        codec = codec,
                        cacheCapacity = 32,
                        ownsOuterConnection = true,
                        outerOpener = { uri ->
                            sqlite.open(requireNotNull(uri), SqliteOpenFlag.READONLY, cipherVfs.zName).also { outer ->
                                outer.cipherConfig.setCipher(SqliteMcCodecType.CHACHA20, SqliteMcConfigParamPrefix.None)
                                outer.setKey(ENCRYPTION_KEY)
                            }
                        }
                    )
                    sqlite.virtualFileSystems.register(vfs, makeDefault = false)
                    try {
                        sqlite.open(server.url, SqliteOpenFlag.READONLY, "bench_remote_vfs").use(block)
                    } finally {
                        sqlite.virtualFileSystems.unregister(vfs)
                        vfs.close()
                        cipherVfs.close()
                    }
                    return BenchResult(
                        System.currentTimeMillis() - startMs,
                        codec.decompressCalls.get(),
                        server.rangeRequestCount.get(),
                        server.bytesServed.get()
                    )
                } finally {
                    if (raw is AutoCloseable) raw.close()
                }
            } finally {
                sqlite.virtualFileSystems.unregister(httpsVfs)
                httpsVfs.close()
            }
        } finally {
            sqlite.close()
        }
    }
}

private fun runRemoteMirrored(
    file: File,
    codecKind: String,
    cacheDir: File,
    chunkSize: Int,
    maxReadAheadChunks: Int,
    throttle: NetworkThrottleProfile,
    block: (DatabaseConnection) -> Unit
): Pair<BenchResult, Pair<Int, String>> {
    val startMs = System.currentTimeMillis()
    LocalRangeHttpServer(file, throttle.latencyMs, throttle.bytesPerSecond).use { server ->
        val okClient = OkRemoteRangeClient()
        val uriKey = "mirror:${file.name}"
        val mappedMirror = SparseMirrorRemoteRangeClient(
            delegate = object : ksqlite.kapi.net.RemoteRangeClient {
                override fun contentLength(uri: String) = okClient.contentLength(server.url)
                override fun readRange(uri: String, startInclusive: Long, endInclusive: Long) =
                    okClient.readRange(server.url, startInclusive, endInclusive)
                override fun openWithFirstChunk(uri: String, firstChunkSize: Int) =
                    okClient.openWithFirstChunk(server.url, firstChunkSize)
            },
            cacheDir = cacheDir,
            enabled = true
        )
        val sqlite = SQLite.initialize()
        try {
            val httpsVfs = RemoteRangeVfs(
                name = "bench_mirror_vfs",
                client = mappedMirror,
                chunkSize = chunkSize,
                cacheCapacity = 128,
                maxReadAheadChunks = maxReadAheadChunks
            )
            sqlite.virtualFileSystems.register(httpsVfs, makeDefault = false)
            try {
                val raw = createCodec(codecKind)
                val codec = CountingCodec(raw)
                try {
                    val baseVfs = requireNotNull(sqlite.virtualFileSystems.find("bench_mirror_vfs"))
                    val cipherVfs = sqlite.ciphers.virtualFileSystems.create(baseVfs, makeDefault = false)
                    val vfs = CompressedPageVfs(
                        name = "bench_mirror_comp_vfs",
                        codec = codec,
                        cacheCapacity = 32,
                        ownsOuterConnection = true,
                        outerOpener = { uri ->
                            sqlite.open(requireNotNull(uri), SqliteOpenFlag.READONLY, cipherVfs.zName).also { outer ->
                                outer.cipherConfig.setCipher(SqliteMcCodecType.CHACHA20, SqliteMcConfigParamPrefix.None)
                                outer.setKey(ENCRYPTION_KEY)
                            }
                        }
                    )
                    sqlite.virtualFileSystems.register(vfs, makeDefault = false)
                    try {
                        sqlite.open(uriKey, SqliteOpenFlag.READONLY, "bench_mirror_comp_vfs").use(block)
                    } finally {
                        sqlite.virtualFileSystems.unregister(vfs)
                        vfs.close()
                        cipherVfs.close()
                    }
                    val prog = mappedMirror.mirrorProgress(uriKey)
                    val progStr = if (prog != null && prog.second > 0) {
                        "${prog.first / 1024}/${prog.second / 1024} KB (${100 * prog.first / prog.second}%)"
                    } else "0%"
                    return BenchResult(
                        System.currentTimeMillis() - startMs,
                        codec.decompressCalls.get(),
                        server.rangeRequestCount.get(),
                        server.bytesServed.get()
                    ) to (mappedMirror.diskCacheHits to progStr)
                } finally {
                    if (raw is AutoCloseable) raw.close()
                }
            } finally {
                sqlite.virtualFileSystems.unregister(httpsVfs)
                httpsVfs.close()
            }
        } finally {
            sqlite.close()
            mappedMirror.close()
        }
    }
}

private fun queryStats(db: DatabaseConnection) {
    db.prepare("SELECT COUNT(*) FROM books").use { it.step() }
    db.prepare("SELECT COUNT(*) FROM spine_nodes").use { it.step() }
    db.prepare("SELECT COALESCE(SUM(token_count), 0) FROM spine_nodes").use { it.step() }
}

private fun queryTokens(db: DatabaseConnection, limit: Int) {
    db.prepare(
        """
        SELECT b.code, n.node_id, n.tokens
        FROM spine_nodes n
        JOIN books b ON b.id = n.book_id
        ORDER BY n.book_id ASC, n.node_id ASC
        LIMIT $limit OFFSET 0
        """.trimIndent()
    ).use { stmt ->
        while (true) {
            val row = stmt.step() ?: break
            row.getString(0)
            row.getString(1)
            row.getByteArray(2)
        }
    }
}
