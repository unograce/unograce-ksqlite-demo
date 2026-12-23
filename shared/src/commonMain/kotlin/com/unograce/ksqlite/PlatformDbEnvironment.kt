package com.unograce.ksqlite

import androidx.room.RoomDatabase
import androidx.sqlite.SQLiteDriver
import java.io.File

interface PlatformDbEnvironment {
    val platformName: String
    val baseDir: File
    val cacheDir: File
    fun listAssetNames(): List<String>
    fun readAssetText(assetFileName: String): String
    fun copyAssetToFile(assetFileName: String, dest: File)
    fun copyToClipboard(label: String, text: String)
}

internal expect fun openChinookRoomDb(
    env: PlatformDbEnvironment,
    driver: SQLiteDriver
): ChinookRoomDatabase

internal expect fun openGenericSchemaRoomDb(
    env: PlatformDbEnvironment,
    driver: SQLiteDriver
): GenericSchemaRoomDatabase

internal fun <T : RoomDatabase> RoomDatabase.Builder<T>.configureReadOnly(
    driver: SQLiteDriver
): T = setDriver(driver)
    .build()
