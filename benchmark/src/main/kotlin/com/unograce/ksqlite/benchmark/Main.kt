package com.unograce.ksqlite.benchmark

import com.unograce.ksqlite.ChinookRepository
import com.unograce.ksqlite.DbAssetScanner
import com.unograce.ksqlite.DbCodecKind
import com.unograce.ksqlite.DbPrepMode
import com.unograce.ksqlite.DbSelection
import com.unograce.ksqlite.DbSource
import com.unograce.ksqlite.DesktopDbEnvironment
import com.unograce.ksqlite.EncryptedCompressedDbContainer
import com.unograce.ksqlite.GenericDbRepository
import com.unograce.ksqlite.NetworkThrottleProfile
import ksqlite.kapi.compress.CryptoRegistry
import java.io.File
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private data class BenchmarkRow(
    val assetName: String,
    val modeLabel: String,
    val codecLabel: String,
    val dictLabel: String,
    val encryptionLabel: String,
    val plainBytes: Long,
    val packedBytes: Long,
    val outerPageSize: Int?,
    val outerPages: Long?,
    val dictBytes: Long?,
    val prepMs: Long,
    val statsLocalMs: Long?,
    val statsLocalDecomp: Int?,
    val statsRemoteMs: Long?,
    val statsRemoteReqs: Int?,
    val statsRemoteRanges: Int?,
    val largestTable: String?,
    val largestTableRows: Long?,
    val scanLocalMs: Long?,
    val scanLocalDecomp: Int?,
    val scanRemoteMs: Long?,
    val scanRemoteReqs: Int?,
    val scanRemoteRanges: Int?,
    val totalRows: Long?,
    val error: String? = null
)

fun main() {
    val projectRoot = listOf(File("."), File(".."))
        .map { it.canonicalFile }
        .firstOrNull { File(it, "app/src/main/assets").isDirectory }
        ?: error("Could not locate app/src/main/assets from ${File(".").absolutePath}")

    val assetsDir = File(projectRoot, "app/src/main/assets")
    val reportFile = File(projectRoot, "benchmark-report.md")
    val perDbDir = File(projectRoot, "benchmark-reports").apply { mkdirs() }
    val env = DesktopDbEnvironment(assetsDir = assetsDir)
    val assets = DbAssetScanner.discoverAssets(env)
    val cipherAlgorithms = CryptoRegistry.availableAlgorithms()

    println("Discovered ${assets.size} assets in ${assetsDir.absolutePath}: ${assets.joinToString { it.assetFileName }}")
    println("Available KMP algorithms on ${env.platformName}: ${cipherAlgorithms.joinToString { it.label }}")

    val md = StringBuilder()
    md.appendLine("# Ksqlite KMP Benchmark Report")
    md.appendLine()
    md.appendLine("- **Generated**: ${ZonedDateTime.now().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)}")
    md.appendLine("- **Platform**: ${env.platformName}")
    md.appendLine("- **Assets**: ${assets.joinToString { "`${it.assetFileName}`" }}")
    md.appendLine("- **KMP Crypto Algorithms**: ${cipherAlgorithms.joinToString { "`${it.label}`" }}")
    md.appendLine()

    for (asset in assets) {
        println("\n=== Benchmarking ${asset.name} (${asset.assetFileName}) ===")
        val selections = buildCombinations(asset.name, cipherAlgorithms)
        val plainSelection = DbSelection(
            codec = DbCodecKind.DEFAULT,
            useDictionary = false,
            dbName = asset.name,
            prepMode = DbPrepMode.PLAIN
        )
        val plainBytes = EncryptedCompressedDbContainer.ensurePrepped(env, plainSelection).length()

        val rows = ArrayList<BenchmarkRow>(selections.size)
        for ((index, sel) in selections.withIndex()) {
            println("[${index + 1}/${selections.size}] ${asset.name}: ${sel.displayName}")
            val row = runSingleBenchmark(env, asset.isChinook, sel, plainBytes)
            rows.add(row)
        }

        val sampleOk = rows.firstOrNull { it.error == null && it.largestTable != null }
        val sectionMd = buildAssetMarkdown(asset.name, asset.assetFileName, plainBytes, sampleOk, rows)
        md.append(sectionMd)

        val slug = asset.name.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')
        val assetMdFile = File(perDbDir, "$slug.md")
        val assetCsvFile = File(perDbDir, "$slug.csv")
        assetMdFile.writeText(
            "# ${asset.name} (`${asset.assetFileName}`) Benchmark\n\n" +
                "- **Generated**: ${ZonedDateTime.now().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)}\n" +
                "- **Platform**: ${env.platformName}\n\n" +
                sectionMd
        )
        assetCsvFile.writeText(buildAssetCsv(rows))
        println("Wrote ${assetMdFile.name} and ${assetCsvFile.name} to ${perDbDir.absolutePath}")
    }

    reportFile.writeText(md.toString())
    println("\nBenchmark report written to: ${reportFile.absolutePath}")
    println("Per-DB reports written to: ${perDbDir.absolutePath}")
}

