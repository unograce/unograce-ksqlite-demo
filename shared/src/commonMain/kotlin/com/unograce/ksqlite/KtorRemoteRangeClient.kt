package com.unograce.ksqlite

import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.request.head
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsBytes
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.runBlocking
import ksqlite.kapi.net.RemoteRangeClient
import java.io.Closeable

/**
 * Ktor-backed [RemoteRangeClient] supporting single-range and `multipart/byteranges` requests
 * across Android and JVM Desktop.
 */
class KtorRemoteRangeClient(
    private val client: HttpClient = HttpClient(CIO) {
        expectSuccess = false
    }
) : RemoteRangeClient, Closeable {

    override fun contentLength(uri: String): Long = runBlocking {
        val response = client.head(uri)
        if (response.status.value !in 200..299) {
            error("HTTP HEAD $uri failed with ${response.status}")
        }
        response.headers[HttpHeaders.ContentLength]?.toLongOrNull()
            ?: error("Missing Content-Length header for $uri")
    }

    override fun readRange(uri: String, startInclusive: Long, endInclusive: Long): ByteArray = runBlocking {
        client.prepareGet(uri) {
            header(HttpHeaders.Range, "bytes=$startInclusive-$endInclusive")
        }.execute { response ->
            if (response.status != HttpStatusCode.PartialContent && response.status != HttpStatusCode.OK) {
                error("HTTP Range $uri ($startInclusive..$endInclusive) failed with ${response.status}")
            }
            response.bodyAsBytes()
        }
    }

    override fun openWithFirstChunk(uri: String, firstChunkSize: Int): Pair<Long, ByteArray>? = runBlocking {
        if (firstChunkSize <= 0) return@runBlocking null
        val endInclusive = firstChunkSize.toLong() - 1L
        client.prepareGet(uri) {
            header(HttpHeaders.Range, "bytes=0-$endInclusive")
        }.execute { response ->
            if (response.status != HttpStatusCode.PartialContent && response.status != HttpStatusCode.OK) {
                error("HTTP Range $uri (0..$endInclusive) failed with ${response.status}")
            }
            val bytes = response.bodyAsBytes()
            val contentRange = response.headers[HttpHeaders.ContentRange]
            val totalSize = parseTotalFromContentRange(contentRange)
                ?: if (response.status == HttpStatusCode.OK) {
                    response.headers[HttpHeaders.ContentLength]?.toLongOrNull() ?: bytes.size.toLong()
                } else {
                    return@execute null
                }
            totalSize to bytes
        }
    }

    fun readRanges(uri: String, ranges: List<LongRange>): List<ByteArray> = runBlocking {
        if (ranges.isEmpty()) return@runBlocking emptyList()
        if (ranges.size == 1) {
            val r = ranges.first()
            return@runBlocking listOf(readRange(uri, r.first, r.last))
        }

        val rangeSpec = ranges.joinToString(",") { "${it.first}-${it.last}" }
        client.prepareGet(uri) {
            header(HttpHeaders.Range, "bytes=$rangeSpec")
        }.execute { response ->
            if (response.status != HttpStatusCode.PartialContent && response.status != HttpStatusCode.OK) {
                error("HTTP Multipart Range $uri failed with ${response.status}")
            }
            val body = response.bodyAsBytes()
            if (response.status == HttpStatusCode.OK) {
                return@execute ranges.map { r ->
                    val start = r.first.toInt()
                    val end = minOf(r.last.toInt(), body.lastIndex)
                    body.copyOfRange(start, end + 1)
                }
            }

            val contentType = response.headers[HttpHeaders.ContentType].orEmpty()
            val boundary = extractBoundary(contentType)
            if (boundary == null) {
                val expectedTotal = ranges.sumOf { (it.last - it.first + 1L).toInt() }
                if (body.size == expectedTotal) {
                    var pos = 0
                    return@execute ranges.map { r ->
                        val len = (r.last - r.first + 1L).toInt()
                        body.copyOfRange(pos, pos + len).also { pos += len }
                    }
                }
                error("Expected multipart/byteranges boundary in Content-Type '$contentType'")
            }

            parseMultipartByteRanges(body, boundary)
        }
    }

    override fun close() {
        client.close()
    }

    private fun parseTotalFromContentRange(header: String?): Long? {
        if (header.isNullOrBlank()) return null
        val slash = header.lastIndexOf('/')
        if (slash < 0 || slash == header.lastIndex) return null
        return header.substring(slash + 1).trim().toLongOrNull()
    }

    private fun extractBoundary(contentType: String): String? {
        val match = Regex("boundary=([^;\\s]+)", RegexOption.IGNORE_CASE).find(contentType) ?: return null
        return match.groupValues[1].trim('"')
    }

    private fun parseMultipartByteRanges(body: ByteArray, boundary: String): List<ByteArray> {
        val marker = "--$boundary".encodeToByteArray()
        val headerSep = "\r\n\r\n".encodeToByteArray()
        val parts = ArrayList<ByteArray>()

        var pos = indexOfBytes(body, marker, 0)
        while (pos >= 0) {
            var afterMarker = pos + marker.size
            if (afterMarker + 1 < body.size && body[afterMarker] == '-'.code.toByte() && body[afterMarker + 1] == '-'.code.toByte()) {
                break
            }
            if (afterMarker + 1 < body.size && body[afterMarker] == '\r'.code.toByte() && body[afterMarker + 1] == '\n'.code.toByte()) {
                afterMarker += 2
            } else if (afterMarker < body.size && body[afterMarker] == '\n'.code.toByte()) {
                afterMarker += 1
            }

            val headersEnd = indexOfBytes(body, headerSep, afterMarker)
            if (headersEnd < 0) break
            val dataStart = headersEnd + headerSep.size
            val nextBoundary = indexOfBytes(body, marker, dataStart)
            if (nextBoundary < 0) break

            var dataEnd = nextBoundary
            if (dataEnd >= 2 && body[dataEnd - 2] == '\r'.code.toByte() && body[dataEnd - 1] == '\n'.code.toByte()) {
                dataEnd -= 2
            } else if (dataEnd >= 1 && body[dataEnd - 1] == '\n'.code.toByte()) {
                dataEnd -= 1
            }

            parts.add(body.copyOfRange(dataStart, dataEnd))
            pos = nextBoundary
        }
        return parts
    }

    private fun indexOfBytes(haystack: ByteArray, needle: ByteArray, fromIndex: Int): Int {
        if (needle.isEmpty()) return fromIndex
        val limit = haystack.size - needle.size
        outer@ for (i in fromIndex..limit) {
            for (j in needle.indices) {
                if (haystack[i + j] != needle[j]) continue@outer
            }
            return i
        }
        return -1
    }
}
