package com.unograce.ksqlite.desktop

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.unograce.ksqlite.DemoApp
import com.unograce.ksqlite.DesktopDbEnvironment
import java.io.File

fun main() = application {
    val assetsDir = listOf(
        File("app/src/main/assets"),
        File("../app/src/main/assets")
    ).firstOrNull { it.isDirectory } ?: File("app/src/main/assets")

    val env = DesktopDbEnvironment(assetsDir = assetsDir)

    Window(
        onCloseRequest = ::exitApplication,
        title = "Ksqlite Demo (Windows Desktop)",
        state = rememberWindowState(width = 960.dp, height = 820.dp)
    ) {
        MaterialTheme {
            DemoApp(env = env)
        }
    }
}
