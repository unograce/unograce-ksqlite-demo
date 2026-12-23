# Northwind Full (`Northwind Full.db`) Benchmark

- **Generated**: 2026-12-22T19:01:17.3568107+09:00
- **Platform**: Windows/JVM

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

