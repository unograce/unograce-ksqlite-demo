package com.unograce.ksqlite

import ksqlite.kapi.connection.DatabaseConnection
import java.util.Random

data class DbSizeComparison(
    val dbFileName: String,
    val displayName: String,
    val uncompressedSizeBytes: Long,
    val compressedSizeBytes: Long
)

data class ChinookDbStats(
    val dbFileName: String,
    val displayName: String,
    val uncompressedSizeBytes: Long,
    val compressedSizeBytes: Long,
    val pageSize: Int,
    val outerPageCount: Long,
    val dictSizeBytes: Long,
    val tableCounts: Map<String, Long>,
    val totalRows: Long,
    val queryTimeMs: Long,
    val decompressCount: Int,
    val cipherName: String,
    val transportLabel: String,
    val httpRangeRequests: Int = 0,
    val httpRangesCount: Int = 0,
    val diskCacheHits: Int = 0
)

enum class ChinookJoinQuery(
    val label: String,
    val sql: String
) {
    SALES_BY_COUNTRY_GENRE(
        label = "Sales by Country & Genre",
        sql = """
            SELECT i.BillingCountry AS Country, COALESCE(g.Name, 'Unknown') AS Genre,
                   COUNT(DISTINCT i.InvoiceId) AS Orders,
                   SUM(il.Quantity) AS Units,
                   ROUND(SUM(il.UnitPrice * il.Quantity), 2) AS Revenue
            FROM Invoice i
            JOIN InvoiceLine il ON il.InvoiceId = i.InvoiceId
            JOIN Track t ON t.TrackId = il.TrackId
            LEFT JOIN Genre g ON g.GenreId = t.GenreId
            GROUP BY i.BillingCountry, g.Name
            ORDER BY Revenue DESC, Country ASC
        """.trimIndent()
    ),
    TOP_ARTISTS_REVENUE(
        label = "Top Artists Revenue",
        sql = """
            SELECT ar.Name AS Artist,
                   COUNT(DISTINCT al.AlbumId) AS Albums,
                   COUNT(DISTINCT il.InvoiceId) AS Invoices,
                   SUM(il.Quantity) AS TracksSold,
                   ROUND(SUM(il.UnitPrice * il.Quantity), 2) AS Revenue
            FROM Artist ar
            JOIN Album al ON al.ArtistId = ar.ArtistId
            JOIN Track t ON t.AlbumId = al.AlbumId
            JOIN InvoiceLine il ON il.TrackId = t.TrackId
            GROUP BY ar.ArtistId, ar.Name
            ORDER BY Revenue DESC, Artist ASC
        """.trimIndent()
    ),
    EMPLOYEE_SALES_HIERARCHY(
        label = "Employee Rep Rollup",
        sql = """
            SELECT e.FirstName || ' ' || e.LastName AS Employee,
                   COALESCE(m.FirstName || ' ' || m.LastName, 'Top') AS Manager,
                   COUNT(DISTINCT c.CustomerId) AS Customers,
                   COUNT(DISTINCT i.InvoiceId) AS Invoices,
                   ROUND(COALESCE(SUM(i.Total), 0), 2) AS TotalSales
            FROM Employee e
            LEFT JOIN Employee m ON m.EmployeeId = e.ReportsTo
            LEFT JOIN Customer c ON c.SupportRepId = e.EmployeeId
            LEFT JOIN Invoice i ON i.CustomerId = c.CustomerId
            GROUP BY e.EmployeeId
            ORDER BY TotalSales DESC, Employee ASC
        """.trimIndent()
    ),
    CUSTOMER_LIFETIME_VALUE(
        label = "Customer Lifetime Spend",
        sql = """
            SELECT c.FirstName || ' ' || c.LastName AS Customer,
                   c.Country,
                   e.FirstName || ' ' || e.LastName AS SupportRep,
                   COUNT(DISTINCT i.InvoiceId) AS Orders,
                   ROUND(SUM(i.Total), 2) AS LifetimeSpend
            FROM Customer c
            LEFT JOIN Employee e ON e.EmployeeId = c.SupportRepId
            JOIN Invoice i ON i.CustomerId = c.CustomerId
            GROUP BY c.CustomerId
            ORDER BY LifetimeSpend DESC
        """.trimIndent()
    )
}

