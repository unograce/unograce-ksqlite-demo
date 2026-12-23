package com.unograce.ksqlite

import com.github.luben.zstd.Zstd
import com.github.luben.zstd.ZstdDictTrainer
import com.unograce.ksqlite.pageCodecs.DeflatePageCodec
import com.unograce.ksqlite.pageCodecs.LZ4PageCodec
import com.unograce.ksqlite.pageCodecs.XZPageCodec2
import com.unograce.ksqlite.pageCodecs.ZstdPageCodec2
import ksqlite.kapi.SQLite
import ksqlite.kapi.compress.CompressedPagePacker
import ksqlite.kapi.compress.CipherAlgorithm
import ksqlite.kapi.compress.CryptoRegistry
import ksqlite.kapi.compress.EncryptedContainerFormat
import ksqlite.kapi.compress.PageCodec
import ksqlite.types.SqliteOpenFlag
import java.io.File
import java.util.zip.Deflater

data class AssetDbEntry(
    val name: String,
    val assetFileName: String,
    val isSqlScript: Boolean
) {
    val isChinook: Boolean
        get() = name.equals("Chinook", ignoreCase = true)
}

object DbAssetScanner {

    fun discoverAssets(env: PlatformDbEnvironment): List<AssetDbEntry> {
        return env.listAssetNames()
            .mapNotNull { fileName ->
                when {
                    fileName.endsWith(".sql", ignoreCase = true) -> AssetDbEntry(
                        name = fileName.substringBeforeLast('.'),
                        assetFileName = fileName,
                        isSqlScript = true
                    )

                    fileName.endsWith(".db", ignoreCase = true) -> AssetDbEntry(
                        name = fileName.substringBeforeLast('.'),
                        assetFileName = fileName,
                        isSqlScript = false
                    )

                    else -> null
                }
            }
            .sortedWith(compareBy<AssetDbEntry> { !it.isChinook }.thenBy { it.name.lowercase() })
    }
}

object DbAssetPrepper {

    private const val INNER_PAGE_SIZE = 4096
    private const val OUTER_PAGE_SIZE = 16384
    private const val BASE_STAMP_SUFFIX = ".v3.ok"

    fun rootDir(env: PlatformDbEnvironment): File = File(env.baseDir, "prepped_dbs")

    fun baseDbFile(env: PlatformDbEnvironment, asset: AssetDbEntry): File =
        File(File(rootDir(env), "bases"), "${asset.name.lowercase()}.plain.db")

    fun preppedDbFile(env: PlatformDbEnvironment, selection: DbSelection): File =
        File(File(rootDir(env), "variants"), selection.assetFileName)

    fun ensurePrepped(
        env: PlatformDbEnvironment,
        asset: AssetDbEntry,
        selection: DbSelection,
        forceRebuild: Boolean = false,
        onProgress: (String) -> Unit = {}
    ): File = synchronized(EncryptedCompressedDbContainer.sqliteLock) {
        val baseFile = ensureBaseDb(env, asset, forceRebuild, onProgress)
        if (selection.prepMode == DbPrepMode.PLAIN ||
            (selection.prepMode == DbPrepMode.COMPRESSION_ONLY && selection.codec == DbCodecKind.DEFAULT)
        ) {
            return@synchronized baseFile
        }

        val outFile = preppedDbFile(env, selection)
        val stampFile = File(outFile.parentFile, "${outFile.name}$BASE_STAMP_SUFFIX")
        if (!forceRebuild && outFile.exists() && outFile.length() > 0L && stampFile.exists()) {
            return@synchronized outFile
        }

        outFile.parentFile?.mkdirs()
        if (outFile.exists()) outFile.delete()
        if (stampFile.exists()) stampFile.delete()

        when (selection.prepMode) {
            DbPrepMode.PLAIN -> return@synchronized baseFile

            DbPrepMode.COMPRESSION_ONLY,
            DbPrepMode.COMPRESSED_AND_ENCRYPTED -> {
                val codecKind = if (selection.codec == DbCodecKind.DEFAULT) DbCodecKind.ZSTD else selection.codec
                val useDict = selection.useDictionary && codecKind.supportsDictionary
                val encSuffix = if (selection.prepMode == DbPrepMode.COMPRESSED_AND_ENCRYPTED) {
                    " + ${selection.cipherAlgorithm.label}"
                } else {
                    ""
                }
                val dictSuffix = if (useDict) " + Dictionary" else ""
                onProgress("Packing ${asset.name} (${codecKind.label}$dictSuffix$encSuffix)...")
                packVariant(
                    baseFile = baseFile,
                    outFile = outFile,
                    codecKind = codecKind,
                    useDict = useDict,
                    cipherAlgorithm = if (selection.prepMode == DbPrepMode.COMPRESSED_AND_ENCRYPTED) selection.cipherAlgorithm else null,
                    includeTrackMeta = asset.isChinook
                )
            }
        }

        stampFile.writeText("ok")
        return@synchronized outFile
    }