private fun buildAssetMarkdown(
    assetName: String,
    assetFileName: String,
    plainBytes: Long,
    sampleOk: BenchmarkRow?,
    rows: List<BenchmarkRow>
): String {
    val sb = StringBuilder()
    sb.appendLine("## $assetName (`$assetFileName`)")
    sb.appendLine()
    sb.appendLine(
        "- **Plain size**: ${formatBytes(plainBytes)} | **Inner total rows**: ${sampleOk?.totalRows ?: "-"} | " +
            "**Largest table (`SELECT *` target)**: `${sampleOk?.largestTable ?: "-"}` (${sampleOk?.largestTableRows ?: "-"} rows)"
    )
    sb.appendLine()
    sb.appendLine(
        "| Mode | Codec | Dict | Encryption | Size | Saved | Outer PageSz / Pages | Dict | Prep (ms) | " +
            "Stats Local (ms) | Stats Decomp | Stats Remote (ms) | Stats HTTP (Ranges) | " +
            "Scan Local (ms) | Scan Decomp | Scan Remote (ms) | Scan HTTP (Ranges) | Status |"
    )
    sb.appendLine("|---|---|---:|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---|")
    for (r in rows) {
        val savedPct = if (r.plainBytes > 0L) {
            100.0 * (1.0 - r.packedBytes.toDouble() / r.plainBytes.toDouble())
        } else 0.0
        val savedStr = String.format(Locale.US, "%.1f%%", savedPct)
        val outerStr = if (r.outerPageSize != null) "${r.outerPageSize} / ${r.outerPages ?: 0}" else "-"
        val dictSizeStr = r.dictBytes?.let { if (it > 0L) formatBytes(it) else "-" } ?: "-"
        val statsHttpStr = if (r.statsRemoteReqs != null) "${r.statsRemoteReqs} (${r.statsRemoteRanges ?: r.statsRemoteReqs})" else "-"
        val scanHttpStr = if (r.scanRemoteReqs != null) "${r.scanRemoteReqs} (${r.scanRemoteRanges ?: r.scanRemoteReqs})" else "-"
        val statusStr = r.error?.replace("\n", " ")?.take(80) ?: "OK"
        sb.appendLine(
            "| ${r.modeLabel} | ${r.codecLabel} | ${r.dictLabel} | ${r.encryptionLabel} | " +
                "${formatBytes(r.packedBytes)} | $savedStr | $outerStr | $dictSizeStr | ${r.prepMs} | " +
                "${r.statsLocalMs ?: "-"} | ${r.statsLocalDecomp ?: "-"} | ${r.statsRemoteMs ?: "-"} | $statsHttpStr | " +
                "${r.scanLocalMs ?: "-"} | ${r.scanLocalDecomp ?: "-"} | ${r.scanRemoteMs ?: "-"} | $scanHttpStr | $statusStr |"
        )
    }
    sb.appendLine()
    return sb.toString()
}

private fun buildAssetCsv(rows: List<BenchmarkRow>): String {
    val sb = StringBuilder()
    sb.appendLine(
        "asset,mode,codec,dictionary,encryption,plain_bytes,packed_bytes,saved_pct," +
            "outer_page_size,outer_pages,dict_bytes,prep_ms," +
            "stats_local_ms,stats_decomp,stats_remote_ms,stats_http_requests,stats_http_ranges," +
            "largest_table,largest_table_rows,scan_local_ms,scan_decomp,scan_remote_ms,scan_http_requests,scan_http_ranges,total_rows,status"
    )
    for (r in rows) {
        val savedPct = if (r.plainBytes > 0L) {
            100.0 * (1.0 - r.packedBytes.toDouble() / r.plainBytes.toDouble())
        } else 0.0
        val cols = listOf(
            csvCell(r.assetName),
            csvCell(r.modeLabel),
            csvCell(r.codecLabel),
            csvCell(r.dictLabel),
            csvCell(r.encryptionLabel),
            r.plainBytes.toString(),
            r.packedBytes.toString(),
            String.format(Locale.US, "%.2f", savedPct),
            (r.outerPageSize ?: "").toString(),
            (r.outerPages ?: "").toString(),
            (r.dictBytes ?: "").toString(),
            r.prepMs.toString(),
            (r.statsLocalMs ?: "").toString(),
            (r.statsLocalDecomp ?: "").toString(),
            (r.statsRemoteMs ?: "").toString(),
            (r.statsRemoteReqs ?: "").toString(),
            (r.statsRemoteRanges ?: "").toString(),
            csvCell(r.largestTable.orEmpty()),
            (r.largestTableRows ?: "").toString(),
            (r.scanLocalMs ?: "").toString(),
            (r.scanLocalDecomp ?: "").toString(),
            (r.scanRemoteMs ?: "").toString(),
            (r.scanRemoteReqs ?: "").toString(),
            (r.scanRemoteRanges ?: "").toString(),
            (r.totalRows ?: "").toString(),
            csvCell(r.error?.replace("\n", " ") ?: "OK")
        )
        sb.appendLine(cols.joinToString(","))
    }
    return sb.toString()
}

