package com.unograce.ksqlite

import android.content.Context
import com.github.luben.zstd.Zstd
import com.github.luben.zstd.ZstdDictTrainer
import com.unograce.ksqlite.pageCodecs.DeflatePageCodec
import com.unograce.ksqlite.pageCodecs.LZ4PageCodec
import com.unograce.ksqlite.pageCodecs.XZPageCodec2
import com.unograce.ksqlite.pageCodecs.ZstdPageCodec2
import ksqlite.kapi.SQLite
import ksqlite.kapi.compress.CompressedPagePacker
import ksqlite.kapi.compress.PageCodec
import ksqlite.types.SqliteOpenFlag
import ksqlite.types.cipher.SqliteMcCodecType
import ksqlite.types.cipher.SqliteMcConfigParamPrefix
import java.io.File
import java.util.zip.Deflater

/**
 * Bootstraps `chinook_default.db` from `assets/Chinook_Sqlite.sql` on first launch and
 * packs all Android-supported compressed+encrypted DBs (`deflate`, `lz4`, `xz`, `zstd`,
 * with and without dictionary + sparse `meta_Track` index).
 */
object ChinookBootstrapper {

    private const val BOOTSTRAP_STAMP = "chinook_bootstrap_v2.ok"
    private const val INNER_PAGE_SIZE = 4096
    private const val OUTER_PAGE_SIZE = 16384

    fun dbDir(context: Context): File = File(context.filesDir, "chinook_dbs")

    fun dbFile(context: Context, fileName: String): File = File(dbDir(context), fileName)

    fun isBootstrapped(context: Context): Boolean {
        val dir = dbDir(context)
        if (!File(dir, BOOTSTRAP_STAMP).exists()) return false
        return allExpectedFiles().all { File(dir, it).let { f -> f.exists() && f.length() > 0L } }
    }

    fun allExpectedFiles(): List<String> = buildList {
        add("chinook_default.db")
        for (codec in DbCodecKind.entries) {
            if (codec == DbCodecKind.DEFAULT) continue
            add("chinook_${codec.id}.db")
            if (codec.supportsDictionary) {
                add("chinook_${codec.id}_dic.db")
            }
        }
    }

    fun ensureBootstrapped(
        context: Context,
        forceRebuild: Boolean = false,
        onProgress: (String) -> Unit = {}
    ) {
        if (!forceRebuild && isBootstrapped(context)) return

        val dir = dbDir(context).apply {
            if (forceRebuild) deleteRecursively()
            mkdirs()
        }

        val defaultDb = File(dir, "chinook_default.db")
        onProgress("Creating chinook_default.db from Chinook_Sqlite.sql...")
        buildPlainChinookDb(context, defaultDb)

        val sourceBytes = defaultDb.readBytes()
        val trackPageEntries = inspectTrackPages(defaultDb, sourceBytes)
        val sparseTrackPages = trackPageEntries
            .groupBy { it.innerPageNo }
            .values
            .map { entries -> entries.minBy { it.rowId } }
            .sortedBy { it.rowId }

        val codecs = DbCodecKind.entries.filter { it != DbCodecKind.DEFAULT }
        for (codecKind in codecs) {
            onProgress("Packing ${codecKind.label}...")
            packVariant(
                sourceBytes = sourceBytes,
                sparseTrackPages = sparseTrackPages,
                outFile = File(dir, "chinook_${codecKind.id}.db"),
                codecKind = codecKind,
                useDict = false
            )
            if (codecKind.supportsDictionary) {
                onProgress("Packing ${codecKind.label} + Dictionary...")
                packVariant(
                    sourceBytes = sourceBytes,
                    sparseTrackPages = sparseTrackPages,
                    outFile = File(dir, "chinook_${codecKind.id}_dic.db"),
                    codecKind = codecKind,
                    useDict = true
                )
            }
        }

        File(dir, BOOTSTRAP_STAMP).writeText("ok")
    }

