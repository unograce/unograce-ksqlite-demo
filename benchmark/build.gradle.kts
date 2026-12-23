plugins {
    id("org.jetbrains.kotlin.jvm")
    application
}

kotlin {
    jvmToolchain(22)
}

dependencies {
    implementation(project(":shared"))
}

application {
    mainClass.set("com.unograce.ksqlite.benchmark.MainKt")
    applicationDefaultJvmArgs = listOf("--enable-native-access=ALL-UNNAMED")
}