    private fun ensureBaseDb(
        env: PlatformDbEnvironment,
        asset: AssetDbEntry,
        forceRebuild: Boolean,
        onProgress: (String) -> Unit
    ): File {
        val baseFile = baseDbFile(env, asset)
        val stampFile = File(baseFile.parentFile, "${baseFile.name}$BASE_STAMP_SUFFIX")
        if (!forceRebuild && baseFile.exists() && baseFile.length() > 0L && stampFile.exists()) {
            return baseFile
        }

        baseFile.parentFile?.mkdirs()
        if (baseFile.exists()) baseFile.delete()
        if (stampFile.exists()) stampFile.delete()

        if (asset.isSqlScript) {
            onProgress("Building ${asset.name} from ${asset.assetFileName}...")
            val rawSql = env.readAssetText(asset.assetFileName)
            val normalizedSql = rawSql
                .replace("NUMERIC(10,2)", "REAL")
                .replace("DATETIME", "TEXT")
            val statements = splitSqlStatements(normalizedSql)

            val sqlite = SQLite.initialize()
            try {
                sqlite.open(
                    fileName = baseFile.absolutePath,
                    flags = SqliteOpenFlag.READWRITE or SqliteOpenFlag.CREATE
                ).use { db ->
                    db.execute("PRAGMA page_size = $INNER_PAGE_SIZE;")
                    db.execute("PRAGMA journal_mode = DELETE;")
                    db.execute("BEGIN IMMEDIATE;")
                    for (sql in statements) {
                        db.execute(sql)
                    }
                    db.execute("COMMIT;")
                    db.execute("VACUUM;")
                }
            } finally {
                sqlite.close()
            }
        } else {
            onProgress("Extracting ${asset.assetFileName}...")
            env.copyAssetToFile(asset.assetFileName, baseFile)
        }

        stampFile.writeText("ok")
        return baseFile
    }

