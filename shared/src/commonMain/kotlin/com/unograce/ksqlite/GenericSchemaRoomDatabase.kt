package com.unograce.ksqlite

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase

@Entity(tableName = "db_schema_entry")
data class SqliteSchemaEntity(
    @PrimaryKey @ColumnInfo(name = "name") val name: String,
    @ColumnInfo(name = "type") val type: String?,
    @ColumnInfo(name = "tbl_name") val tblName: String?,
    @ColumnInfo(name = "rootpage") val rootPage: Long?,
    @ColumnInfo(name = "sql") val sql: String?
)

@Dao
interface GenericSchemaDao {
    @Query(
        "SELECT type, name, tbl_name, rootpage, sql FROM sqlite_master " +
            "WHERE type = 'table' AND name NOT LIKE 'sqlite_%' ORDER BY name;"
    )
    suspend fun listTables(): List<SqliteSchemaEntity>
}

@Database(
    entities = [SqliteSchemaEntity::class],
    version = 1,
    exportSchema = false
)
abstract class GenericSchemaRoomDatabase : RoomDatabase() {
    abstract fun schemaDao(): GenericSchemaDao
}