private fun csvCell(value: String): String {
    return if (value.contains(',') || value.contains('"') || value.contains('\n')) {
        "\"${value.replace("\"", "\"\"")}\""
    } else {
        value
    }
}

private fun buildCombinations(
    dbName: String,
    cipherAlgorithms: List<ksqlite.kapi.compress.CipherAlgorithm>
): List<DbSelection> {
    val list = ArrayList<DbSelection>()

    list += DbSelection(
        codec = DbCodecKind.DEFAULT,
        useDictionary = false,
        dbName = dbName,
        prepMode = DbPrepMode.PLAIN
    )

    val codecs = DbCodecKind.entries.filter { it != DbCodecKind.DEFAULT }
    for (codec in codecs) {
        val dictModes = if (codec.supportsDictionary) listOf(false, true) else listOf(false)
        for (useDict in dictModes) {
            list += DbSelection(
                codec = codec,
                useDictionary = useDict,
                dbName = dbName,
                prepMode = DbPrepMode.COMPRESSION_ONLY
            )
        }
    }

    for (alg in cipherAlgorithms) {
        list += DbSelection(
            codec = DbCodecKind.ZSTD,
            useDictionary = true,
            dbName = dbName,
            prepMode = DbPrepMode.COMPRESSED_AND_ENCRYPTED,
            cipherAlgorithm = alg
        )
    }

    return list
}

