plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.compose)
    application
}

kotlin {
    jvmToolchain(22)
}

application {
    mainClass.set("com.unograce.ksqlite.desktop.MainKt")
    applicationDefaultJvmArgs = listOf("--enable-native-access=ALL-UNNAMED")
}

dependencies {
    implementation(project(":shared"))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
}

tasks.named<CreateStartScripts>("startScripts") {
    doLast {
        val text = windowsScript.readText()
        windowsScript.writeText(
            text.replace(
                Regex("(?m)^set CLASSPATH=.*$"),
                "set CLASSPATH=%APP_HOME%\\\\lib\\\\*"
            )
        )
    }
}
