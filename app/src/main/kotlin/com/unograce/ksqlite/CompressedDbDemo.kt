package com.unograce.ksqlite

import com.unograce.ksqlite.pageCodecs.DeflatePageCodec
import ksqlite.kapi.SQLite
import ksqlite.kapi.compress.CompressedPagePacker
import ksqlite.kapi.compress.CompressedPageVfs
import ksqlite.types.SqliteOpenFlag
import java.io.File

data class CompressedDbDemoResult(
    val sourceSizeBytes: Long,
    val compressedSizeBytes: Long,
    val metaFileSize: Long,
    val metaPageSize: Int,
    val outerPageCount: Long,
    val totalRowCount: Long,
    val queriedItem: String,
    val decompressBeforeRepeat: Int,
    val decompressAfterRepeat: Int,
    val readOnlyWriteRejected: Boolean,
    val readOnlyErrorMessage: String?,
    val sampleRows: List<String>
)

object CompressedDbDemo {

    private const val PAGE_SIZE = 8192
    private const val ROW_COUNT = 500
    private const val VFS_NAME = "demo_compressed_ro_vfs"

    /**
     * 1. Creates a normal SQLite database on disk and populates it.
     * 2. Packs it into an outer compressed page-table DB (`packed_readonly.db`).
     * 3. Opens the outer DB through [CompressedPageVfs] with [SqliteOpenFlag.READONLY].
     * 4. Queries rows, verifies LRU cache hits, and verifies writes are rejected.
     */
    fun run(filesDir: File): CompressedDbDemoResult {
        val sourceFile = File(filesDir, "source_uncompressed.db")
        val outerFile = File(filesDir, "packed_readonly.db")
        sourceFile.delete()
        outerFile.delete()

        val sqlite = SQLite.initialize()
        val codec = CountingPageCodec(DeflatePageCodec())

        try {
            // 1. Create and populate a normal SQLite database on disk
            sqlite.open(sourceFile.absolutePath).use { sourceDb ->
                sourceDb.execute("PRAGMA page_size = $PAGE_SIZE;")
                sourceDb.execute(
                    "CREATE TABLE items (id INTEGER PRIMARY KEY, category TEXT NOT NULL, title TEXT NOT NULL);"
                )
                sourceDb.execute("BEGIN IMMEDIATE;")
                sourceDb.prepare("INSERT INTO items (id, category, title) VALUES (?, ?, ?);").use { stmt ->
                    for (i in 1..ROW_COUNT) {
                        stmt.parameters.bindLong(1, i.toLong())
                        stmt.parameters.bindString(2, "Category-${(i % 5) + 1}")
                        stmt.parameters.bindString(
                            3,
                            "Compressed Read-Only Item #$i with repetitive sample text for Deflate compression"
                        )
                        stmt.step()
                        stmt.reset()
                    }
                }
                sourceDb.execute("COMMIT;")
            }

            val sourceSizeBytes = sourceFile.length()
            val sourceBytes = sourceFile.readBytes()
            sourceFile.delete()

            // 2. Pack into outer compressed container DB (creates `meta` and `pages` tables)
            sqlite.open(outerFile.absolutePath).use { outerDb ->
                CompressedPagePacker.pack(
                    sourceBytes = sourceBytes,
                    outerDb = outerDb,
                    pageSize = PAGE_SIZE,
                    codec = codec
                )
            }
            val compressedSizeBytes = outerFile.length()

            // Inspect the outer container tables directly using the default VFS
            var metaFileSize = 0L
            var metaPageSize = 0
            var outerPageCount = 0L
            sqlite.open(outerFile.absolutePath, flags = SqliteOpenFlag.READONLY).use { outerDb ->
                outerDb.prepare("SELECT value FROM meta WHERE key = 'file_size';").use { stmt ->
                    metaFileSize = checkNotNull(stmt.step()).getLong(0)
                }
                outerDb.prepare("SELECT value FROM meta WHERE key = 'page_size';").use { stmt ->
                    metaPageSize = checkNotNull(stmt.step()).getLong(0).toInt()
                }
                outerDb.prepare("SELECT COUNT(*) FROM pages;").use { stmt ->
                    outerPageCount = checkNotNull(stmt.step()).getLong(0)
                }
            }

            // 3. Register CompressedPageVfs and open the outer DB as a read-only inner DB
            codec.resetStats()
            val vfs = CompressedPageVfs(
                name = VFS_NAME,
                sqlite = sqlite,
                codec = codec,
                cacheCapacity = 16
            )
            sqlite.virtualFileSystems.register(vfs, makeDefault = false)

            try {
                sqlite.open(
                    fileName = outerFile.absolutePath,
                    flags = SqliteOpenFlag.READONLY,
                    vfs = VFS_NAME
                ).use { innerDb ->
                    val totalRowCount = innerDb.prepare("SELECT COUNT(*) FROM items;").use { stmt ->
                        checkNotNull(stmt.step()).getLong(0)
                    }

                    val queriedItem = innerDb.prepare(
                        "SELECT id, category, title FROM items WHERE id = ?;"
                    ).use { stmt ->
                        stmt.parameters.bindLong(1, 321L)
                        val row = checkNotNull(stmt.step())
                        "#${row.getLong(0)} [${row.getString(1)}] ${row.getString(2)}"
                    }

                    // Repeat the exact same query to verify in-memory LRU page cache hit
                    val decompressBeforeRepeat = codec.decompressCount
                    innerDb.prepare("SELECT title FROM items WHERE id = ?;").use { stmt ->
                        stmt.parameters.bindLong(1, 321L)
                        checkNotNull(stmt.step()).getString(0)
                    }
                    val decompressAfterRepeat = codec.decompressCount

                    val sampleRows = buildList {
                        innerDb.prepare(
                            "SELECT id, category, title FROM items ORDER BY id ASC LIMIT 8;"
                        ).use { stmt ->
                            while (true) {
                                val row = stmt.step() ?: break
                                add("#${row.getLong(0)} [${row.getString(1)}] ${row.getString(2)}")
                            }
                        }
                    }

                    // Verify READONLY enforcement
                    var readOnlyWriteRejected = false
                    var readOnlyErrorMessage: String? = null
                    try {
                        innerDb.execute("INSERT INTO items (id, category, title) VALUES (9999, 'Test', 'Should fail');")
                    } catch (t: Throwable) {
                        readOnlyWriteRejected = true
                        readOnlyErrorMessage = t.message ?: t::class.simpleName
                    }

                    return CompressedDbDemoResult(
                        sourceSizeBytes = sourceSizeBytes,
                        compressedSizeBytes = compressedSizeBytes,
                        metaFileSize = metaFileSize,
                        metaPageSize = metaPageSize,
                        outerPageCount = outerPageCount,
                        totalRowCount = totalRowCount,
                        queriedItem = queriedItem,
                        decompressBeforeRepeat = decompressBeforeRepeat,
                        decompressAfterRepeat = decompressAfterRepeat,
                        readOnlyWriteRejected = readOnlyWriteRejected,
                        readOnlyErrorMessage = readOnlyErrorMessage,
                        sampleRows = sampleRows
                    )
                }
            } finally {
                sqlite.virtualFileSystems.unregister(vfs)
                vfs.close()
            }
        } finally {
            sqlite.close()
        }
    }
}
