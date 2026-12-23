package com.unograce.ksqlite

import ksqlite.kapi.connection.DatabaseConnection

data class GenericDbStats(
    val dbName: String,
    val dbFileName: String,
    val displayName: String,
    val uncompressedSizeBytes: Long,
    val compressedSizeBytes: Long,
    val pageSize: Int,
    val outerPageCount: Long,
    val dictSizeBytes: Long,
    val tables: List<String>,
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

object GenericDbRepository {

    fun loadStats(
        env: PlatformDbEnvironment,
        selection: DbSelection,
        source: DbSource = DbSource.LocalAsset,
        chunkSize: Int = EncryptedCompressedDbContainer.DEFAULT_REMOTE_CHUNK_SIZE,
        useDiskCache: Boolean = true,
        throttle: NetworkThrottleProfile = NetworkThrottleProfile.NONE
    ): GenericDbStats {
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
            val roomDb = openGenericSchemaRoomDb(env, KsqliteReadOnlyRoomDriver(innerDb))
            try {
                val schemaTables = kotlinx.coroutines.runBlocking { roomDb.schemaDao().listTables() }
                val tableNames = schemaTables.map { it.name }
                val counts = linkedMapOf<String, Long>()
                for (tableName in tableNames) {
                    val escaped = tableName.replace("\"", "\"\"")
                    val count = innerDb.prepare("SELECT COUNT(*) FROM \"$escaped\";").use { stmt ->
                        stmt.step()?.getLong(0) ?: 0L
                    }
                    counts[tableName] = count
                }
                GenericDbStats(
                    dbName = selection.dbName,
                    dbFileName = outerInfo.dbFileName,
                    displayName = selection.displayName,
                    uncompressedSizeBytes = outerInfo.uncompressedSizeBytes,
                    compressedSizeBytes = outerInfo.compressedSizeBytes,
                    pageSize = outerInfo.pageSize,
                    outerPageCount = outerInfo.outerPageCount,
                    dictSizeBytes = outerInfo.dictSizeBytes,
                    tables = tableNames,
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
        val escaped = tableName.replace("\"", "\"\"")
        return EncryptedCompressedDbContainer.withInnerConnection(
            env = env,
            selection = selection,
            source = source,
            readOuterMeta = false,
            chunkSize = chunkSize,
            useDiskCache = useDiskCache,
            throttle = throttle
        ) { innerDb, outerInfo, decompressCount ->
            val (columns, rows) = readRows(
                innerDb = innerDb,
                sql = "SELECT * FROM \"$escaped\" LIMIT $limit OFFSET $offset;",
                keyPrefix = "$tableName:$offset"
            )
            val totalRowsInTable = innerDb.prepare("SELECT COUNT(*) FROM \"$escaped\";").use { stmt ->
                stmt.step()?.getLong(0) ?: 0L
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

    private fun readRows(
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
}
