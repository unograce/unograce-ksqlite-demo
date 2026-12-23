package com.unograce.ksqlite

/**
 * Pure-Kotlin SQLite B-tree inspector for integer-rowid tables (`Track` and outer `pages`)
 * so the on-device bootstrapper can build `meta_Track` without requiring `dbstat` or `dbpage`.
 */
object ChinookBTreeInspector {

    data class RowPageEntry(
        val rowId: Long,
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

    fun inspectTableRowPages(dbBytes: ByteArray, rootPage: Int): List<RowPageEntry> {
        val pageSize = readPageSize(dbBytes)
        val out = ArrayList<RowPageEntry>()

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
                    for (i in 0 until cellCount) {
                        val cell = pageStart + readU16(dbBytes, ptrArray + i * 2)
                        val (_, afterLen) = readVarint(dbBytes, cell)
                        val (rowId, _) = readVarint(dbBytes, afterLen)
                        out.add(RowPageEntry(rowId, pageNo))
                    }
                }
                else -> error("Unexpected B-tree page type 0x${type.toString(16)} on page $pageNo")
            }
        }

        walk(rootPage)
        return out
    }

    fun inspectPagesTableLocations(dbBytes: ByteArray, rootPage: Int): Map<Long, OuterPageLocation> {
        val pageSize = readPageSize(dbBytes)
        val out = HashMap<Long, OuterPageLocation>()
        for (entry in inspectTableRowPages(dbBytes, rootPage)) {
            out[entry.rowId] = OuterPageLocation(
                outerOffset = (entry.innerPageNo - 1L) * pageSize,
                outerLength = pageSize.toLong()
            )
        }
        return out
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
