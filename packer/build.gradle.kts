plugins {
    alias(libs.plugins.kotlin.jvm)
    application
}

kotlin {
    jvmToolchain(22)
}

sourceSets.main {
    kotlin.srcDir("../app/src/main/kotlin/com/unograce/ksqlite/pageCodecs")
}

application {
    mainClass.set("com.unograce.ksqlite.packer.MainKt")
    applicationDefaultJvmArgs = listOf("--enable-native-access=ALL-UNNAMED")
}

dependencies {
    implementation("io.github.manriif.ksqlite:ksqlite-kapi:0.0.5")
    implementation("com.github.luben:zstd-jni:1.5.6-9")
    implementation("org.lz4:lz4-java:1.8.0")
    implementation("com.aayushatharva.brotli4j:brotli4j:1.16.0")
    runtimeOnly("com.aayushatharva.brotli4j:native-windows-x86_64:1.16.0")
    implementation("org.brotli:dec:0.1.2")
    implementation("org.tukaani:xz:1.10")
}
