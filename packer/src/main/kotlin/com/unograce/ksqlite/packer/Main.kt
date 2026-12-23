@file:JvmName("PackerMainKt")

package com.unograce.ksqlite.packer

import com.github.luben.zstd.ZstdDictTrainer
import com.unograce.ksqlite.pageCodecs.DeflatePageCodec
import com.unograce.ksqlite.pageCodecs.LZ4PageCodec
import com.unograce.ksqlite.pageCodecs.XZPageCodec2
import com.unograce.ksqlite.pageCodecs.ZstdPageCodec2
import ksqlite.kapi.SQLite
import ksqlite.kapi.compress.CipherAlgorithm
import ksqlite.kapi.compress.CompressedPagePacker
import ksqlite.kapi.compress.CryptoRegistry
import ksqlite.kapi.compress.EncryptedContainerFormat
import ksqlite.kapi.compress.PageCodec
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import kotlin.system.exitProcess

fun main(args: Array<String>) {
    val opts = parseArgs(args)
    val inputPath = opts["input"]?.let(Path::of)
    val outputPath = opts["output"]?.let(Path::of)
    if (inputPath == null || outputPath == null) {
        System.err.println(
            "Usage: packer --input <source.db> --output <packed.db> " +
                "[--codec zstd|deflate|lz4|xz] [--page-size 4096] [--dict] [--dict-size 32768] " +
                "[--cipher aes_gcm_256|aes_cbc_256|chacha20_poly1305] [--key <passphrase>] [--plain]"
        )
        exitProcess(1)
    }

    val codecName = (opts["codec"] ?: "zstd").lowercase()
    val pageSize = opts["page-size"]?.toIntOrNull() ?: 4096
    val useDict = opts["dict"]?.toBooleanStrictOrNull() ?: false
    val dictSize = opts["dict-size"]?.toIntOrNull() ?: 32768
    val plain = opts["plain"]?.toBooleanStrictOrNull() ?: false
    val cipherName = (opts["cipher"] ?: "aes_gcm_256").lowercase()
    val passphrase = opts["key"] ?: "ksqlite-demo-key-2026"

    val codec: PageCodec = when (codecName) {
        "zstd" -> ZstdPageCodec2()
        "deflate" -> DeflatePageCodec()
        "lz4" -> LZ4PageCodec()
        "xz" -> XZPageCodec2()
        else -> error("Unsupported codec '$codecName'. Expected one of: zstd, deflate, lz4, xz")
    }

    val sourceBytes = Files.readAllBytes(inputPath)
    val dictionary: ByteArray? = if (useDict) {
        when (codecName) {
            "zstd" -> trainZstdDictionary(sourceBytes, pageSize, dictSize)
            "deflate", "lz4", "xz" -> samplePrefixDictionary(sourceBytes, pageSize, dictSize)
            else -> null
        }
    } else {
        null
    }

    val cipherAlgorithm: CipherAlgorithm? = if (plain) {
        null
    } else {
        CryptoRegistry.availableAlgorithms().firstOrNull {
            it.id.equals(cipherName, ignoreCase = true) ||
                it.name.equals(cipherName, ignoreCase = true)
        } ?: error(
            "Unsupported cipher '$cipherName'. Available: " +
                CryptoRegistry.availableAlgorithms().joinToString { it.id }
        )
    }

    outputPath.parent?.let { Files.createDirectories(it) }
    val tempOuter = Files.createTempFile("ksqlite-packer-", ".db")
    try {
        SQLite.initialize().use { sqlite ->
            sqlite.open(tempOuter.toAbsolutePath().toString()).use { outerDb ->
                CompressedPagePacker.pack(
                    sourceBytes = sourceBytes,
                    outerDb = outerDb,
                    pageSize = pageSize,
                    codec = codec,
                    dictionary = dictionary
                )
                outerDb.execute("VACUUM;")
            }
        }

        val outerBytes = Files.readAllBytes(tempOuter)
        val finalBytes = if (cipherAlgorithm != null) {
            val keyMaterial = MessageDigest.getInstance("SHA-256")
                .digest(passphrase.toByteArray(Charsets.UTF_8))
            val cipher = CryptoRegistry.createCipher(cipherAlgorithm, keyMaterial)
            EncryptedContainerFormat.encryptBytes(outerBytes, cipher)
        } else {
            outerBytes
        }

        Files.write(outputPath, finalBytes)
    } finally {
        Files.deleteIfExists(tempOuter)
    }

    val outSize = Files.size(outputPath)
    val pct = 100.0 * (sourceBytes.size - outSize) / sourceBytes.size
    val cipherLabel = cipherAlgorithm?.id ?: "plain"
    println(
        "Packed [${codecName}${if (dictionary != null) "+dict(${dictionary.size}B)" else ""}, cipher=$cipherLabel] " +
            "${sourceBytes.size} B -> $outSize B (${"%.1f".format(pct)}% smaller) => $outputPath"
    )
}

private fun trainZstdDictionary(sourceBytes: ByteArray, pageSize: Int, dictCapacity: Int): ByteArray {
    val totalPages = (sourceBytes.size + pageSize - 1) / pageSize
    val samplePages = sampleIndices(totalPages, maxSamples = 250)
    val sampleBytesTotal = samplePages.sumOf { idx ->
        val start = idx * pageSize
        minOf(pageSize, sourceBytes.size - start)
    }
    val trainer = ZstdDictTrainer(sampleBytesTotal, dictCapacity)
    for (idx in samplePages) {
        val start = idx * pageSize
        val end = minOf(start + pageSize, sourceBytes.size)
        trainer.addSample(sourceBytes.copyOfRange(start, end))
    }
    return trainer.trainSamples()
}

private fun samplePrefixDictionary(sourceBytes: ByteArray, pageSize: Int, dictCapacity: Int): ByteArray {
    val totalPages = (sourceBytes.size + pageSize - 1) / pageSize
    val sliceSize = 2048
    val maxSlices = dictCapacity / sliceSize
    val indices = sampleIndices(totalPages, maxSamples = maxSlices, startPage = if (totalPages > 1) 1 else 0)
    val out = ByteArray(dictCapacity)
    var pos = 0
    for (idx in indices) {
        if (pos >= dictCapacity) break
        val pageStart = idx * pageSize
        val avail = minOf(sliceSize, sourceBytes.size - pageStart, dictCapacity - pos)
        if (avail > 0) {
            sourceBytes.copyInto(out, destinationOffset = pos, startIndex = pageStart, endIndex = pageStart + avail)
            pos += avail
        }
    }
    return if (pos == out.size) out else out.copyOf(pos)
}

private fun sampleIndices(totalPages: Int, maxSamples: Int, startPage: Int = 0): List<Int> {
    val count = totalPages - startPage
    if (count <= 0) return emptyList()
    if (count <= maxSamples) return (startPage until totalPages).toList()
    val step = count.toDouble() / maxSamples
    return (0 until maxSamples).map { i -> startPage + (i * step).toInt() }
}

private fun parseArgs(args: Array<String>): Map<String, String> {
    val map = mutableMapOf<String, String>()
    var i = 0
    while (i < args.size) {
        val arg = args[i]
        if (arg.startsWith("--")) {
            val key = arg.removePrefix("--")
            val next = args.getOrNull(i + 1)
            if (next != null && !next.startsWith("--")) {
                map[key] = next
                i += 2
            } else {
                map[key] = "true"
                i++
            }
        } else {
            i++
        }
    }
    return map
}