data class TableRowItem(
    val key: String,
    val header: String,
    val body: String,
    val values: List<String> = emptyList()
)

data class ChinookTablePage(
    val tableName: String,
    val columns: List<String> = emptyList(),
    val rows: List<TableRowItem>,
    val totalRowsInTable: Long,
    val queryTimeMs: Long,
    val decompressCount: Int,
    val httpRangeRequests: Int = 0,
    val httpRangesCount: Int = 0,
    val diskCacheHits: Int = 0
)

data class MetaTrackRow(
    val firstTrackId: Long,
    val innerPageNo: Int,
    val outerOffset: Long,
    val outerLength: Long
)

data class MetaTrackPage(
    val rows: List<MetaTrackRow>,
    val totalRows: Long,
    val tableExists: Boolean,
    val queryTimeMs: Long
)

enum class MultipartSpreadMode(val label: String) {
    EVENLY_SPACED("Evenly Spaced"),
    RANDOM("Random")
}

data class MultipartItemResult(
    val trackId: Long,
    val trackName: String,
    val innerPageNo: Int,
    val outerOffset: Long,
    val outerLength: Long
)

data class MultipartTestResult(
    val modeLabel: String,
    val elapsedMs: Long,
    val httpRequests: Int,
    val diskCacheHits: Int,
    val decompressCount: Int,
    val rangesCount: Int,
    val bytesEstimated: Long,
    val items: List<MultipartItemResult>
)

object ChinookRepository {

    val CHINOOK_TABLES = listOf(
        "Track",
        "Album",
        "Artist",
        "PlaylistTrack",
        "Playlist",
        "InvoiceLine",
        "Invoice",
        "Customer",
        "Employee",
        "Genre",
        "MediaType"
    )

    fun loadSizeComparison(
        env: PlatformDbEnvironment,
        selection: DbSelection
    ): DbSizeComparison {
        val uncompressedSize = EncryptedCompressedDbContainer.ensurePrepped(
            env,
            DbSelection(
                codec = DbCodecKind.DEFAULT,
                useDictionary = false,
                dbName = selection.dbName,
                prepMode = DbPrepMode.PLAIN
            )
        ).length()
        val selectedSize = EncryptedCompressedDbContainer.ensurePrepped(
            env,
            selection
        ).length()
        return DbSizeComparison(
            dbFileName = selection.assetFileName,
            displayName = selection.displayName,
            uncompressedSizeBytes = uncompressedSize,
            compressedSizeBytes = selectedSize
        )
    }

    fun loadStats(
        env: PlatformDbEnvironment,
        selection: DbSelection,
        source: DbSource,
        chunkSize: Int = EncryptedCompressedDbContainer.DEFAULT_REMOTE_CHUNK_SIZE,
        useDiskCache: Boolean = true,
        throttle: NetworkThrottleProfile = NetworkThrottleProfile.NONE
    ): ChinookDbStats {
        val startMs = System.currentTimeMillis()
        return EncryptedCompressedDbContainer.withInnerConnection(
            env = env,
            selection = selection,
            source = source,
            readOuterMeta = selection.usesCompression,
            chunkSize = chunkSize,
            useDiskCache = useDiskCache,
            throttle = throttle
        ) { innerDb, outerInfo, decompressCount ->
            val roomDb = openChinookRoomDb(env, KsqliteReadOnlyRoomDriver(innerDb))
            try {
                val dao = roomDb.chinookDao()
                val allCounts = kotlinx.coroutines.runBlocking { dao.countAllTables() }
                val counts = linkedMapOf(
                    "Album" to allCounts.albums,
                    "Artist" to allCounts.artists,
                    "Customer" to allCounts.customers,
                    "Employee" to allCounts.employees,
                    "Genre" to allCounts.genres,
                    "Invoice" to allCounts.invoices,
                    "InvoiceLine" to allCounts.invoiceLines,
                    "MediaType" to allCounts.mediaTypes,
                    "Playlist" to allCounts.playlists,
                    "PlaylistTrack" to allCounts.playlistTracks,
                    "Track" to allCounts.tracks
                )
                ChinookDbStats(
                    dbFileName = outerInfo.dbFileName,
                    displayName = selection.displayName,
                    uncompressedSizeBytes = outerInfo.uncompressedSizeBytes,
                    compressedSizeBytes = outerInfo.compressedSizeBytes,
                    pageSize = outerInfo.pageSize,
                    outerPageCount = outerInfo.outerPageCount,
                    dictSizeBytes = outerInfo.dictSizeBytes,
                    tableCounts = counts,
                    totalRows = counts.values.sum(),
                    queryTimeMs = System.currentTimeMillis() - startMs,
                    decompressCount = decompressCount(),
                    cipherName = outerInfo.cipherName,
                    transportLabel = outerInfo.transportLabel,
                    httpRangeRequests = outerInfo.httpRangeRequests(),
                    httpRangesCount = outerInfo.httpRangesCount(),
                    diskCacheHits = outerInfo.diskCacheHits()
                )
            } finally {
                roomDb.close()
            }
        }
    }

