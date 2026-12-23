# Benchmark Findings & Architecture Decision

Related reports in this folder:
- [chinook.md](chinook.md) / [chinook.csv](chinook.csv)
- [northwind.md](northwind.md) / [northwind.csv](northwind.csv)
- [northwind_full.md](northwind_full.md) / [northwind_full.csv](northwind_full.csv)
- [../benchmark-report.md](../benchmark-report.md)

---

## 1. Windows / JVM Benchmark Highlights (`Northwind Full.db`)

Baseline: `23.56 MB` plain SQLite (`625,890` total rows; largest table `Order Details` = `609,283` rows; `Zstd + Dictionary` = `6,031` outer `4096`-byte pages + `32.0 KB` dictionary).

| Mode | Codec | Encryption | Packed Size | Saved | Stats Local | Stats Remote (HTTP Req) | `SELECT *` Scan Local | `SELECT *` Scan Remote (HTTP Req) |
|---|---|---|---:|---:|---:|---:|---:|---:|
| Plain | - | None | 23.56 MB | 0.0% | 33 ms | 406 ms (102) | 199 ms | 430 ms (64) |
| Compression Only | Zstd (No Dict) | None | 10.97 MB | 53.4% | 876 ms | 564 ms (204) | 1013 ms | 598 ms (150) |
| Compression Only | Zstd + Dict | None | 8.77 MB | 62.8% | 844 ms | 200 ms (43) | 1032 ms | 521 ms (122) |
| C-Algorithm (`SQLite3MultipleCiphers`) | Zstd + Dict | ChaCha20 (C) | 8.78 MB | 62.7% | 1108 ms | 423 ms (43) | 1265 ms | 710 ms (122) |
| C-Algorithm (`SQLite3MultipleCiphers`) | Zstd + Dict | AES-256 CBC (C) | 8.77 MB | 62.8% | 899 ms | 272 ms (43) | 1073 ms | 577 ms (122) |
| KMP Payload (`EncryptingPageCodec`) | Zstd + Dict | AES-256 GCM | 8.92 MB | 62.1% | 870 ms | 201 ms (43) | 1059 ms | 501 ms (123) |
| **KMP Outer VFS (`KmpEncryptingVfs`)** | **Zstd + Dict** | **AES-256 GCM** | **8.78 MB** | **62.7%** | **87 ms** | **170 ms (34)** | **247 ms** | **310 ms (33)** |
| **KMP Outer VFS (`KmpEncryptingVfs`)** | **Zstd + Dict** | **ChaCha20-Poly1305** | **8.78 MB** | **62.7%** | **123 ms** | **202 ms (34)** | **254 ms** | **336 ms (33)** |

---

## 2. Android Emulator Measurements (Local Mode)

### `Chinook` (`224.0 KB` plain → `192.0–192.4 KB` packed, `2,453` rows, `20` decompressions)
- **C-Algorithm (`ChaCha20`)**: `220 ms`
- **C-Algorithm (`AES-256 CBC`)**: `65 ms`
- **KMP Outer VFS (`ChaCha20-Poly1305`)**: **`47 ms`** (**4.7× faster** than C ChaCha20)
- **KMP Outer VFS (`AES-256 CBC`)**: **`59 ms`**

### `Northwind Full` (`23.56 MB` plain → `8.77–8.78 MB` packed, `625,890` rows, `2,963` decompressions)
- **C-Algorithm (`ChaCha20`)**: `4667 ms`
- **C-Algorithm (`AES-256 CBC`)**: `1423 ms`
- **KMP Outer VFS (`ChaCha20-Poly1305`)**: **`601 ms`** (**7.7× faster** than C ChaCha20, **2.4× faster** than C AES-256 CBC)
- **KMP Outer VFS (`AES-256 CBC`)**: **`612 ms`** (**2.3× faster** than C AES-256 CBC)

---

## 3. Key Takeaways

1. **Dictionary compression matters at scale**:
   - On `23.56 MB` (`Northwind Full`), `Zstd + Dictionary` improves savings from `53.4%` (`10.97 MB`) to `62.8%` (`8.77 MB`) and reduces remote `Stats` HTTP requests from `204` down to `43` (`34` with `KMP Outer VFS`).
2. **`KMP Outer VFS` (`KmpEncryptingVfs`) beats both `KMP Payload` and `C-Algorithm`**:
   - **Faster locally**: `87 ms` / `247 ms` on Windows/JVM and `601–612 ms` on Android vs `1423–4667 ms` for `SQLite3MultipleCiphers` (`64`-block in-memory LRU cache avoids repeated OS VFS syscalls).
   - **Faster remotely with fewer HTTP requests**: With `openWithFirstChunk` + exponential sequential read-ahead (`maxReadAheadChunks = 8`), `KMP Outer VFS` completes `Northwind Full` `Stats Remote` in `170 ms` (`34` HTTP requests) and `Scan Remote` in `310 ms` (`33` HTTP requests).
   - **Smaller & more private than `KMP Payload`**: Adds 28 bytes (IV + tag) once per 16 KiB outer block rather than once per compressed inner page row (`8.78 MB` vs `8.92 MB`), and encrypts the entire outer file (SQLite header, schema, `dicts`, `meta`, and B-trees).
3. **Single DB Format in Cloudflare R2**:
   - Using `KMP Outer VFS` (`whyoleg/cryptography-kotlin` over plain SQLite + `CompressedPageVfs`) allows **1 single `.db` artifact** in Cloudflare R2 to work across Android, Windows/JVM, Apple (using OS `CommonCrypto`/`CryptoKit` without custom C cipher code), and Web (`SubtleCrypto`).
   - `KMP Payload` (`EncryptingPageCodec`) can be removed, and `C-Algorithm` (`SQLite3MultipleCiphers`) can also be dropped once `Northwind Full` is sanity-checked on a physical ARM64 phone.
