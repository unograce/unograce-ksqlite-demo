# Ksqlite KMP Benchmark Report

- **Generated**: 2026-12-22T18:59:45.7304831+09:00
- **Platform**: Windows/JVM
- **Assets**: `Chinook.sql`, `Northwind.db`, `Northwind Full.db`
- **KMP Crypto Algorithms**: `AES-256 GCM`, `AES-128 GCM`, `AES-256 CBC`, `AES-128 CBC`, `AES-256 CTR`, `ChaCha20-Poly1305`

## Chinook (`Chinook.sql`)

- **Plain size**: 224.0 KB | **Inner total rows**: 2453 | **Largest table (`SELECT *` target)**: `PlaylistTrack` (1489 rows)

| Mode | Codec | Dict | Encryption | Size | Saved | Outer PageSz / Pages | Dict | Prep (ms) | Stats Local (ms) | Stats Decomp | Stats Remote (ms) | Stats HTTP (Ranges) | Scan Local (ms) | Scan Decomp | Scan Remote (ms) | Scan HTTP (Ranges) | Status |
|---|---|---:|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---|
| Plain | - | No | None | 224.0 KB | 0.0% | 4096 / 0 | - | 1 | 440 | 0 | 413 | 3 (3) | 11 | 0 | 21 | 2 (2) | OK |
| Compression Only | Deflate | No | None | 192.0 KB | 14.3% | 4096 / 56 | - | 7 | 72 | 20 | 73 | 2 (2) | 11 | 8 | 21 | 2 (2) | OK |
| Compression Only | Deflate | Yes | None | 208.0 KB | 7.1% | 4096 / 56 | 32.0 KB | 3 | 26 | 20 | 31 | 2 (2) | 9 | 8 | 16 | 2 (2) | OK |
| Compression Only | LZ4 | No | None | 224.0 KB | 0.0% | 4096 / 56 | - | 2 | 83 | 20 | 31 | 3 (3) | 8 | 8 | 15 | 2 (2) | OK |
| Compression Only | XZ | No | None | 176.0 KB | 21.4% | 4096 / 56 | - | 2 | 34 | 20 | 32 | 2 (2) | 11 | 8 | 17 | 2 (2) | OK |
| Compression Only | XZ | Yes | None | 208.0 KB | 7.1% | 4096 / 56 | 32.0 KB | 1 | 22 | 20 | 24 | 2 (2) | 10 | 8 | 17 | 2 (2) | OK |
| Compression Only | Zstd | No | None | 192.0 KB | 14.3% | 4096 / 56 | - | 1 | 137 | 20 | 20 | 2 (2) | 9 | 8 | 13 | 2 (2) | OK |
| Compression Only | Zstd | Yes | None | 192.0 KB | 14.3% | 4096 / 56 | 32.0 KB | 2 | 26 | 20 | 25 | 2 (2) | 11 | 8 | 15 | 2 (2) | OK |
| Encryption Only (C) | - | No | ChaCha20 (C) | 224.0 KB | 0.0% | 4096 / 0 | - | 1 | 58 | 0 | 68 | 3 (3) | 38 | 0 | 46 | 2 (2) | OK |
| Encryption Only (C) | - | No | AES-256 CBC (C) | 224.0 KB | 0.0% | 4096 / 0 | - | 3 | 10 | 0 | 41 | 3 (3) | 5 | 0 | 15 | 2 (2) | OK |
| Encryption Only (C) | - | No | AES-128 CBC (C) | 224.0 KB | 0.0% | 4096 / 0 | - | 1 | 10 | 0 | 44 | 3 (3) | 4 | 0 | 12 | 2 (2) | OK |
| Encryption Only (C) | - | No | SQLCipher (C) | 224.0 KB | 0.0% | 4096 / 0 | - | 3 | 152 | 0 | 180 | 3 (3) | 149 | 0 | 156 | 2 (2) | OK |
| Encryption Only (C) | - | No | Ascon-128 (C) | 224.0 KB | 0.0% | 4096 / 0 | - | 1 | 33 | 0 | 65 | 3 (3) | 26 | 0 | 35 | 2 (2) | OK |
| Encryption Only (C) | - | No | AEGIS (C) | 224.0 KB | 0.0% | 4096 / 0 | - | 1 | 41 | 0 | 79 | 3 (3) | 36 | 0 | 45 | 2 (2) | OK |
| Compressed + Encrypted (C) | Zstd | Yes | ChaCha20 (C) | 192.0 KB | 14.3% | 4096 / 56 | 32.0 KB | 2 | 56 | 20 | 59 | 2 (2) | 45 | 8 | 47 | 2 (2) | OK |
| Compressed + Encrypted (C) | Zstd | Yes | AES-256 CBC (C) | 192.0 KB | 14.3% | 4096 / 56 | 32.0 KB | 1 | 20 | 20 | 24 | 2 (2) | 8 | 8 | 14 | 2 (2) | OK |
| Compressed + Encrypted (C) | Zstd | Yes | AES-128 CBC (C) | 192.0 KB | 14.3% | 4096 / 56 | 32.0 KB | 1 | 18 | 20 | 20 | 2 (2) | 8 | 8 | 14 | 2 (2) | OK |
| Compressed + Encrypted (C) | Zstd | Yes | SQLCipher (C) | 192.0 KB | 14.3% | 4096 / 56 | 32.0 KB | 2 | 164 | 20 | 166 | 2 (2) | 150 | 8 | 160 | 2 (2) | OK |
| Compressed + Encrypted (C) | Zstd | Yes | Ascon-128 (C) | 192.0 KB | 14.3% | 4096 / 56 | 32.0 KB | 1 | 42 | 20 | 45 | 2 (2) | 31 | 8 | 36 | 2 (2) | OK |
| Compressed + Encrypted (C) | Zstd | Yes | AEGIS (C) | 192.0 KB | 14.3% | 4096 / 56 | 32.0 KB | 1 | 53 | 20 | 62 | 2 (2) | 48 | 8 | 82 | 2 (2) | OK |
| Compressed + KMP Payload | Zstd | Yes | AES-256 GCM (KMP Payload) | 192.0 KB | 14.3% | 4096 / 56 | 32.0 KB | 1 | 46 | 20 | 24 | 2 (2) | 13 | 8 | 18 | 2 (2) | OK |
| Compressed + KMP Payload | Zstd | Yes | AES-128 GCM (KMP Payload) | 192.0 KB | 14.3% | 4096 / 56 | 32.0 KB | 1 | 22 | 20 | 20 | 2 (2) | 9 | 8 | 11 | 2 (2) | OK |
| Compressed + KMP Payload | Zstd | Yes | AES-256 CBC (KMP Payload) | 192.0 KB | 14.3% | 4096 / 56 | 32.0 KB | 2 | 20 | 20 | 19 | 2 (2) | 10 | 8 | 13 | 2 (2) | OK |
| Compressed + KMP Payload | Zstd | Yes | AES-128 CBC (KMP Payload) | 192.0 KB | 14.3% | 4096 / 56 | 32.0 KB | 2 | 21 | 20 | 20 | 2 (2) | 11 | 8 | 17 | 2 (2) | OK |
| Compressed + KMP Payload | Zstd | Yes | AES-256 CTR (KMP Payload) | 192.0 KB | 14.3% | 4096 / 56 | 32.0 KB | 3 | 17 | 20 | 18 | 2 (2) | 9 | 8 | 12 | 2 (2) | OK |
| Compressed + KMP Payload | Zstd | Yes | ChaCha20-Poly1305 (KMP Payload) | 192.0 KB | 14.3% | 4096 / 56 | 32.0 KB | 2 | 25 | 20 | 23 | 2 (2) | 8 | 8 | 15 | 2 (2) | OK |
| Compressed + KMP Outer VFS | Zstd | Yes | AES-256 GCM (KMP Outer VFS) | 192.4 KB | 14.1% | 4096 / 56 | 32.0 KB | 3 | 15 | 20 | 36 | 2 (2) | 8 | 8 | 20 | 2 (2) | OK |
| Compressed + KMP Outer VFS | Zstd | Yes | AES-128 GCM (KMP Outer VFS) | 192.4 KB | 14.1% | 4096 / 56 | 32.0 KB | 2 | 12 | 20 | 26 | 2 (2) | 7 | 8 | 16 | 2 (2) | OK |
| Compressed + KMP Outer VFS | Zstd | Yes | AES-256 CBC (KMP Outer VFS) | 192.4 KB | 14.1% | 4096 / 56 | 32.0 KB | 1 | 10 | 20 | 22 | 2 (2) | 4 | 8 | 13 | 2 (2) | OK |
| Compressed + KMP Outer VFS | Zstd | Yes | AES-128 CBC (KMP Outer VFS) | 192.4 KB | 14.1% | 4096 / 56 | 32.0 KB | 1 | 8 | 20 | 18 | 2 (2) | 5 | 8 | 16 | 2 (2) | OK |
| Compressed + KMP Outer VFS | Zstd | Yes | AES-256 CTR (KMP Outer VFS) | 192.2 KB | 14.2% | 4096 / 56 | 32.0 KB | 2 | 10 | 20 | 23 | 2 (2) | 5 | 8 | 13 | 2 (2) | OK |
| Compressed + KMP Outer VFS | Zstd | Yes | ChaCha20-Poly1305 (KMP Outer VFS) | 192.4 KB | 14.1% | 4096 / 56 | 32.0 KB | 1 | 15 | 20 | 25 | 2 (2) | 5 | 8 | 13 | 2 (2) | OK |

