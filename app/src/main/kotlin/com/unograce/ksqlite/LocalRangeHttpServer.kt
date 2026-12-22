package com.unograce.ksqlite

import java.io.BufferedReader
import java.io.Closeable
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStream
import java.io.RandomAccessFile
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.concurrent.thread

enum class NetworkThrottleProfile(
    val label: String,
    val latencyMs: Long,
    val bytesPerSecond: Long
) {
    NONE("No Throttle", latencyMs = 0L, bytesPerSecond = 0L),
    WIFI_FAST("Fast Wi-Fi (25ms, 20Mbps)", latencyMs = 25L, bytesPerSecond = 2_500_000L),
    FOUR_G("4G (80ms, 4Mbps)", latencyMs = 80L, bytesPerSecond = 500_000L),
    THREE_G("3G (250ms, 400Kbps)", latencyMs = 250L, bytesPerSecond = 50_000L),
    EDGE("Edge (500ms, 100Kbps)", latencyMs = 500L, bytesPerSecond = 12_500L)
}

/**
 * Tiny embedded HTTP/1.1 byte-range server on `127.0.0.1:0` so the Android app can
 * exercise [OkRemoteRangeClient] + [ksqlite.kapi.net.RemoteRangeVfs] end-to-end against
 * the bundled encrypted+compressed database without needing an external server.
 */
