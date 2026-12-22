package com.unograce.ksqlite

import ksqlite.kapi.net.RemoteRangeClient
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

class OkRemoteRangeClient(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()
) : RemoteRangeClient {

    override fun contentLength(uri: String): Long {
        val request = Request.Builder().url(uri).head().build()
        client.newCall(request).execute().use { response ->
            check(response.isSuccessful) { "HEAD failed for $uri: ${response.code}" }
            return response.header("Content-Length")?.toLongOrNull()
                ?: error("Missing Content-Length header for $uri")
        }
    }

    override fun readRange(uri: String, startInclusive: Long, endInclusive: Long): ByteArray {
        val request = Request.Builder()
            .url(uri)
            .header("Range", "bytes=$startInclusive-$endInclusive")
            .build()
        client.newCall(request).execute().use { response ->
            check(response.code == 206 || response.isSuccessful) {
                "Range GET failed for $uri: ${response.code}"
            }
            return response.body?.bytes() ?: ByteArray(0)
        }
    }

    fun readRanges(uri: String, ranges: List<LongRange>): List<ByteArray> {
        if (ranges.isEmpty()) return emptyList()
        if (ranges.size == 1) {
            return listOf(readRange(uri, ranges[0].first, ranges[0].last))
        }
        val rangeHeader = "bytes=" + ranges.joinToString(",") { "${it.first}-${it.last}" }
        val request = Request.Builder()
            .url(uri)
            .header("Range", rangeHeader)
            .build()
        client.newCall(request).execute().use { response ->
            check(response.code == 206 || response.isSuccessful) {
                "Multipart Range GET failed for $uri: ${response.code}"
            }
            val bodyBytes = response.body?.bytes() ?: ByteArray(0)
            val contentType = response.header("Content-Type").orEmpty()
            if (contentType.contains("multipart/byteranges", ignoreCase = true)) {
                val boundary = contentType.substringAfter("boundary=", "").trim().trim('"')
                require(boundary.isNotEmpty()) { "Missing boundary in $contentType" }
                return parseMultipartByteRanges(bodyBytes, boundary)
            }
            // Fallback if origin returned 200 OK full body
            if (response.code == 200) {
                return ranges.map { r ->
                    bodyBytes.copyOfRange(r.first.toInt(), (r.last + 1L).toInt().coerceAtMost(bodyBytes.size))
                }
            }
            error("Unexpected response for multipart range request: code=${response.code}, contentType=$contentType")
        }
    }

    private fun parseMultipartByteRanges(body: ByteArray, boundary: String): List<ByteArray> {
        val marker = "--$boundary".toByteArray(Charsets.ISO_8859_1)
        val headerEnd = "\r\n\r\n".toByteArray(Charsets.ISO_8859_1)
        val parts = ArrayList<ByteArray>()
        var pos = indexOfBytes(body, marker, 0)
        while (pos != -1) {
            val afterMarker = pos + marker.size
            // End boundary "--boundary--"
            if (afterMarker + 1 < body.size && body[afterMarker] == '-'.code.toByte() && body[afterMarker + 1] == '-'.code.toByte()) {
                break
            }
            val hdrEndPos = indexOfBytes(body, headerEnd, afterMarker)
            if (hdrEndPos == -1) break
            val dataStart = hdrEndPos + headerEnd.size
            val nextMarker = indexOfBytes(body, marker, dataStart)
            if (nextMarker == -1) break
            // Strip trailing \r\n before next boundary
            val dataEnd = if (nextMarker >= 2 && body[nextMarker - 2] == '\r'.code.toByte() && body[nextMarker - 1] == '\n'.code.toByte()) {
                nextMarker - 2
            } else {
                nextMarker
            }
            parts.add(body.copyOfRange(dataStart, dataEnd))
            pos = nextMarker
        }
        return parts
    }

    private fun indexOfBytes(haystack: ByteArray, needle: ByteArray, start: Int): Int {
        if (needle.isEmpty()) return start
        outer@ for (i in start..(haystack.size - needle.size)) {
            for (j in needle.indices) {
                if (haystack[i + j] != needle[j]) continue@outer
            }
            return i
        }
        return -1
    }

    override fun openWithFirstChunk(uri: String, firstChunkSize: Int): Pair<Long, ByteArray>? {
        val endInclusive = (firstChunkSize - 1).coerceAtLeast(0)
        val request = Request.Builder()
            .url(uri)
            .header("Range", "bytes=0-$endInclusive")
            .build()
        client.newCall(request).execute().use { response ->
            check(response.code == 206 || response.isSuccessful) {
                "Initial Range GET failed for $uri: ${response.code}"
            }
            val bytes = response.body?.bytes() ?: ByteArray(0)
            if (response.code == 206) {
                val contentRange = response.header("Content-Range") ?: return null
                // Format: "bytes 0-65535/1234567"
                val totalSize = contentRange.substringAfter('/', "").toLongOrNull() ?: return null
                return totalSize to bytes
            }
            // Server returned 200 OK with full body
            val totalSize = response.header("Content-Length")?.toLongOrNull() ?: bytes.size.toLong()
            return totalSize to bytes
        }
    }
}
