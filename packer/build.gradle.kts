plugins {
    id("org.jetbrains.kotlin.jvm")
    application
}

kotlin {
    jvmToolchain(22)
}

sourceSets {
    main {
        kotlin.srcDir("../shared/src/commonMain/kotlin/com/unograce/ksqlite/pageCodecs")
    }
}

dependencies {
    implementation("io.github.manriif.ksqlite:ksqlite-kapi:0.0.5")
    implementation("com.github.luben:zstd-jni:1.5.7-7")
    implementation("org.lz4:lz4-java:1.8.0")
    implementation("org.tukaani:xz:1.10")
}

application {
    mainClass.set("com.unograce.ksqlite.packer.PackerMainKt")
    applicationDefaultJvmArgs = listOf("--enable-native-access=ALL-UNNAMED")
}
