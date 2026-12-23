plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.multiplatformLibrary)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

kotlin {
    jvmToolchain(22)

    androidLibrary {
        namespace = "com.unograce.ksqlite.shared"
        compileSdk = 37
        minSdk = 31
    }

    jvm()

    sourceSets {
        commonMain.dependencies {
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.material3)
            implementation(compose.ui)

            api("io.github.manriif.ksqlite:ksqlite-kapi:0.0.5")
            implementation(libs.ktor.client.core)
            implementation(libs.ktor.client.cio)
            implementation(libs.androidx.room.runtime)
            implementation(libs.androidx.sqlite)

            implementation("at.yawk.lz4:lz4-java:1.8.1")
            implementation("org.tukaani:xz:1.13")
        }

        androidMain.dependencies {
            implementation("com.github.luben:zstd-jni:1.6.0-2@aar")
        }

        jvmMain.dependencies {
            implementation("com.github.luben:zstd-jni:1.6.0-2")
        }

        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.junit)
        }
    }
}

dependencies {
    add("kspAndroid", libs.androidx.room.compiler)
    add("kspJvm", libs.androidx.room.compiler)
}
