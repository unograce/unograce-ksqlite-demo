package com.unograce.ksqlite

import androidx.room.Room
import androidx.sqlite.SQLiteDriver
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.io.File

class DesktopDbEnvironment(
    private val assetsDir: File,
    workDir: File = File(System.getProperty("user.home"), ".ksqlite-demo")
) : PlatformDbEnvironment {

    override val platformName: String = "Windows/JVM"
    override val baseDir: File = File(workDir, "files").apply { mkdirs() }
    override val cacheDir: File = File(workDir, "cache").apply { mkdirs() }

    override fun listAssetNames(): List<String> =
        assetsDir.listFiles().orEmpty().filter { it.isFile }.map { it.name }

    override fun readAssetText(assetFileName: String): String =
        File(assetsDir, assetFileName).readText()

    override fun copyAssetToFile(assetFileName: String, dest: File) {
        File(assetsDir, assetFileName).copyTo(dest, overwrite = true)
    }

    override fun copyToClipboard(label: String, text: String) {
        runCatching {
            val selection = StringSelection(text)
            Toolkit.getDefaultToolkit().systemClipboard.setContents(selection, selection)
        }
    }
}

internal actual fun openChinookRoomDb(
    env: PlatformDbEnvironment,
    driver: SQLiteDriver
): ChinookRoomDatabase = Room.databaseBuilder<ChinookRoomDatabase>(
    name = File(env.baseDir, "chinook-readonly.db").absolutePath
).configureReadOnly(driver)

internal actual fun openGenericSchemaRoomDb(
    env: PlatformDbEnvironment,
    driver: SQLiteDriver
): GenericSchemaRoomDatabase = Room.databaseBuilder<GenericSchemaRoomDatabase>(
    name = File(env.baseDir, "generic-schema-readonly.db").absolutePath
).configureReadOnly(driver)