class LocalRangeHttpServer(
    private val file: File,
    private val latencyMs: Long = 0L,
    private val bytesPerSecond: Long = 0L
) : Closeable {

    private val serverSocket = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
    @Volatile
    private var running = true
    val rangeRequestCount = AtomicInteger(0)
    val bytesServed = AtomicLong(0L)

    val url: String
        get() = "http://127.0.0.1:${serverSocket.localPort}/chinook.db"

    init {
        thread(isDaemon = true, name = "LocalRangeHttpServer") {
            while (running) {
                try {
                    val client = serverSocket.accept()
                    thread(isDaemon = true) {
                        handleClient(client)
                    }
                } catch (_: Throwable) {
                    if (!running) break
                }
            }
        }
    }

    private fun handleClient(socket: Socket) {
        socket.use { s ->
            val reader = BufferedReader(InputStreamReader(s.getInputStream()))
            val requestLine = reader.readLine() ?: return
            val parts = requestLine.split(' ')
            val method = parts.getOrNull(0) ?: return

            var rangeHeader: String? = null
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isEmpty()) break
                if (line.startsWith("Range:", ignoreCase = true)) {
                    rangeHeader = line.substringAfter(':').trim()
                }
            }

            val totalSize = file.length()
            val out = s.getOutputStream()

            if (method.equals("HEAD", ignoreCase = true)) {
                sleepInterruptible(latencyMs)
                if (!running) return
                val headers = buildString {
                    append("HTTP/1.1 200 OK\r\n")
                    append("Content-Length: $totalSize\r\n")
                    append("Accept-Ranges: bytes\r\n")
                    append("Connection: close\r\n\r\n")
                }
                out.write(headers.toByteArray(Charsets.ISO_8859_1))
                out.flush()
                return
            }

            if (rangeHeader != null && rangeHeader.startsWith("bytes=")) {
                rangeRequestCount.incrementAndGet()
                val spec = rangeHeader.removePrefix("bytes=")
                val rangeSpecs = spec.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                if (rangeSpecs.size > 1) {
                    val boundary = "ksqlite_range_boundary"
                    val bodyOut = java.io.ByteArrayOutputStream()
                    RandomAccessFile(file, "r").use { raf ->
                        for (partSpec in rangeSpecs) {
                            val dashIdx = partSpec.indexOf('-')
                            val start = partSpec.substring(0, dashIdx).toLong()
                            val end = partSpec.substring(dashIdx + 1).toLongOrNull() ?: (totalSize - 1L)
                            val clampedEnd = minOf(end, totalSize - 1L)
                            val len = (clampedEnd - start + 1L).toInt()
                            val bytes = ByteArray(len)
                            raf.seek(start)
                            raf.readFully(bytes)

                            val partHeader = buildString {
                                append("--$boundary\r\n")
                                append("Content-Type: application/octet-stream\r\n")
                                append("Content-Range: bytes $start-$clampedEnd/$totalSize\r\n\r\n")
                            }.toByteArray(Charsets.ISO_8859_1)
                            bodyOut.write(partHeader)
                            bodyOut.write(bytes)
                            bodyOut.write("\r\n".toByteArray(Charsets.ISO_8859_1))
                        }
                    }
                    bodyOut.write("--$boundary--\r\n".toByteArray(Charsets.ISO_8859_1))
                    val multipartBody = bodyOut.toByteArray()
                    val headers = buildString {
                        append("HTTP/1.1 206 Partial Content\r\n")
                        append("Content-Length: ${multipartBody.size}\r\n")
                        append("Content-Type: multipart/byteranges; boundary=$boundary\r\n")
                        append("Accept-Ranges: bytes\r\n")
                        append("Connection: close\r\n\r\n")
                    }
                    sendThrottledResponse(out, headers, multipartBody)
                    return
                }

                val singleSpec = rangeSpecs.first()
                val dashIdx = singleSpec.indexOf('-')
                val start = singleSpec.substring(0, dashIdx).toLong()
                val end = singleSpec.substring(dashIdx + 1).toLongOrNull() ?: (totalSize - 1L)
                val clampedEnd = minOf(end, totalSize - 1L)
                val len = (clampedEnd - start + 1L).toInt()

                val bytes = ByteArray(len)
                RandomAccessFile(file, "r").use { raf ->
                    raf.seek(start)
                    raf.readFully(bytes)
                }

                val headers = buildString {
                    append("HTTP/1.1 206 Partial Content\r\n")
                    append("Content-Length: $len\r\n")
                    append("Content-Range: bytes $start-$clampedEnd/$totalSize\r\n")
                    append("Accept-Ranges: bytes\r\n")
                    append("Connection: close\r\n\r\n")
                }
                sendThrottledResponse(out, headers, bytes)
                return
            }

            val allBytes = file.readBytes()
            val headers = buildString {
                append("HTTP/1.1 200 OK\r\n")
                append("Content-Length: ${allBytes.size}\r\n")
                append("Accept-Ranges: bytes\r\n")
                append("Connection: close\r\n\r\n")
            }
            sendThrottledResponse(out, headers, allBytes)
        }
    }

    private fun sendThrottledResponse(out: OutputStream, headers: String, bytes: ByteArray) {
        val headerBytes = headers.toByteArray(Charsets.ISO_8859_1)
                if (bytesPerSecond <= 0L) {
            sleepInterruptible(latencyMs)
            if (!running) return
            out.write(headerBytes)
            out.write(bytes)
            out.flush()
            bytesServed.addAndGet(bytes.size.toLong())
            return
        }
        // Target ~50ms+ per slice so OS timer quantization (10-15ms on emulators) doesn't amplify small sleeps
        val sliceSize = (bytesPerSecond / 20L).toInt().coerceIn(4096, 65536)
        if (bytes.size <= sliceSize) {
            val transferNs = (bytes.size.toLong() * 1_000_000_000L) / bytesPerSecond
            val totalDelayMs = latencyMs + (transferNs / 1_000_000L)
            //val totalDelayMs = latencyMs + (bytes.size.toLong() * 1000L) / bytesPerSecond
            sleepInterruptible(totalDelayMs)
            if (!running) return
            out.write(headerBytes)
            out.write(bytes)
            out.flush()
            bytesServed.addAndGet(bytes.size.toLong())
            return
        }
        sleepInterruptible(latencyMs)
        if (!running) return
        out.write(headerBytes)
        val startNs = System.nanoTime()
        var offset = 0
        while (offset < bytes.size && running) {
            val len = minOf(sliceSize, bytes.size - offset)
            out.write(bytes, offset, len)
            out.flush()
            bytesServed.addAndGet(len.toLong())
            offset += len
            val expectedNs = (offset.toLong() * 1_000_000_000L) / bytesPerSecond
            val elapsedNs = System.nanoTime() - startNs
            val sleepNs = expectedNs - elapsedNs
            if (sleepNs >= 10_000_000L) {
                sleepInterruptible(sleepNs / 1_000_000L)
            }
        }
    }

    private fun sleepInterruptible(totalMs: Long) {
        if (totalMs <= 0L) return
        var remaining = totalMs
        while (remaining > 0L && running) {
            val step = minOf(remaining, 100L)
            Thread.sleep(step)
            remaining -= step
        }
    }

    override fun close() {
        running = false
        try {
            serverSocket.close()
        } catch (_: Throwable) {
        }
    }
}