## Northwind (`Northwind.db`)

- **Plain size**: 308.0 KB | **Inner total rows**: 3310 | **Largest table (`SELECT *` target)**: `Order Details` (2155 rows)

| Mode | Codec | Dict | Encryption | Size | Saved | Outer PageSz / Pages | Dict | Prep (ms) | Stats Local (ms) | Stats Decomp | Stats Remote (ms) | Stats HTTP (Ranges) | Scan Local (ms) | Scan Decomp | Scan Remote (ms) | Scan HTTP (Ranges) | Status |
|---|---|---:|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---|
| Plain | - | No | None | 308.0 KB | 0.0% | 4096 / 0 | - | 1 | 18 | 0 | 33 | 5 (5) | 4 | 0 | 14 | 3 (3) | OK |
| Compression Only | Deflate | No | None | 224.0 KB | 27.3% | 4096 / 77 | - | 1 | 25 | 55 | 30 | 3 (3) | 11 | 19 | 24 | 3 (3) | OK |
| Compression Only | Deflate | Yes | None | 224.0 KB | 27.3% | 4096 / 77 | 32.0 KB | 2 | 31 | 55 | 21 | 3 (3) | 12 | 19 | 15 | 3 (3) | OK |
| Compression Only | LZ4 | No | None | 256.0 KB | 16.9% | 4096 / 77 | - | 1 | 27 | 55 | 95 | 3 (3) | 18 | 19 | 21 | 3 (3) | OK |
| Compression Only | XZ | No | None | 208.0 KB | 32.5% | 4096 / 77 | - | 1 | 41 | 55 | 34 | 3 (3) | 16 | 19 | 22 | 3 (3) | OK |
| Compression Only | XZ | Yes | None | 240.0 KB | 22.1% | 4096 / 77 | 32.0 KB | 1 | 32 | 55 | 29 | 3 (3) | 15 | 19 | 19 | 3 (3) | OK |
| Compression Only | Zstd | No | None | 208.0 KB | 32.5% | 4096 / 77 | - | 2 | 27 | 55 | 20 | 3 (3) | 11 | 19 | 13 | 3 (3) | OK |
| Compression Only | Zstd | Yes | None | 192.0 KB | 37.7% | 4096 / 77 | 32.0 KB | 2 | 26 | 55 | 16 | 2 (2) | 11 | 19 | 13 | 2 (2) | OK |
| Encryption Only (C) | - | No | ChaCha20 (C) | 308.0 KB | 0.0% | 4096 / 0 | - | 2 | 42 | 0 | 59 | 5 (5) | 36 | 0 | 47 | 3 (3) | OK |
| Encryption Only (C) | - | No | AES-256 CBC (C) | 308.0 KB | 0.0% | 4096 / 0 | - | 1 | 11 | 0 | 36 | 5 (5) | 7 | 0 | 16 | 3 (3) | OK |
| Encryption Only (C) | - | No | AES-128 CBC (C) | 308.0 KB | 0.0% | 4096 / 0 | - | 1 | 9 | 0 | 26 | 5 (5) | 5 | 0 | 15 | 3 (3) | OK |
| Encryption Only (C) | - | No | SQLCipher (C) | 316.0 KB | -2.6% | 4096 / 0 | - | 1 | 155 | 0 | 179 | 4 (4) | 148 | 0 | 156 | 3 (3) | OK |
| Encryption Only (C) | - | No | Ascon-128 (C) | 308.0 KB | 0.0% | 4096 / 0 | - | 1 | 35 | 0 | 49 | 5 (5) | 27 | 0 | 38 | 3 (3) | OK |
| Encryption Only (C) | - | No | AEGIS (C) | 316.0 KB | -2.6% | 4096 / 0 | - | 2 | 42 | 0 | 55 | 4 (4) | 35 | 0 | 45 | 3 (3) | OK |
| Compressed + Encrypted (C) | Zstd | Yes | ChaCha20 (C) | 192.0 KB | 37.7% | 4096 / 77 | 32.0 KB | 1 | 66 | 55 | 62 | 2 (2) | 51 | 19 | 67 | 2 (2) | OK |
| Compressed + Encrypted (C) | Zstd | Yes | AES-256 CBC (C) | 192.0 KB | 37.7% | 4096 / 77 | 32.0 KB | 2 | 31 | 55 | 21 | 2 (2) | 14 | 19 | 15 | 2 (2) | OK |
| Compressed + Encrypted (C) | Zstd | Yes | AES-128 CBC (C) | 192.0 KB | 37.7% | 4096 / 77 | 32.0 KB | 1 | 29 | 55 | 18 | 2 (2) | 18 | 19 | 13 | 2 (2) | OK |
| Compressed + Encrypted (C) | Zstd | Yes | SQLCipher (C) | 192.0 KB | 37.7% | 4096 / 77 | 32.0 KB | 2 | 177 | 55 | 164 | 2 (2) | 155 | 19 | 156 | 2 (2) | OK |
| Compressed + Encrypted (C) | Zstd | Yes | Ascon-128 (C) | 192.0 KB | 37.7% | 4096 / 77 | 32.0 KB | 2 | 56 | 55 | 46 | 2 (2) | 37 | 19 | 36 | 2 (2) | OK |
| Compressed + Encrypted (C) | Zstd | Yes | AEGIS (C) | 192.0 KB | 37.7% | 4096 / 77 | 32.0 KB | 1 | 59 | 55 | 52 | 2 (2) | 43 | 19 | 43 | 2 (2) | OK |
| Compressed + KMP Payload | Zstd | Yes | AES-256 GCM (KMP Payload) | 192.0 KB | 37.7% | 4096 / 77 | 32.0 KB | 1 | 28 | 55 | 20 | 2 (2) | 13 | 19 | 12 | 2 (2) | OK |
| Compressed + KMP Payload | Zstd | Yes | AES-128 GCM (KMP Payload) | 192.0 KB | 37.7% | 4096 / 77 | 32.0 KB | 2 | 29 | 55 | 19 | 2 (2) | 14 | 19 | 13 | 2 (2) | OK |
| Compressed + KMP Payload | Zstd | Yes | AES-256 CBC (KMP Payload) | 192.0 KB | 37.7% | 4096 / 77 | 32.0 KB | 1 | 28 | 55 | 18 | 2 (2) | 13 | 19 | 12 | 2 (2) | OK |
| Compressed + KMP Payload | Zstd | Yes | AES-128 CBC (KMP Payload) | 192.0 KB | 37.7% | 4096 / 77 | 32.0 KB | 1 | 32 | 55 | 21 | 2 (2) | 13 | 19 | 27 | 2 (2) | OK |
| Compressed + KMP Payload | Zstd | Yes | AES-256 CTR (KMP Payload) | 192.0 KB | 37.7% | 4096 / 77 | 32.0 KB | 1 | 30 | 55 | 18 | 2 (2) | 12 | 19 | 14 | 2 (2) | OK |
| Compressed + KMP Payload | Zstd | Yes | ChaCha20-Poly1305 (KMP Payload) | 192.0 KB | 37.7% | 4096 / 77 | 32.0 KB | 2 | 32 | 55 | 21 | 2 (2) | 14 | 19 | 14 | 2 (2) | OK |
| Compressed + KMP Outer VFS | Zstd | Yes | AES-256 GCM (KMP Outer VFS) | 192.4 KB | 37.5% | 4096 / 77 | 32.0 KB | 1 | 9 | 55 | 23 | 3 (3) | 9 | 19 | 19 | 3 (3) | OK |
| Compressed + KMP Outer VFS | Zstd | Yes | AES-128 GCM (KMP Outer VFS) | 192.4 KB | 37.5% | 4096 / 77 | 32.0 KB | 2 | 10 | 55 | 23 | 3 (3) | 7 | 19 | 19 | 3 (3) | OK |
| Compressed + KMP Outer VFS | Zstd | Yes | AES-256 CBC (KMP Outer VFS) | 192.4 KB | 37.5% | 4096 / 77 | 32.0 KB | 1 | 6 | 55 | 21 | 3 (3) | 5 | 19 | 14 | 3 (3) | OK |
| Compressed + KMP Outer VFS | Zstd | Yes | AES-128 CBC (KMP Outer VFS) | 192.4 KB | 37.5% | 4096 / 77 | 32.0 KB | 1 | 11 | 55 | 20 | 3 (3) | 5 | 19 | 14 | 3 (3) | OK |
| Compressed + KMP Outer VFS | Zstd | Yes | AES-256 CTR (KMP Outer VFS) | 192.2 KB | 37.6% | 4096 / 77 | 32.0 KB | 2 | 8 | 55 | 20 | 3 (3) | 6 | 19 | 16 | 3 (3) | OK |
| Compressed + KMP Outer VFS | Zstd | Yes | ChaCha20-Poly1305 (KMP Outer VFS) | 192.4 KB | 37.5% | 4096 / 77 | 32.0 KB | 3 | 19 | 55 | 42 | 3 (3) | 10 | 19 | 42 | 3 (3) | OK |

