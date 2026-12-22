package com.unograce.ksqlite.packer

import com.github.luben.zstd.Zstd
import com.github.luben.zstd.ZstdDictTrainer
import com.unograce.ksqlite.pageCodecs.BrotliPageCodec
import com.unograce.ksqlite.pageCodecs.DeflatePageCodec
import com.unograce.ksqlite.pageCodecs.LZ4PageCodec
import com.unograce.ksqlite.pageCodecs.XZPageCodec
import com.unograce.ksqlite.pageCodecs.ZstdPageCodec
import ksqlite.kapi.SQLite
import ksqlite.kapi.compress.CompressedPagePacker
import ksqlite.kapi.compress.PageCodec
import ksqlite.types.SqliteOpenFlag
import ksqlite.types.cipher.SqliteMcCodecType
import ksqlite.types.cipher.SqliteMcConfigParamPrefix
import java.nio.file.Files
import java.nio.file.Paths
import java.util.zip.Deflater

/**
 * Generic CLI tool to pack & ChaCha20-encrypt any SQLite database into a compressed
 * page-table container (`meta` + `dicts` + `pages`).
 */
fun main(args: Array<String>) {
    val parsed = parseArgs(args)
    val inputPath = Paths.get(requireNotNull(parsed["input"]) { "Missing --input <path>" })
    val outputPath = Paths.get(requireNotNull(parsed["output"]) { "Missing --output <path>" })
    val codecName = requireNotNull(parsed["codec"]) { "Missing --codec <brotli|deflate|lz4|xz|zstd>" }.lowercase()
    val useDict = parsed.containsKey("dict")
    val pageSize = parsed["page-size"]?.toIntOrNull() ?: 16384
    val outerPageSize = parsed["outer-page-size"]?.toIntOrNull() ?: 32768
    val xzPreset = parsed["xz-preset"]?.toIntOrNull() ?: 2
    val xzDictSize = parsed["xz-dict-size"]?.toIntOrNull()
    val key = parsed["key"] ?: "ksqlite-spine-demo-key-2026"

    val sourceBytes = Files.readAllBytes(inputPath)
    Files.deleteIfExists(outputPath)
    Files.createDirectories(outputPath.parent)

    val codec: PageCodec = when (codecName) {
        "brotli" -> BrotliPageCodec(quality = 6)
        "deflate" -> DeflatePageCodec(level = Deflater.BEST_COMPRESSION)
        "lz4" -> LZ4PageCodec(highCompression = true)
        "xz" -> XZPageCodec(preset = xzPreset, maxDictSize = xzDictSize)
        "zstd" -> ZstdPageCodec(level = Zstd.maxCompressionLevel().coerceAtMost(19))
        else -> error("Unsupported codec '$codecName'. Expected: brotli, deflate, lz4, xz, zstd")
    }

    val dictionary: ByteArray? = if (!useDict) {
        null
    } else when (codecName) {
        "zstd" -> trainZstdDictionary(sourceBytes, pageSize, dictCapacity = 64 * 1024)
        "deflate", "brotli", "xz" -> samplePrefixDictionary(sourceBytes, pageSize, dictCapacity = 32 * 1024)
        "lz4" -> {
            println("Note: LZ4PageCodec does not support preset dictionaries; packing without dictionary.")
            null
        }
        else -> null
    }

    val sqlite = SQLite.initialize()
    val tempPlainOuter = Files.createTempFile("ksqlite_plain_outer_", ".db")
    try {
        // 1. Inspect inner DB `spine_nodes` B-tree to map (book_id, node_id) -> inner_page_no
        val innerRootPage = sqlite.open(
            fileName = inputPath.toString(),
            flags = SqliteOpenFlag.READONLY
        ).use { innerDb ->
            innerDb.prepare("SELECT rootpage FROM sqlite_master WHERE type = 'table' AND name = 'spine_nodes';").use { stmt ->
                stmt.step()?.getLong(0)?.toInt()
            }
        }
        val nodePageEntries = if (innerRootPage != null) {
            SqliteBTreeInspector.inspectSpineNodesPages(sourceBytes, innerRootPage)
        } else {
            emptyList()
        }

        // 2. Pack pages + dicts + meta into unencrypted temp outer DB and VACUUM
        Files.deleteIfExists(tempPlainOuter)
        sqlite.open(
            fileName = tempPlainOuter.toString(),
            flags = SqliteOpenFlag.READWRITE or SqliteOpenFlag.CREATE
        ).use { plainOuter ->
            plainOuter.execute("PRAGMA page_size = $outerPageSize;")
            CompressedPagePacker.pack(
                sourceBytes = sourceBytes,
                outerDb = plainOuter,
                pageSize = pageSize,
                codec = codec,
                dictionary = dictionary,
                dictId = 1L
            )
            plainOuter.execute("VACUUM;")
        }

        // 3. Inspect `pages` B-tree on the VACUUMed outer DB for exact (outer_offset, outer_length)
        val plainOuterBytes = Files.readAllBytes(tempPlainOuter)
        val pagesRootPage = sqlite.open(
            fileName = tempPlainOuter.toString(),
            flags = SqliteOpenFlag.READONLY
        ).use { plainOuter ->
            plainOuter.prepare("SELECT rootpage FROM sqlite_master WHERE type = 'table' AND name = 'pages';").use { stmt ->
                checkNotNull(stmt.step()).getLong(0).toInt()
            }
        }
        val pageLocations = SqliteBTreeInspector.inspectPagesTableLocations(plainOuterBytes, pagesRootPage)
        val sizeBeforeMeta = Files.size(tempPlainOuter)

        // 4. Populate sparse meta_spine_nodes (1 row per inner page: first (book_id, node_id) -> outer range)
        //    WITHOUT vacuuming so `pages` offsets stay intact
        val sparsePageEntries = nodePageEntries
            .groupBy { it.innerPageNo }
            .values
            .map { entries -> entries.minWith(compareBy({ it.bookId }, { it.nodeId })) }
            .sortedWith(compareBy({ it.bookId }, { it.nodeId }))

        if (sparsePageEntries.isNotEmpty()) {
            sqlite.open(
                fileName = tempPlainOuter.toString(),
                flags = SqliteOpenFlag.READWRITE
            ).use { plainOuter ->
                plainOuter.execute("BEGIN IMMEDIATE;")
                plainOuter.execute(
                    """
                    CREATE TABLE meta_spine_nodes (
                        first_book_id INTEGER NOT NULL,
                        first_node_id TEXT NOT NULL,
                        inner_page_no INTEGER NOT NULL,
                        outer_offset INTEGER NOT NULL,
                        outer_length INTEGER NOT NULL,
                        PRIMARY KEY (first_book_id, first_node_id)
                    ) WITHOUT ROWID;
                    """.trimIndent()
                )
                plainOuter.prepare(
                    "INSERT INTO meta_spine_nodes (first_book_id, first_node_id, inner_page_no, outer_offset, outer_length) VALUES (?, ?, ?, ?, ?);"
                ).use { insertStmt ->
                    for (entry in sparsePageEntries) {
                        val loc = pageLocations[entry.innerPageNo.toLong()] ?: continue
                        insertStmt.parameters.bindLong(1, entry.bookId)
                        insertStmt.parameters.bindString(2, entry.nodeId)
                        insertStmt.parameters.bindLong(3, entry.innerPageNo.toLong())
                        insertStmt.parameters.bindLong(4, loc.outerOffset)
                        insertStmt.parameters.bindLong(5, loc.outerLength)
                        insertStmt.step()
                        insertStmt.reset()
                    }
                }
                plainOuter.execute("COMMIT;")
            }
        }
        val sizeAfterMeta = Files.size(tempPlainOuter)
        println(
            "meta_spine_nodes (sparse): ${sparsePageEntries.size} rows (from ${nodePageEntries.size} nodes), " +
                "size impact: +${sizeAfterMeta - sizeBeforeMeta} B ($sizeBeforeMeta B -> $sizeAfterMeta B)"
        )

        // 5. Copy to outputPath and encrypt in-place with ChaCha20 (preserving page offsets)
        Files.copy(tempPlainOuter, outputPath, java.nio.file.StandardCopyOption.REPLACE_EXISTING)
        val baseVfs = requireNotNull(sqlite.virtualFileSystems.default) {
            "Default SQLite VFS is not available"
        }
        val cipherVfs = sqlite.ciphers.virtualFileSystems.create(baseVfs, makeDefault = false)
        try {
            sqlite.open(
                fileName = outputPath.toString(),
                flags = SqliteOpenFlag.READWRITE,
                vfs = cipherVfs.zName
            ).use { outerDb ->
                outerDb.cipherConfig.setCipher(
                    SqliteMcCodecType.CHACHA20,
                    SqliteMcConfigParamPrefix.None
                )
                outerDb.execute("PRAGMA rekey = '${key.replace("'", "''")}';")
            }
            // Verify the encrypted DB opens with setKey and contains meta_spine_nodes
            sqlite.open(
                fileName = outputPath.toString(),
                flags = SqliteOpenFlag.READONLY,
                vfs = cipherVfs.zName
            ).use { verifyDb ->
                verifyDb.cipherConfig.setCipher(
                    SqliteMcCodecType.CHACHA20,
                    SqliteMcConfigParamPrefix.None
                )
                verifyDb.setKey(key.encodeToByteArray())
                val count = verifyDb.prepare("SELECT COUNT(*) FROM meta_spine_nodes;").use { stmt ->
                    stmt.step()?.getLong(0) ?: 0L
                }
                check(count > 0L) { "Verification failed: meta_spine_nodes is empty/missing in $outputPath" }
            }
        } finally {
            cipherVfs.close()
        }
    } finally {
        Files.deleteIfExists(tempPlainOuter)
        if (codec is AutoCloseable) codec.close()
        sqlite.close()
    }

    val outSize = Files.size(outputPath)
    val pct = 100.0 * (sourceBytes.size - outSize) / sourceBytes.size
    println(
        "Packed [${codecName}${if (dictionary != null) "+dict(${dictionary.size}B)" else ""}] " +
            "${sourceBytes.size} B -> $outSize B (${"%.1f".format(pct)}% smaller) => $outputPath"
    )
}

private fun trainZstdDictionary(sourceBytes: ByteArray, pageSize: Int, dictCapacity: Int): ByteArray {
    val totalPages = (sourceBytes.size + pageSize - 1) / pageSize
    val samplePages = sampleIndices(totalPages, maxSamples = 250)
    val sampleBytesTotal = samplePages.sumOf { idx ->
        val start = idx * pageSize
        minOf(pageSize, sourceBytes.size - start)
    }
    val trainer = ZstdDictTrainer(sampleBytesTotal, dictCapacity)
    for (idx in samplePages) {
        val start = idx * pageSize
        val end = minOf(start + pageSize, sourceBytes.size)
        trainer.addSample(sourceBytes.copyOfRange(start, end))
    }
    return trainer.trainSamples()
}

private fun samplePrefixDictionary(sourceBytes: ByteArray, pageSize: Int, dictCapacity: Int): ByteArray {
    val totalPages = (sourceBytes.size + pageSize - 1) / pageSize
    // Skip page 0 (SQLite header) if multiple pages exist, and take representative 2 KB slices
    val sliceSize = 2048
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
    val count = totalPages - startPage
    if (count <= 0) return emptyList()
    if (count <= maxSamples) return (startPage until totalPages).toList()
    val step = count.toDouble() / maxSamples
    return (0 until maxSamples).map { i -> startPage + (i * step).toInt() }
}

private fun parseArgs(args: Array<String>): Map<String, String> {
    val map = mutableMapOf<String, String>()
    var i = 0
    while (i < args.size) {
        val arg = args[i]
        if (arg.startsWith("--")) {
            val key = arg.removePrefix("--")
            val next = args.getOrNull(i + 1)
            if (next != null && !next.startsWith("--")) {
                map[key] = next
                i += 2
            } else {
                map[key] = "true"
                i++
            }
        } else {
            i++
        }
    }
    return map
}
