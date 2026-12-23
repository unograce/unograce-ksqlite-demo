# Northwind (`Northwind.db`) Benchmark

- **Generated**: 2026-12-22T18:59:55.6411279+09:00
- **Platform**: Windows/JVM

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