    fun loadTableRows(
        env: PlatformDbEnvironment,
        selection: DbSelection,
        source: DbSource,
        tableName: String,
        limit: Int = 60,
        offset: Int = 0,
        chunkSize: Int = EncryptedCompressedDbContainer.DEFAULT_REMOTE_CHUNK_SIZE,
        useDiskCache: Boolean = true,
        throttle: NetworkThrottleProfile = NetworkThrottleProfile.NONE
    ): ChinookTablePage {
        val startMs = System.currentTimeMillis()
        require(tableName in CHINOOK_TABLES) { "Unsupported table: $tableName" }

        val prefetchRanges: List<LongRange> = if (tableName == "Track" && source is DbSource.RemoteHttps && selection.usesCompression) {
            EncryptedCompressedDbContainer.withOuterConnection(env, selection) { outerDb ->
                val hasMeta = outerDb.prepare(
                    "SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = 'meta_Track';"
                ).use { it.step() != null }
                if (!hasMeta) {
                    emptyList()
                } else {
                    val rows = ArrayList<LongRange>()
                    outerDb.prepare(
                        """
                        SELECT outer_offset, outer_length
                        FROM meta_Track
                        WHERE first_track_id >= ?
                        ORDER BY first_track_id ASC
                        LIMIT ?;
                        """.trimIndent()
                    ).use { stmt ->
                        stmt.parameters.bindLong(1, (offset + 1).toLong())
                        stmt.parameters.bindLong(2, ((limit / 20) + 4).toLong())
                        while (true) {
                            val r = stmt.step() ?: break
                            val off = r.getLong(0)
                            val len = r.getLong(1)
                            rows.add(off until (off + len))
                        }
                    }
                    rows
                }
            }
        } else {
            emptyList()
        }

        return EncryptedCompressedDbContainer.withInnerConnection(
            env = env,
            selection = selection,
            source = source,
            readOuterMeta = false,
            chunkSize = chunkSize,
            useDiskCache = useDiskCache,
            throttle = throttle,
            prefetchRanges = prefetchRanges
        ) { innerDb, outerInfo, decompressCount ->
            val (columns, rows) = readRowsFromStatement(
                innerDb = innerDb,
                sql = "SELECT * FROM [$tableName] LIMIT $limit OFFSET $offset;",
                keyPrefix = "$tableName:$offset"
            )
            val totalRowsInTable = if (prefetchRanges.isNotEmpty()) {
                (offset + rows.size).toLong()
            } else {
                innerDb.prepare("SELECT COUNT(*) FROM [$tableName];").use { stmt ->
                    checkNotNull(stmt.step()).getLong(0)
                }
            }
            ChinookTablePage(
                tableName = tableName,
                columns = columns,
                rows = rows,
                totalRowsInTable = totalRowsInTable,
                queryTimeMs = System.currentTimeMillis() - startMs,
                decompressCount = decompressCount(),
                httpRangeRequests = outerInfo.httpRangeRequests(),
                httpRangesCount = outerInfo.httpRangesCount(),
                diskCacheHits = outerInfo.diskCacheHits()
            )
        }
    }