## Northwind Full (`Northwind Full.db`)

- **Plain size**: 23.56 MB | **Inner total rows**: 625890 | **Largest table (`SELECT *` target)**: `Order Details` (609283 rows)

| Mode | Codec | Dict | Encryption | Size | Saved | Outer PageSz / Pages | Dict | Prep (ms) | Stats Local (ms) | Stats Decomp | Stats Remote (ms) | Stats HTTP (Ranges) | Scan Local (ms) | Scan Decomp | Scan Remote (ms) | Scan HTTP (Ranges) | Status |
|---|---|---:|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---|
| Plain | - | No | None | 23.56 MB | 0.0% | 4096 / 0 | - | 1 | 37 | 0 | 666 | 102 (102) | 206 | 0 | 416 | 64 (64) | OK |
| Compression Only | Deflate | No | None | 12.11 MB | 48.6% | 4096 / 6031 | - | 2 | 979 | 2963 | 737 | 224 (224) | 1057 | 3022 | 803 | 169 (169) | OK |
| Compression Only | Deflate | Yes | None | 10.92 MB | 53.6% | 4096 / 6031 | 32.0 KB | 3 | 1051 | 2963 | 672 | 201 (201) | 1188 | 3022 | 652 | 152 (152) | OK |
| Compression Only | LZ4 | No | None | 16.03 MB | 32.0% | 4096 / 6031 | - | 2 | 846 | 2963 | 849 | 296 (296) | 1086 | 3022 | 695 | 224 (224) | OK |
| Compression Only | XZ | No | None | 10.11 MB | 57.1% | 4096 / 6031 | - | 2 | 1315 | 2963 | 941 | 187 (187) | 1644 | 3022 | 975 | 137 (137) | OK |
| Compression Only | XZ | Yes | None | 10.08 MB | 57.2% | 4096 / 6031 | 32.0 KB | 1 | 1313 | 2963 | 922 | 186 (186) | 2303 | 3022 | 1169 | 135 (135) | OK |
| Compression Only | Zstd | No | None | 10.97 MB | 53.4% | 4096 / 6031 | - | 2 | 1393 | 2963 | 2790 | 204 (204) | 1259 | 3022 | 736 | 150 (150) | OK |
| Compression Only | Zstd | Yes | None | 8.77 MB | 62.8% | 4096 / 6031 | 32.0 KB | 2 | 884 | 2963 | 220 | 43 (43) | 1276 | 3022 | 528 | 122 (122) | OK |
| Encryption Only (C) | - | No | ChaCha20 (C) | 22.41 MB | 4.9% | 4096 / 0 | - | 1 | 94 | 0 | 208 | 34 (34) | 272 | 0 | 366 | 45 (45) | OK |
| Encryption Only (C) | - | No | AES-256 CBC (C) | 23.56 MB | 0.0% | 4096 / 0 | - | 2 | 42 | 0 | 344 | 102 (102) | 214 | 0 | 369 | 64 (64) | OK |
| Encryption Only (C) | - | No | AES-128 CBC (C) | 23.56 MB | 0.0% | 4096 / 0 | - | 1 | 42 | 0 | 805 | 102 (102) | 237 | 0 | 592 | 64 (64) | OK |
| Encryption Only (C) | - | No | SQLCipher (C) | 22.68 MB | 3.7% | 4096 / 0 | - | 2 | 425 | 0 | 807 | 35 (35) | 394 | 0 | 882 | 45 (45) | OK |
| Encryption Only (C) | - | No | Ascon-128 (C) | 22.41 MB | 4.9% | 4096 / 0 | - | 1 | 88 | 0 | 286 | 34 (34) | 276 | 0 | 493 | 45 (45) | OK |
| Encryption Only (C) | - | No | AEGIS (C) | 22.60 MB | 4.1% | 4096 / 0 | - | 2 | 77 | 0 | 187 | 35 (35) | 239 | 0 | 326 | 45 (45) | OK |
| Compressed + Encrypted (C) | Zstd | Yes | ChaCha20 (C) | 8.78 MB | 62.7% | 4096 / 6031 | 32.0 KB | 1 | 1123 | 2963 | 428 | 43 (43) | 1361 | 3022 | 722 | 122 (122) | OK |
| Compressed + Encrypted (C) | Zstd | Yes | AES-256 CBC (C) | 8.77 MB | 62.8% | 4096 / 6031 | 32.0 KB | 1 | 957 | 2963 | 263 | 43 (43) | 1089 | 3022 | 592 | 122 (122) | OK |
| Compressed + Encrypted (C) | Zstd | Yes | AES-128 CBC (C) | 8.77 MB | 62.8% | 4096 / 6031 | 32.0 KB | 1 | 930 | 2963 | 239 | 43 (43) | 1114 | 3022 | 551 | 122 (122) | OK |
| Compressed + Encrypted (C) | Zstd | Yes | SQLCipher (C) | 8.81 MB | 62.6% | 4096 / 6031 | 32.0 KB | 0 | 1273 | 2963 | 559 | 42 (42) | 1390 | 3022 | 867 | 123 (123) | OK |
| Compressed + Encrypted (C) | Zstd | Yes | Ascon-128 (C) | 8.78 MB | 62.7% | 4096 / 6031 | 32.0 KB | 1 | 1107 | 2963 | 435 | 43 (43) | 1308 | 3022 | 730 | 122 (122) | OK |
| Compressed + Encrypted (C) | Zstd | Yes | AEGIS (C) | 8.81 MB | 62.6% | 4096 / 6031 | 32.0 KB | 1 | 936 | 2963 | 249 | 42 (42) | 1120 | 3022 | 554 | 123 (123) | OK |
| Compressed + KMP Payload | Zstd | Yes | AES-256 GCM (KMP Payload) | 8.92 MB | 62.1% | 4096 / 6031 | 32.0 KB | 2 | 941 | 2963 | 215 | 43 (43) | 1116 | 3022 | 517 | 123 (123) | OK |
| Compressed + KMP Payload | Zstd | Yes | AES-128 GCM (KMP Payload) | 8.92 MB | 62.1% | 4096 / 6031 | 32.0 KB | 1 | 885 | 2963 | 196 | 43 (43) | 1139 | 3022 | 524 | 123 (123) | OK |
| Compressed + KMP Payload | Zstd | Yes | AES-256 CBC (KMP Payload) | 8.91 MB | 62.2% | 4096 / 6031 | 32.0 KB | 0 | 890 | 2963 | 455 | 154 (154) | 1107 | 3022 | 501 | 123 (123) | OK |
| Compressed + KMP Payload | Zstd | Yes | AES-128 CBC (KMP Payload) | 8.91 MB | 62.2% | 4096 / 6031 | 32.0 KB | 1 | 853 | 2963 | 441 | 154 (154) | 1077 | 3022 | 495 | 123 (123) | OK |
| Compressed + KMP Payload | Zstd | Yes | AES-256 CTR (KMP Payload) | 8.88 MB | 62.3% | 4096 / 6031 | 32.0 KB | 1 | 880 | 2963 | 220 | 42 (42) | 1055 | 3022 | 512 | 124 (124) | OK |
| Compressed + KMP Payload | Zstd | Yes | ChaCha20-Poly1305 (KMP Payload) | 8.92 MB | 62.1% | 4096 / 6031 | 32.0 KB | 1 | 928 | 2963 | 202 | 43 (43) | 1133 | 3022 | 552 | 123 (123) | OK |
| Compressed + KMP Outer VFS | Zstd | Yes | AES-256 GCM (KMP Outer VFS) | 8.78 MB | 62.7% | 4096 / 6031 | 32.0 KB | 1 | 89 | 2963 | 188 | 34 (34) | 255 | 3022 | 339 | 33 (33) | OK |
| Compressed + KMP Outer VFS | Zstd | Yes | AES-128 GCM (KMP Outer VFS) | 8.78 MB | 62.7% | 4096 / 6031 | 32.0 KB | 2 | 83 | 2963 | 180 | 34 (34) | 243 | 3022 | 320 | 33 (33) | OK |
| Compressed + KMP Outer VFS | Zstd | Yes | AES-256 CBC (KMP Outer VFS) | 8.78 MB | 62.7% | 4096 / 6031 | 32.0 KB | 2 | 83 | 2963 | 173 | 34 (34) | 241 | 3022 | 308 | 33 (33) | OK |
| Compressed + KMP Outer VFS | Zstd | Yes | AES-128 CBC (KMP Outer VFS) | 8.78 MB | 62.7% | 4096 / 6031 | 32.0 KB | 2 | 101 | 2963 | 169 | 34 (34) | 238 | 3022 | 313 | 33 (33) | OK |
| Compressed + KMP Outer VFS | Zstd | Yes | AES-256 CTR (KMP Outer VFS) | 8.77 MB | 62.8% | 4096 / 6031 | 32.0 KB | 2 | 87 | 2963 | 169 | 34 (34) | 264 | 3022 | 313 | 33 (33) | OK |
| Compressed + KMP Outer VFS | Zstd | Yes | ChaCha20-Poly1305 (KMP Outer VFS) | 8.78 MB | 62.7% | 4096 / 6031 | 32.0 KB | 1 | 122 | 2963 | 219 | 34 (34) | 259 | 3022 | 329 | 33 (33) | OK |

