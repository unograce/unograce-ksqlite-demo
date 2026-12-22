package com.unograce.ksqlite.packer

/**
 * Pure-Kotlin SQLite B-tree inspector used at pack time to map:
 * 1. `(book_id, node_id) -> inner_page_no` from an unencrypted `spine_default.db`
 * 2. `page_no -> (outer_offset, outer_length)` from a `VACUUM`ed outer DB
 */
object SqliteBTreeInspector {

    data class NodePageEntry(
        val bookId: Long,
        val nodeId: String,
        val innerPageNo: Int
    )

    data class OuterPageLocation(
        val outerOffset: Long,
        val outerLength: Long
    )

    fun readPageSize(dbBytes: ByteArray): Int {
        val raw = ((dbBytes[16].toInt() and 0xFF) shl 8) or (dbBytes[17].toInt() and 0xFF)
        return if (raw == 1) 65536 else raw
    }

    fun inspectSpineNodesPages(dbBytes: ByteArray, rootPage: Int): List<NodePageEntry> {
        val pageSize = readPageSize(dbBytes)
        val out = ArrayList<NodePageEntry>()

        fun walk(pageNo: Int) {
            val pageStart = (pageNo - 1) * pageSize
            val hdr = if (pageNo == 1) pageStart + 100 else pageStart
            val type = dbBytes[hdr].toInt() and 0xFF
            val cellCount = readU16(dbBytes, hdr + 3)

            when (type) {
                0x02 -> {
                    val ptrArray = hdr + 12
                    for (i in 0 until cellCount) {
                        val cell = pageStart + readU16(dbBytes, ptrArray + i * 2)
                        val leftChild = readI32(dbBytes, cell)
                        walk(leftChild)
                    }
                    val rightChild = readI32(dbBytes, hdr + 8)
                    walk(rightChild)
                }
                0x0a -> {
                    val ptrArray = hdr + 8
                    for (i in 0 until cellCount) {
                        val cell = pageStart + readU16(dbBytes, ptrArray + i * 2)
                        val (_, payloadStart) = readVarint(dbBytes, cell)
                        val (bookId, nodeId) = decodeFirstTwoRecordCols(dbBytes, payloadStart)
                        out.add(NodePageEntry(bookId, nodeId, pageNo))
                    }
                }
                else -> error("Unexpected B-tree page type 0x${type.toString(16)} on page $pageNo for WITHOUT ROWID table")
            }
        }

        walk(rootPage)
        return out
    }

    fun inspectPagesTableLocations(dbBytes: ByteArray, rootPage: Int): Map<Long, OuterPageLocation> {
        val pageSize = readPageSize(dbBytes)
        val out = HashMap<Long, OuterPageLocation>()

        fun walk(pageNo: Int) {
            val pageStart = (pageNo - 1) * pageSize
            val hdr = if (pageNo == 1) pageStart + 100 else pageStart
            val type = dbBytes[hdr].toInt() and 0xFF
            val cellCount = readU16(dbBytes, hdr + 3)

            when (type) {
                0x05 -> {
                    val ptrArray = hdr + 12
                    for (i in 0 until cellCount) {
                        val cell = pageStart + readU16(dbBytes, ptrArray + i * 2)
                        val leftChild = readI32(dbBytes, cell)
                        walk(leftChild)
                    }
                    val rightChild = readI32(dbBytes, hdr + 8)
                    walk(rightChild)
                }
                0x0d -> {
                    val ptrArray = hdr + 8
                    val loc = OuterPageLocation(
                        outerOffset = (pageNo - 1L) * pageSize,
                        outerLength = pageSize.toLong()
                    )
                    for (i in 0 until cellCount) {
                        val cell = pageStart + readU16(dbBytes, ptrArray + i * 2)
                        val (_, afterLen) = readVarint(dbBytes, cell)
                        val (rowId, _) = readVarint(dbBytes, afterLen)
                        out[rowId] = loc
                    }
                }
                else -> error("Unexpected B-tree page type 0x${type.toString(16)} on page $pageNo for pages table")
            }
        }

        walk(rootPage)
        return out
    }

    private fun decodeFirstTwoRecordCols(buf: ByteArray, recordStart: Int): Pair<Long, String> {
        val (headerSize, firstTypePos) = readVarint(buf, recordStart)
        val (type0, pos1) = readVarint(buf, firstTypePos)
        val (type1, _) = readVarint(buf, pos1)

        var dataPos = recordStart + headerSize.toInt()
        val col0 = readIntCol(buf, dataPos, type0.toInt())
        dataPos += serialTypeSize(type0.toInt())

        val len1 = serialTypeSize(type1.toInt())
        val col1 = String(buf, dataPos, len1, Charsets.UTF_8)
        return col0 to col1
    }

    private fun readIntCol(buf: ByteArray, pos: Int, serialType: Int): Long = when (serialType) {
        1 -> buf[pos].toLong()
        2 -> ((buf[pos].toInt() shl 8) or (buf[pos + 1].toInt() and 0xFF)).toLong()
        3 -> ((buf[pos].toInt() shl 16) or ((buf[pos + 1].toInt() and 0xFF) shl 8) or (buf[pos + 2].toInt() and 0xFF)).toLong()
        4 -> ((buf[pos].toInt() shl 24) or ((buf[pos + 1].toInt() and 0xFF) shl 16) or ((buf[pos + 2].toInt() and 0xFF) shl 8) or (buf[pos + 3].toInt() and 0xFF)).toLong()
        6 -> {
            var v = 0L
            for (i in 0 until 8) v = (v shl 8) or (buf[pos + i].toLong() and 0xFFL)
            v
        }
        8 -> 0L
        9 -> 1L
        else -> error("Unexpected integer serialType $serialType")
    }

    private fun serialTypeSize(serialType: Int): Int = when (serialType) {
        0, 8, 9 -> 0
        1 -> 1
        2 -> 2
        3 -> 3
        4 -> 4
        5 -> 6
        6, 7 -> 8
        else -> if (serialType >= 12) (serialType - 12) / 2 else 0
    }

    private fun readU16(buf: ByteArray, pos: Int): Int =
        ((buf[pos].toInt() and 0xFF) shl 8) or (buf[pos + 1].toInt() and 0xFF)

    private fun readI32(buf: ByteArray, pos: Int): Int =
        ((buf[pos].toInt() and 0xFF) shl 24) or
            ((buf[pos + 1].toInt() and 0xFF) shl 16) or
            ((buf[pos + 2].toInt() and 0xFF) shl 8) or
            (buf[pos + 3].toInt() and 0xFF)

    private fun readVarint(buf: ByteArray, start: Int): Pair<Long, Int> {
        var value = 0L
        var pos = start
        for (i in 0 until 8) {
            val b = buf[pos++].toInt() and 0xFF
            value = (value shl 7) or (b and 0x7F).toLong()
            if ((b and 0x80) == 0) return value to pos
        }
        val b = buf[pos++].toInt() and 0xFF
        value = (value shl 8) or b.toLong()
        return value to pos
    }
}
