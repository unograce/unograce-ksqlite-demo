package com.unograce.ksqlite

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.room.Room
import androidx.sqlite.SQLiteDriver
import java.io.File

class AndroidDbEnvironment(context: Context) : PlatformDbEnvironment {
    internal val appContext: Context = context.applicationContext

    override val platformName: String = "Android"
    override val baseDir: File = appContext.filesDir
    override val cacheDir: File = appContext.cacheDir

    override fun listAssetNames(): List<String> =
        appContext.assets.list("").orEmpty().toList()

    override fun readAssetText(assetFileName: String): String =
        appContext.assets.open(assetFileName).bufferedReader().use { it.readText() }

    override fun copyAssetToFile(assetFileName: String, dest: File) {
        appContext.assets.open(assetFileName).use { input ->
            dest.outputStream().use { output ->
                input.copyTo(output)
            }
        }
    }

    override fun copyToClipboard(label: String, text: String) {
        val clipboard = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
    }
}

internal actual fun openChinookRoomDb(
    env: PlatformDbEnvironment,
    driver: SQLiteDriver
): ChinookRoomDatabase {
    val ctx = (env as AndroidDbEnvironment).appContext
    return Room.databaseBuilder(
        ctx,
        ChinookRoomDatabase::class.java,
        "chinook-readonly"
    ).configureReadOnly(driver)
}

internal actual fun openGenericSchemaRoomDb(
    env: PlatformDbEnvironment,
    driver: SQLiteDriver
): GenericSchemaRoomDatabase {
    val ctx = (env as AndroidDbEnvironment).appContext
    return Room.databaseBuilder(
        ctx,
        GenericSchemaRoomDatabase::class.java,
        "generic-schema-readonly"
    ).configureReadOnly(driver)
}