    private fun packVariant(
        baseFile: File,
        outFile: File,
        codecKind: DbCodecKind,
        useDict: Boolean,
        cipherAlgorithm: CipherAlgorithm?,
        includeTrackMeta: Boolean
    ) {
        val sourceBytes = baseFile.readBytes()
        val codec: PageCodec = when (codecKind) {
            DbCodecKind.DEFLATE -> DeflatePageCodec(level = Deflater.BEST_COMPRESSION)
            DbCodecKind.LZ4 -> LZ4PageCodec(highCompression = true)
            DbCodecKind.XZ -> XZPageCodec2(preset = 1, maxDictSize = INNER_PAGE_SIZE)
            DbCodecKind.ZSTD -> ZstdPageCodec2(level = Zstd.maxCompressionLevel().coerceAtMost(19))
            DbCodecKind.DEFAULT -> error("DEFAULT does not use a PageCodec")
        }

        val dictionary: ByteArray? = if (!useDict) {
            null
        } else when (codecKind) {
            DbCodecKind.ZSTD -> trainZstdDictionary(sourceBytes, INNER_PAGE_SIZE, dictCapacity = 32 * 1024)
            DbCodecKind.DEFLATE, DbCodecKind.XZ -> samplePrefixDictionary(sourceBytes, INNER_PAGE_SIZE, dictCapacity = 32 * 1024)
            DbCodecKind.LZ4, DbCodecKind.DEFAULT -> null
        }

        val sparseTrackPages = if (includeTrackMeta) inspectTrackPages(baseFile, sourceBytes) else emptyList()
        val tempPlain = File(outFile.parentFile, "${outFile.name}.plain.tmp")
        if (tempPlain.exists()) tempPlain.delete()

        val sqlite = SQLite.initialize()
        try {
            sqlite.open(
                fileName = tempPlain.absolutePath,
                flags = SqliteOpenFlag.READWRITE or SqliteOpenFlag.CREATE
            ).use { plainOuter ->
                plainOuter.execute("PRAGMA page_size = $OUTER_PAGE_SIZE;")
                CompressedPagePacker.pack(
                    sourceBytes = sourceBytes,
                    outerDb = plainOuter,
                    pageSize = INNER_PAGE_SIZE,
                    codec = codec,
                    dictionary = dictionary,
                    dictId = 1L
                )
                plainOuter.execute("VACUUM;")
            }

            if (sparseTrackPages.isNotEmpty()) {
                val plainOuterBytes = tempPlain.readBytes()
                val pagesRoot = sqlite.open(
                    fileName = tempPlain.absolutePath,
                    flags = SqliteOpenFlag.READONLY
                ).use { plainOuter ->
                    plainOuter.prepare("SELECT rootpage FROM sqlite_master WHERE type = 'table' AND name = 'pages';").use { stmt ->
                        checkNotNull(stmt.step()).getLong(0).toInt()
                    }
                }
                val pageLocations = ChinookBTreeInspector.inspectPagesTableLocations(plainOuterBytes, pagesRoot)

                sqlite.open(
                    fileName = tempPlain.absolutePath,
                    flags = SqliteOpenFlag.READWRITE
                ).use { plainOuter ->
                    plainOuter.execute("BEGIN IMMEDIATE;")
                    plainOuter.execute(
                        """
                        CREATE TABLE meta_Track (
                            first_track_id INTEGER PRIMARY KEY,
                            inner_page_no INTEGER NOT NULL,
                            outer_offset INTEGER NOT NULL,
                            outer_length INTEGER NOT NULL
                        ) WITHOUT ROWID;
                        """.trimIndent()
                    )
                    plainOuter.prepare(
                        "INSERT INTO meta_Track (first_track_id, inner_page_no, outer_offset, outer_length) VALUES (?, ?, ?, ?);"
                    ).use { stmt ->
                        for (entry in sparseTrackPages) {
                            val loc = pageLocations[entry.innerPageNo.toLong()] ?: continue
                            stmt.parameters.bindLong(1, entry.rowId)
                            stmt.parameters.bindLong(2, entry.innerPageNo.toLong())
                            stmt.parameters.bindLong(3, loc.outerOffset)
                            stmt.parameters.bindLong(4, loc.outerLength)
                            stmt.step()
                            stmt.reset()
                        }
                    }
                    plainOuter.execute("COMMIT;")
                }
            }

            tempPlain.copyTo(outFile, overwrite = true)
        } finally {
            tempPlain.delete()
            if (codec is AutoCloseable) codec.close()
            sqlite.close()
        }

        if (cipherAlgorithm != null) {
            encryptContainerFile(outFile, cipherAlgorithm)
        }
    }

