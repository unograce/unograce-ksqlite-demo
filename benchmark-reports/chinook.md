# Chinook (`Chinook.sql`) Benchmark

- **Generated**: 2026-12-22T18:59:51.1747996+09:00
- **Platform**: Windows/JVM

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