private fun runSingleBenchmark(
    env: DesktopDbEnvironment,
    isChinook: Boolean,
    selection: DbSelection,
    plainBytes: Long
): BenchmarkRow {
    val dictLabel = if (selection.usesCompression && selection.effectiveCodec.supportsDictionary && selection.useDictionary) {
        "Yes"
    } else {
        "No"
    }
    val codecLabel = if (selection.usesCompression) selection.effectiveCodec.label else "-"
    val encLabel = if (selection.usesEncryption) {
        selection.cipherAlgorithm.label
    } else {
        "None"
    }

    val prepStart = System.currentTimeMillis()
    val preppedFile = try {
        EncryptedCompressedDbContainer.ensurePrepped(env, selection)
    } catch (t: Throwable) {
        return BenchmarkRow(
            assetName = selection.dbName,
            modeLabel = selection.prepMode.label,
            codecLabel = codecLabel,
            dictLabel = dictLabel,
            encryptionLabel = encLabel,
            plainBytes = plainBytes,
            packedBytes = 0L,
            outerPageSize = null,
            outerPages = null,
            dictBytes = null,
            prepMs = System.currentTimeMillis() - prepStart,
            statsLocalMs = null,
            statsLocalDecomp = null,
            statsRemoteMs = null,
            statsRemoteReqs = null,
            statsRemoteRanges = null,
            largestTable = null,
            largestTableRows = null,
            scanLocalMs = null,
            scanLocalDecomp = null,
            scanRemoteMs = null,
            scanRemoteReqs = null,
            scanRemoteRanges = null,
            totalRows = null,
            error = t.message ?: t.toString()
        )
    }
    val prepMs = System.currentTimeMillis() - prepStart
    val packedBytes = preppedFile.length()

    var outerPageSize: Int? = null
    var outerPages: Long? = null
    var dictBytes: Long? = null
    var statsLocalMs: Long? = null
    var statsLocalDecomp: Int? = null
    var statsRemoteMs: Long? = null
    var statsRemoteReqs: Int? = null
    var statsRemoteRanges: Int? = null
    var largestTable: String? = null
    var largestTableRows: Long? = null
    var scanLocalMs: Long? = null
    var scanLocalDecomp: Int? = null
    var scanRemoteMs: Long? = null
    var scanRemoteReqs: Int? = null
    var scanRemoteRanges: Int? = null
    var totalRows: Long? = null
    var errMsg: String? = null

    try {
        if (isChinook) {
            val s = ChinookRepository.loadStats(env, selection, DbSource.LocalAsset)
            outerPageSize = s.pageSize
            outerPages = s.outerPageCount
            dictBytes = s.dictSizeBytes
            statsLocalMs = s.queryTimeMs
            statsLocalDecomp = s.decompressCount
            totalRows = s.totalRows
            val maxEntry = s.tableCounts.maxByOrNull { it.value }
            largestTable = maxEntry?.key
            largestTableRows = maxEntry?.value

            val r = ChinookRepository.loadStats(
                env = env,
                selection = selection,
                source = DbSource.RemoteHttps(),
                chunkSize = EncryptedCompressedDbContainer.DEFAULT_REMOTE_CHUNK_SIZE,
                useDiskCache = false,
                throttle = NetworkThrottleProfile.NONE
            )
            statsRemoteMs = r.queryTimeMs
            statsRemoteReqs = r.httpRangeRequests
            statsRemoteRanges = r.httpRangesCount
        } else {
            val s = GenericDbRepository.loadStats(env, selection, DbSource.LocalAsset)
            outerPageSize = s.pageSize
            outerPages = s.outerPageCount
            dictBytes = s.dictSizeBytes
            statsLocalMs = s.queryTimeMs
            statsLocalDecomp = s.decompressCount
            totalRows = s.totalRows
            val maxEntry = s.tableCounts.maxByOrNull { it.value }
            largestTable = maxEntry?.key
            largestTableRows = maxEntry?.value

            val r = GenericDbRepository.loadStats(
                env = env,
                selection = selection,
                source = DbSource.RemoteHttps(),
                chunkSize = EncryptedCompressedDbContainer.DEFAULT_REMOTE_CHUNK_SIZE,
                useDiskCache = false,
                throttle = NetworkThrottleProfile.NONE
            )
            statsRemoteMs = r.queryTimeMs
            statsRemoteReqs = r.httpRangeRequests
            statsRemoteRanges = r.httpRangesCount
        }

        if (largestTable != null) {
            val (lScanMs, lScanDecomp, _, _) = measureFullTableScan(
                env = env,
                selection = selection,
                source = DbSource.LocalAsset,
                tableName = largestTable
            )
            scanLocalMs = lScanMs
            scanLocalDecomp = lScanDecomp

            val (rScanMs, _, rScanReqs, rScanRanges) = measureFullTableScan(
                env = env,
                selection = selection,
                source = DbSource.RemoteHttps(),
                tableName = largestTable
            )
            scanRemoteMs = rScanMs
            scanRemoteReqs = rScanReqs
            scanRemoteRanges = rScanRanges
        }
    } catch (t: Throwable) {
        errMsg = t.message ?: t.toString()
    }

    return BenchmarkRow(
        assetName = selection.dbName,
        modeLabel = selection.prepMode.label,
        codecLabel = codecLabel,
        dictLabel = dictLabel,
        encryptionLabel = encLabel,
        plainBytes = plainBytes,
        packedBytes = packedBytes,
        outerPageSize = outerPageSize,
        outerPages = outerPages,
        dictBytes = dictBytes,
        prepMs = prepMs,
        statsLocalMs = statsLocalMs,
        statsLocalDecomp = statsLocalDecomp,
        statsRemoteMs = statsRemoteMs,
        statsRemoteReqs = statsRemoteReqs,
        statsRemoteRanges = statsRemoteRanges,
        largestTable = largestTable,
        largestTableRows = largestTableRows,
        scanLocalMs = scanLocalMs,
        scanLocalDecomp = scanLocalDecomp,
        scanRemoteMs = scanRemoteMs,
        scanRemoteReqs = scanRemoteReqs,
        scanRemoteRanges = scanRemoteRanges,
        totalRows = totalRows,
        error = errMsg
    )
}

private data class ScanMetrics(
    val elapsedMs: Long,
    val decompressCount: Int,
    val httpRequests: Int,
    val httpRanges: Int
)

private fun measureFullTableScan(
    env: DesktopDbEnvironment,
    selection: DbSelection,
    source: DbSource,
    tableName: String
): ScanMetrics {
    val startMs = System.currentTimeMillis()
    val escaped = tableName.replace("\"", "\"\"")
    return EncryptedCompressedDbContainer.withInnerConnection(
        env = env,
        selection = selection,
        source = source,
        readOuterMeta = false,
        chunkSize = EncryptedCompressedDbContainer.DEFAULT_REMOTE_CHUNK_SIZE,
        useDiskCache = false,
        throttle = NetworkThrottleProfile.NONE
    ) { innerDb, outerInfo, decompressCount ->
        innerDb.prepare("SELECT * FROM \"$escaped\";").use { stmt ->
            val colCount = stmt.columnCount
            while (true) {
                val row = stmt.step() ?: break
                for (c in 0 until colCount) {
                    row.getType(c)
                }
            }
        }
        ScanMetrics(
            elapsedMs = System.currentTimeMillis() - startMs,
            decompressCount = decompressCount(),
            httpRequests = outerInfo.httpRangeRequests(),
            httpRanges = outerInfo.httpRangesCount()
        )
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    return String.format(Locale.US, "%.2f MB", mb)
}
