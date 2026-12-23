# Uno Grace KSqlite Demo

Android demo and benchmark application showcasing [ksqlite](https://github.com/manriif/ksqlite) with a stacked read-only VFS architecture:

```
Room (KsqliteReadOnlyRoomDriver)
  └── CompressedPageVfs (page-table decompression + optional dictionary + LRU cache)
        └── SQLite3MultipleCiphers (ChaCha20 encryption)
              └── RemoteRangeVfs / Local File VFS
                    └── SparseMirrorRemoteRangeClient (progressive .sparse + .mask disk cache)
                          └── OkRemoteRangeClient / LocalRangeHttpServer (HTTP Range & multipart/byteranges)
```

## Features

- **Asset DB Discovery & Prep Modes**: Scans `app/src/main/assets` for `*.db` and `*.sql` files (`Chinook`, `Northwind`, etc.) and prepares any selected DB on demand in **Plain**, **Compression Only**, **Encryption Only**, or **Compressed + Encrypted** mode.
- **Generic Schema Browser (`sqlite_master` Room Model)**: For unknown databases like `Northwind.db`, `GenericSchemaRoomDatabase` discovers tables via `sqlite_master` and browses any table in the horizontally scrollable grid; for `Chinook`, keeps the typed `ChinookRoomDatabase`, JOIN queries, `meta_Track`, and multipart `IN (...)` tests.
- **Codec & Dictionary Comparison**: Switch between `Default`, `Deflate`, `LZ4`, `XZ`, and `Zstd` (with/without dictionary) and compare container size, page count, dictionary size, query latency, and decompression counts.
- **Local & Remote HTTP Range Modes**:
  - **Local**: Reads directly from app-private files.
  - **Remote**: Streams over `LocalRangeHttpServer` (or a custom HTTPS URL) with configurable chunk sizes, network throttling profiles, and a persistent page-level sparse mirror cache (`SparseMirrorRemoteRangeClient`).
- **Multipart `IN (...)` & `meta_Track` Inspection**: Dedicated screens to inspect the `meta_Track` B-tree offset index and test batched `multipart/byteranges` prefetching (up to 500 ranges per HTTP request).
- **Table & JOIN Grid Browser**: Browse all 11 Chinook tables and Northwind-style analytical JOIN queries in a horizontally scrollable table grid with configurable page sizes (`60`–`1250` rows) and clipboard export.

## Modules

- `:shared` — Kotlin Multiplatform shared library (Compose Multiplatform UI, VFS stack, codecs, `EncryptingVfs`, Ktor HTTP range client/server, Room).
- `:app` — Android Jetpack Compose demo app (`com.unograce.ksqlite`).
- `:desktopApp` — Windows / JVM Compose Desktop demo app (`com.unograce.ksqlite.desktop.MainKt`).
- `:packer` — Local JVM offline database packing CLI (`com.unograce.ksqlite.packer.PackerMainKt`).
- `:benchmark` — Local JVM benchmark runner (`com.unograce.ksqlite.benchmark.MainKt`).
- Linked composite build: `../ksqlite` (`includeBuild("../ksqlite")` in `settings.gradle.kts`).

## Build & Test

From `ksqlite-demo`:

```powershell
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest
```

### Windows Desktop App (`:desktopApp`)

Run directly with Gradle (JDK 22):

```powershell
.\gradlew.bat :desktopApp:run
```

Or build a standalone distribution and launch it from `ksqlite-demo` (so `app/src/main/assets` resolves from the current working directory):

```powershell
.\gradlew.bat :desktopApp:installDist
.\desktopApp\build\install\desktopApp\bin\desktopApp.bat
```

## Credits & Open-Source Dependencies

- **[ksqlite](https://github.com/manriif/ksqlite)** — Kotlin Multiplatform SQLite bindings, VFS trampolines, and SQLite3MultipleCiphers integration.
- **[Chinook Database](https://github.com/cwoodruff/ChinookDatabase)** (originally [lerocha/chinook-database](https://github.com/lerocha/chinook-database)) — Sample relational dataset used in `app/src/main/assets/Chinook.sql`.
- **[Northwind SQLite3](https://github.com/jpwhite3/northwind-SQLite3)** — Sample Northwind SQLite database used in `app/src/main/assets/Northwind.db`.
- **[SQLite3MultipleCiphers](https://github.com/utelle/SQLite3MultipleCiphers)** — ChaCha20 encryption (bundled via `ksqlite`).
- **[zstd-jni](https://github.com/luben/zstd-jni)** — Zstandard JNI bindings & dictionary training.
- **[lz4-java](https://github.com/yawkat/lz4-java)** — LZ4 compression for Java/Android.
- **[XZ for Java](https://tukaani.org/xz/java.html)** (`org.tukaani:xz`) — LZMA2/XZ compression with preset & dictionary support.
- **[Brotli4j](https://github.com/hyperxpro/Brotli4j)** & **[Brotli](https://github.com/google/brotli)** (`org.brotli:dec`) — Brotli compression/decompression.
- **[OkHttp](https://square.github.io/okhttp/)** — HTTP/HTTPS Range & `multipart/byteranges` client.
- **[AndroidX Room](https://developer.android.com/jetpack/androidx/releases/room)** & **Jetpack Compose** — Typed DAO queries and UI.