    fun loadJoinQueryRows(
        env: PlatformDbEnvironment,
        selection: DbSelection,
        source: DbSource,
        joinQuery: ChinookJoinQuery,
        limit: Int = 60,
        offset: Int = 0,
        chunkSize: Int = EncryptedCompressedDbContainer.DEFAULT_REMOTE_CHUNK_SIZE,
        useDiskCache: Boolean = true,
        throttle: NetworkThrottleProfile = NetworkThrottleProfile.NONE
    ): ChinookTablePage {
        val startMs = System.currentTimeMillis()
        return EncryptedCompressedDbContainer.withInnerConnection(
            env = env,
            selection = selection,
            source = source,
            readOuterMeta = false,
            chunkSize = chunkSize,
            useDiskCache = useDiskCache,
            throttle = throttle
        ) { innerDb, outerInfo, decompressCount ->
            val (columns, rows) = readRowsFromStatement(
                innerDb = innerDb,
                sql = "${joinQuery.sql}\nLIMIT $limit OFFSET $offset;",
                keyPrefix = "${joinQuery.name}:$offset"
            )
            ChinookTablePage(
                tableName = joinQuery.label,
                columns = columns,
                rows = rows,
                totalRowsInTable = (offset + rows.size).toLong(),
                queryTimeMs = System.currentTimeMillis() - startMs,
                decompressCount = decompressCount(),
                httpRangeRequests = outerInfo.httpRangeRequests(),
                httpRangesCount = outerInfo.httpRangesCount(),
                diskCacheHits = outerInfo.diskCacheHits()
            )
        }
    }

    private fun readRowsFromStatement(
        innerDb: DatabaseConnection,
        sql: String,
        keyPrefix: String
    ): Pair<List<String>, List<TableRowItem>> {
        val rows = ArrayList<TableRowItem>()
        var colNames: List<String> = emptyList()
        innerDb.prepare(sql).use { stmt ->
            val colCount = stmt.columnCount
            colNames = (0 until colCount).map { stmt.getColumnName(it).orEmpty() }
            var idx = 0
            while (true) {
                val row = stmt.step() ?: break
                val values = (0 until colCount).map { c ->
                    when (row.getType(c).code) {
                        1 -> row.getLong(c).toString()
                        2 -> row.getDouble(c).toString()
                        3 -> row.getString(c).orEmpty()
                        4 -> "<blob ${row.getByteArray(c)?.size ?: 0}B>"
                        else -> "NULL"
                    }
                }
                val pairs = colNames.indices.map { c -> "${colNames[c]}=${values[c]}" }
                rows.add(
                    TableRowItem(
                        key = "$keyPrefix:$idx",
                        header = "${colNames.firstOrNull() ?: "row"}: ${pairs.firstOrNull()?.substringAfter('=') ?: idx}",
                        body = pairs.joinToString(" • "),
                        values = values
                    )
                )
                idx++
            }
        }
        return colNames to rows
    }

    fun loadMetaTrack(
        env: PlatformDbEnvironment,
        selection: DbSelection,
        limit: Int = 100,
        offset: Int = 0
    ): MetaTrackPage {
        val startMs = System.currentTimeMillis()
        return EncryptedCompressedDbContainer.withOuterConnection(env, selection) { outerDb ->
            val exists = outerDb.prepare(
                "SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = 'meta_Track';"
            ).use { it.step() != null }
            if (!exists) {
                return@withOuterConnection MetaTrackPage(
                    rows = emptyList(),
                    totalRows = 0L,
                    tableExists = false,
                    queryTimeMs = System.currentTimeMillis() - startMs
                )
            }
            val totalRows = outerDb.prepare("SELECT COUNT(*) FROM meta_Track;").use { stmt ->
                checkNotNull(stmt.step()).getLong(0)
            }
            val rows = ArrayList<MetaTrackRow>()
            outerDb.prepare(
                """
                SELECT first_track_id, inner_page_no, outer_offset, outer_length
                FROM meta_Track
                ORDER BY first_track_id ASC
                LIMIT $limit OFFSET $offset
                """.trimIndent()
            ).use { stmt ->
                while (true) {
                    val row = stmt.step() ?: break
                    rows.add(
                        MetaTrackRow(
                            firstTrackId = row.getLong(0),
                            innerPageNo = row.getLong(1).toInt(),
                            outerOffset = row.getLong(2),
                            outerLength = row.getLong(3)
                        )
                    )
                }
            }
            MetaTrackPage(
                rows = rows,
                totalRows = totalRows,
                tableExists = true,
                queryTimeMs = System.currentTimeMillis() - startMs
            )
        }
    }

