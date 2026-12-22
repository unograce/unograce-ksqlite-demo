package com.unograce.ksqlite

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.SQLiteStatement
import ksqlite.kapi.connection.DatabaseConnection
import ksqlite.kapi.statement.PreparedStatement
import ksqlite.kapi.statement.Row

/**
 * [SQLiteDriver] adapter that bridges AndroidX Room (2.7+) to an already-open read-only
 * `ksqlite` [DatabaseConnection] (e.g., backed by `RemoteRangeVfs` -> `ChaCha20` -> `CompressedPageVfs`).
 *
 * Intercepts Room's internal metadata/DDL statements (`room_master_table`, `CREATE TABLE`,
 * `PRAGMA user_version = ...`) as read-only no-ops so Room can open pre-packed read-only
 * databases without attempting writes.
 */
class KsqliteReadOnlyRoomDriver(
    private val connection: DatabaseConnection
) : SQLiteDriver {

    override fun open(fileName: String): SQLiteConnection = KsqliteConnection(connection)

    private class KsqliteConnection(
        private val db: DatabaseConnection
    ) : SQLiteConnection {

        override fun prepare(sql: String): SQLiteStatement {
            val trimmed = sql.trim()
            if (isReadOnlyNoOp(trimmed)) {
                return NoOpStatement
            }
            val effectiveSql = if (trimmed.startsWith("BEGIN EXCLUSIVE", ignoreCase = true) ||
                trimmed.startsWith("BEGIN IMMEDIATE", ignoreCase = true)
            ) {
                "BEGIN DEFERRED"
            } else {
                sql
            }
            return KsqliteStatement(db.prepare(effectiveSql))
        }

        override fun close() {
            // Connection lifecycle is managed by EncryptedCompressedDbContainer
        }

        private fun isReadOnlyNoOp(trimmed: String): Boolean {
            return trimmed.startsWith("CREATE TABLE", ignoreCase = true) ||
                trimmed.startsWith("CREATE INDEX", ignoreCase = true) ||
                trimmed.startsWith("CREATE UNIQUE INDEX", ignoreCase = true) ||
                trimmed.startsWith("INSERT OR REPLACE INTO room_master_table", ignoreCase = true) ||
                trimmed.startsWith("INSERT INTO room_master_table", ignoreCase = true) ||
                (trimmed.startsWith("PRAGMA user_version", ignoreCase = true) && trimmed.contains('=')) ||
                (trimmed.startsWith("PRAGMA journal_mode", ignoreCase = true) && trimmed.contains('=')) ||
                (trimmed.startsWith("PRAGMA synchronous", ignoreCase = true) && trimmed.contains('='))
        }
    }

    private class KsqliteStatement(
        private val stmt: PreparedStatement
    ) : SQLiteStatement {

        private var currentRow: Row? = null

        override fun bindBlob(index: Int, value: ByteArray) {
            stmt.parameters.bindByteArray(index, value)
        }

        override fun bindDouble(index: Int, value: Double) {
            stmt.parameters.bindDouble(index, value)
        }

        override fun bindLong(index: Int, value: Long) {
            stmt.parameters.bindLong(index, value)
        }

        override fun bindText(index: Int, value: String) {
            stmt.parameters.bindString(index, value)
        }

        override fun bindNull(index: Int) {
            stmt.parameters.bindNull(index)
        }

        override fun getBlob(index: Int): ByteArray =
            checkNotNull(currentRow) { "No current row" }.getByteArray(index) ?: ByteArray(0)

        override fun getDouble(index: Int): Double =
            checkNotNull(currentRow) { "No current row" }.getDouble(index)

        override fun getLong(index: Int): Long =
            checkNotNull(currentRow) { "No current row" }.getLong(index)

        override fun getText(index: Int): String =
            checkNotNull(currentRow) { "No current row" }.getString(index).orEmpty()

        override fun isNull(index: Int): Boolean =
            checkNotNull(currentRow) { "No current row" }.getType(index).code == 5

        override fun getColumnCount(): Int = stmt.columnCount

        override fun getColumnName(index: Int): String = stmt.getColumnName(index).orEmpty()

        override fun getColumnType(index: Int): Int =
            checkNotNull(currentRow) { "No current row" }.getType(index).code

        override fun step(): Boolean {
            currentRow = stmt.step()
            return currentRow != null
        }

        override fun reset() {
            currentRow = null
            stmt.reset()
        }

        override fun clearBindings() {
            stmt.parameters.clear()
        }

        override fun close() {
            currentRow = null
            stmt.close()
        }
    }

    private object NoOpStatement : SQLiteStatement {
        override fun bindBlob(index: Int, value: ByteArray) = Unit
        override fun bindDouble(index: Int, value: Double) = Unit
        override fun bindLong(index: Int, value: Long) = Unit
        override fun bindText(index: Int, value: String) = Unit
        override fun bindNull(index: Int) = Unit
        override fun getBlob(index: Int): ByteArray = ByteArray(0)
        override fun getDouble(index: Int): Double = 0.0
        override fun getLong(index: Int): Long = 0L
        override fun getText(index: Int): String = ""
        override fun isNull(index: Int): Boolean = true
        override fun getColumnCount(): Int = 0
        override fun getColumnName(index: Int): String = ""
        override fun getColumnType(index: Int): Int = 5
        override fun step(): Boolean = false
        override fun reset() = Unit
        override fun clearBindings() = Unit
        override fun close() = Unit
    }
}