    private fun encryptContainerFile(outFile: File, algorithm: CipherAlgorithm) {
        val cipher = CryptoRegistry.createCipher(algorithm, EncryptedCompressedDbContainer.ENCRYPTION_KEY)
        val plainBytes = outFile.readBytes()
        val encryptedBytes = EncryptedContainerFormat.encryptBytes(
            plain = plainBytes,
            cipher = cipher,
            plainBlockSize = OUTER_PAGE_SIZE
        )
        outFile.writeBytes(encryptedBytes)
    }

    private fun inspectTrackPages(defaultDb: File, sourceBytes: ByteArray): List<ChinookBTreeInspector.RowPageEntry> {
        val sqlite = SQLite.initialize()
        try {
            val rootPage = sqlite.open(
                fileName = defaultDb.absolutePath,
                flags = SqliteOpenFlag.READONLY
            ).use { db ->
                db.prepare("SELECT rootpage FROM sqlite_master WHERE type = 'table' AND name = 'Track';").use { stmt ->
                    stmt.step()?.getLong(0)?.toInt()
                }
            }
            val entries = if (rootPage != null) {
                ChinookBTreeInspector.inspectTableRowPages(sourceBytes, rootPage)
            } else {
                emptyList()
            }
            return entries
                .groupBy { it.innerPageNo }
                .values
                .map { group -> group.minBy { it.rowId } }
                .sortedBy { it.rowId }
        } finally {
            sqlite.close()
        }
    }

    private fun trainZstdDictionary(sourceBytes: ByteArray, pageSize: Int, dictCapacity: Int): ByteArray? {
        val totalPages = (sourceBytes.size + pageSize - 1) / pageSize
        if (totalPages < 8) return null
        val trainer = ZstdDictTrainer(sourceBytes.size, dictCapacity)
        for (i in 0 until totalPages) {
            val start = i * pageSize
            val end = minOf(start + pageSize, sourceBytes.size)
            trainer.addSample(sourceBytes.copyOfRange(start, end))
        }
        return runCatching { trainer.trainSamples() }.getOrNull()?.takeIf { it.isNotEmpty() }
    }

    private fun samplePrefixDictionary(sourceBytes: ByteArray, pageSize: Int, dictCapacity: Int): ByteArray? {
        if (sourceBytes.isEmpty()) return null
        val out = java.io.ByteArrayOutputStream(dictCapacity)
        val totalPages = (sourceBytes.size + pageSize - 1) / pageSize
        val step = maxOf(1, totalPages / 16)
        var page = 0
        while (page < totalPages && out.size() < dictCapacity) {
            val start = page * pageSize
            val end = minOf(start + pageSize, sourceBytes.size)
            val remaining = dictCapacity - out.size()
            out.write(sourceBytes, start, minOf(end - start, remaining))
            page += step
        }
        return out.toByteArray().takeIf { it.isNotEmpty() }
    }

    private fun splitSqlStatements(sql: String): List<String> {
        val statements = ArrayList<String>()
        val current = StringBuilder()
        var inSingleQuote = false
        var inLineComment = false
        var i = 0
        while (i < sql.length) {
            val c = sql[i]
            val next = if (i + 1 < sql.length) sql[i + 1] else '\u0000'
            if (inLineComment) {
                if (c == '\n') inLineComment = false
                i++
                continue
            }
            if (!inSingleQuote && c == '-' && next == '-') {
                inLineComment = true
                i += 2
                continue
            }
            if (c == '\'') {
                current.append(c)
                if (inSingleQuote && next == '\'') {
                    current.append(next)
                    i += 2
                    continue
                }
                inSingleQuote = !inSingleQuote
                i++
                continue
            }
            if (!inSingleQuote && c == ';') {
                val stmt = current.toString().trim()
                if (stmt.isNotEmpty()) statements.add("$stmt;")
                current.setLength(0)
                i++
                continue
            }
            current.append(c)
            i++
        }
        val tail = current.toString().trim()
        if (tail.isNotEmpty()) statements.add("$tail;")
        return statements
    }
}