    fun runMultipartInTest(
        env: PlatformDbEnvironment,
        selection: DbSelection,
        source: DbSource,
        itemCount: Int,
        spreadMode: MultipartSpreadMode,
        chunkSize: Int = EncryptedCompressedDbContainer.DEFAULT_REMOTE_CHUNK_SIZE,
        maxMultipartRanges: Int = EncryptedCompressedDbContainer.DEFAULT_MAX_MULTIPART_RANGES,
        useDiskCache: Boolean = true,
        throttle: NetworkThrottleProfile = NetworkThrottleProfile.NONE
    ): MultipartTestResult {
        val startMs = System.currentTimeMillis()
        val sampledMeta = EncryptedCompressedDbContainer.withOuterConnection(env, selection) { outerDb ->
            val exists = outerDb.prepare(
                "SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = 'meta_Track';"
            ).use { it.step() != null }
            require(exists) {
                "meta_Track is not present in ${selection.assetFileName}"
            }
            val totalRows = outerDb.prepare("SELECT COUNT(*) FROM meta_Track;").use { stmt ->
                checkNotNull(stmt.step()).getLong(0)
            }
            require(totalRows > 0L) { "meta_Track is empty" }
            val count = itemCount.coerceIn(1, totalRows.toInt())
            val offsets: List<Long> = when (spreadMode) {
                MultipartSpreadMode.EVENLY_SPACED -> {
                    (0 until count).map { i -> (i.toLong() * totalRows) / count }.distinct()
                }
                MultipartSpreadMode.RANDOM -> {
                    val rng = Random()
                    val picked = LinkedHashSet<Long>(count)
                    while (picked.size < count) {
                        picked.add((rng.nextDouble() * totalRows).toLong().coerceIn(0L, totalRows - 1L))
                    }
                    picked.sorted()
                }
            }
            offsets.mapNotNull { off ->
                outerDb.prepare(
                    """
                    SELECT first_track_id, inner_page_no, outer_offset, outer_length
                    FROM meta_Track
                    ORDER BY first_track_id ASC
                    LIMIT 1 OFFSET $off
                    """.trimIndent()
                ).use { stmt ->
                    stmt.step()?.let { row ->
                        MetaTrackRow(
                            firstTrackId = row.getLong(0),
                            innerPageNo = row.getLong(1).toInt(),
                            outerOffset = row.getLong(2),
                            outerLength = row.getLong(3)
                        )
                    }
                }
            }
        }

        val ranges = sampledMeta.map { it.outerOffset until (it.outerOffset + it.outerLength) }.distinct()
        val prefetch = if (source is DbSource.RemoteHttps) ranges else emptyList()

        return EncryptedCompressedDbContainer.withInnerConnection(
            env = env,
            selection = selection,
            source = source,
            readOuterMeta = false,
            chunkSize = chunkSize,
            useDiskCache = useDiskCache,
            throttle = throttle,
            prefetchRanges = prefetch,
            maxMultipartRanges = maxMultipartRanges
        ) { innerDb, outerInfo, decompressCount ->
            val items = ArrayList<MultipartItemResult>(sampledMeta.size)
            innerDb.prepare("SELECT Name FROM Track WHERE TrackId = ?;").use { stmt ->
                for (meta in sampledMeta) {
                    stmt.parameters.bindLong(1, meta.firstTrackId)
                    val name = stmt.step()?.getString(0).orEmpty()
                    stmt.reset()
                    items.add(
                        MultipartItemResult(
                            trackId = meta.firstTrackId,
                            trackName = name,
                            innerPageNo = meta.innerPageNo,
                            outerOffset = meta.outerOffset,
                            outerLength = meta.outerLength
                        )
                    )
                }
            }
            MultipartTestResult(
                modeLabel = outerInfo.transportLabel,
                elapsedMs = System.currentTimeMillis() - startMs,
                httpRequests = outerInfo.httpRangeRequests(),
                diskCacheHits = outerInfo.diskCacheHits(),
                decompressCount = decompressCount(),
                rangesCount = ranges.size,
                bytesEstimated = ranges.sumOf { it.last - it.first + 1L },
                items = items
            )
        }
    }
}