    private fun buildPlainChinookDb(context: Context, outFile: File) {
        if (outFile.exists()) outFile.delete()
        val rawSql = context.assets.open("Chinook_Sqlite.sql").bufferedReader().use { it.readText() }
        // Align SQLite declared types with Room affinity expectations (REAL / TEXT)
        val normalizedSql = rawSql
            .replace("NUMERIC(10,2)", "REAL")
            .replace("DATETIME", "TEXT")
        val statements = splitSqlStatements(normalizedSql)

        val sqlite = SQLite.initialize()
        try {
            sqlite.open(
                fileName = outFile.absolutePath,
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
            return if (rootPage != null) {
                ChinookBTreeInspector.inspectTableRowPages(sourceBytes, rootPage)
            } else {
                emptyList()
            }
        } finally {
            sqlite.close()
        }
    }

    private fun packVariant(
        sourceBytes: ByteArray,
        sparseTrackPages: List<ChinookBTreeInspector.RowPageEntry>,
        outFile: File,
        codecKind: DbCodecKind,
        useDict: Boolean
    ) {
        if (outFile.exists()) outFile.delete()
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

            if (sparseTrackPages.isNotEmpty()) {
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
            val baseVfs = requireNotNull(sqlite.virtualFileSystems.default) {
                "Default SQLite VFS is not available"
            }
            val cipherVfs = sqlite.ciphers.virtualFileSystems.create(baseVfs, makeDefault = false)
            try {
                sqlite.open(
                    fileName = outFile.absolutePath,
                    flags = SqliteOpenFlag.READWRITE,
                    vfs = cipherVfs.zName
                ).use { outerDb ->
                    outerDb.cipherConfig.setCipher(
                        SqliteMcCodecType.CHACHA20,
                        SqliteMcConfigParamPrefix.None
                    )
                    outerDb.execute("PRAGMA rekey = '${EncryptedCompressedDbContainer.KEY_TEXT}';")
                }
            } finally {
                cipherVfs.close()
            }
        } finally {
            tempPlain.delete()
            if (codec is AutoCloseable) codec.close()
            sqlite.close()
        }
    }

    private fun trainZstdDictionary(sourceBytes: ByteArray, pageSize: Int, dictCapacity: Int): ByteArray {
        val totalPages = (sourceBytes.size + pageSize - 1) / pageSize
        val samplePages = sampleIndices(totalPages, maxSamples = 200)
        val totalBytes = samplePages.sumOf { idx ->
            minOf(pageSize, sourceBytes.size - idx * pageSize)
        }
        val trainer = ZstdDictTrainer(totalBytes, dictCapacity)
        for (idx in samplePages) {
            val start = idx * pageSize
            val end = minOf(start + pageSize, sourceBytes.size)
            trainer.addSample(sourceBytes.copyOfRange(start, end))
        }
        return trainer.trainSamples()
    }

    private fun samplePrefixDictionary(sourceBytes: ByteArray, pageSize: Int, dictCapacity: Int): ByteArray {
        val totalPages = (sourceBytes.size + pageSize - 1) / pageSize
        val sliceSize = 1024
        val maxSlices = dictCapacity / sliceSize
        val indices = sampleIndices(totalPages, maxSamples = maxSlices, startPage = if (totalPages > 1) 1 else 0)
        val out = ByteArray(dictCapacity)
        var pos = 0
        for (idx in indices) {
            if (pos >= dictCapacity) break
            val pageStart = idx * pageSize
            val avail = minOf(sliceSize, sourceBytes.size - pageStart, dictCapacity - pos)
            if (avail > 0) {
                sourceBytes.copyInto(out, destinationOffset = pos, startIndex = pageStart, endIndex = pageStart + avail)
                pos += avail
            }
        }
        return if (pos == out.size) out else out.copyOf(pos)
    }

    private fun sampleIndices(totalPages: Int, maxSamples: Int, startPage: Int = 0): List<Int> {
        val available = (totalPages - startPage).coerceAtLeast(0)
        if (available == 0) return emptyList()
        if (available <= maxSamples) return (startPage until totalPages).toList()
        val step = available.toDouble() / maxSamples
        return (0 until maxSamples).map { i ->
            (startPage + (i * step).toInt()).coerceAtMost(totalPages - 1)
        }
    }

    private fun splitSqlStatements(sql: String): List<String> {
        val out = ArrayList<String>()
        val sb = StringBuilder()
        var i = 0
        var inSingleQuote = false
        while (i < sql.length) {
            val c = sql[i]
            if (!inSingleQuote && c == '/' && i + 1 < sql.length && sql[i + 1] == '*') {
                val endComment = sql.indexOf("*/", i + 2)
                i = if (endComment == -1) sql.length else endComment + 2
                continue
            }
            if (!inSingleQuote && c == '-' && i + 1 < sql.length && sql[i + 1] == '-') {
                val endLine = sql.indexOf('\n', i + 2)
                i = if (endLine == -1) sql.length else endLine + 1
                continue
            }
            if (c == '\'') {
                sb.append(c)
                if (inSingleQuote && i + 1 < sql.length && sql[i + 1] == '\'') {
                    sb.append('\'')
                    i += 2
                    continue
                }
                inSingleQuote = !inSingleQuote
                i++
                continue
            }
            if (!inSingleQuote && c == ';') {
                val stmt = sb.toString().trim()
                if (stmt.isNotEmpty()) out.add(stmt)
                sb.setLength(0)
                i++
                continue
            }
            sb.append(c)
            i++
        }
        val tail = sb.toString().trim()
        if (tail.isNotEmpty()) out.add(tail)
        return out
    }
}
