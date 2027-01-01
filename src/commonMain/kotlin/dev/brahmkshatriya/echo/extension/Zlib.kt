package dev.brahmkshatriya.echo.extension

/** Minimal pure-Kotlin RFC 1951 zlib/DEFLATE inflater for KRC and QRC payloads. */
internal object Zlib {

    private val LENGTH_BASE = intArrayOf(
        3, 4, 5, 6, 7, 8, 9, 10, 11, 13, 15, 17, 19, 23, 27, 31,
        35, 43, 51, 59, 67, 83, 99, 115, 131, 163, 195, 227, 258,
    )
    private val LENGTH_EXTRA = intArrayOf(
        0, 0, 0, 0, 0, 0, 0, 0, 1, 1, 1, 1, 2, 2, 2, 2,
        3, 3, 3, 3, 4, 4, 4, 4, 5, 5, 5, 5, 0,
    )
    private val DIST_BASE = intArrayOf(
        1, 2, 3, 4, 5, 7, 9, 13, 17, 25, 33, 49, 65, 97, 129, 193,
        257, 385, 513, 769, 1025, 1537, 2049, 3073, 4097, 6145, 8193, 12289, 16385, 24577,
    )
    private val DIST_EXTRA = intArrayOf(
        0, 0, 0, 0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 6, 6,
        7, 7, 8, 8, 9, 9, 10, 10, 11, 11, 12, 12, 13, 13,
    )
    private val CL_ORDER = intArrayOf(16, 17, 18, 0, 8, 7, 9, 6, 10, 5, 11, 4, 12, 3, 13, 2, 14, 1, 15)

    fun inflate(data: ByteArray): ByteArray {
        if (data.size < 2) return ByteArray(0)
        val cmf = data[0].toInt() and 0xFF
        val flg = data[1].toInt() and 0xFF
        val startByte = if ((cmf and 0x0F) == 8 && ((cmf shl 8) or flg) % 31 == 0) {
            if ((flg and 0x20) != 0) 6 else 2
        } else {
            0
        }
        val reader = BitReader(data, startByte)
        val out = ByteArrayBuilder(data.size * 4)
        var bfinal: Int
        do {
            bfinal = reader.readBits(1)
            when (reader.readBits(2)) {
                0 -> {
                    reader.alignByte()
                    val len = reader.readU16LE()
                    reader.readU16LE() // nlen
                    repeat(len) { out.add(reader.readByte()) }
                }
                1 -> decodeBlock(reader, out, FIXED_LIT, FIXED_DIST)
                2 -> {
                    val hlit = reader.readBits(5) + 257
                    val hdist = reader.readBits(5) + 1
                    val hclen = reader.readBits(4) + 4
                    val clLens = IntArray(19)
                    for (i in 0 until hclen) clLens[CL_ORDER[i]] = reader.readBits(3)
                    val clTree = HuffTree.fromLengths(clLens)
                    val allLens = IntArray(hlit + hdist)
                    var idx = 0
                    while (idx < allLens.size) {
                        val sym = clTree.decode(reader)
                        when {
                            sym < 16 -> allLens[idx++] = sym
                            sym == 16 -> {
                                val rep = reader.readBits(2) + 3
                                val prev = if (idx > 0) allLens[idx - 1] else 0
                                repeat(rep) { if (idx < allLens.size) allLens[idx++] = prev }
                            }
                            sym == 17 -> {
                                val rep = reader.readBits(3) + 3
                                repeat(rep) { if (idx < allLens.size) allLens[idx++] = 0 }
                            }
                            else -> {
                                val rep = reader.readBits(7) + 11
                                repeat(rep) { if (idx < allLens.size) allLens[idx++] = 0 }
                            }
                        }
                    }
                    val litTree = HuffTree.fromLengths(allLens.copyOfRange(0, hlit))
                    val distTree = HuffTree.fromLengths(allLens.copyOfRange(hlit, hlit + hdist))
                    decodeBlock(reader, out, litTree, distTree)
                }
                else -> error("Invalid DEFLATE block type")
            }
        } while (bfinal == 0)
        return out.toByteArray()
    }

    private fun decodeBlock(reader: BitReader, out: ByteArrayBuilder, litTree: HuffTree, distTree: HuffTree) {
        while (true) {
            val sym = litTree.decode(reader)
            when {
                sym < 256 -> out.add(sym)
                sym == 256 -> return
                else -> {
                    val li = sym - 257
                    val len = LENGTH_BASE[li] + reader.readBits(LENGTH_EXTRA[li])
                    val di = distTree.decode(reader)
                    val dist = DIST_BASE[di] + reader.readBits(DIST_EXTRA[di])
                    out.copyBack(dist, len)
                }
            }
        }
    }

    private class BitReader(private val data: ByteArray, private var pos: Int) {
        private var bitBuf = 0
        private var bitCount = 0

        fun readBits(n: Int): Int {
            while (bitCount < n) {
                val b = if (pos < data.size) data[pos++].toInt() and 0xFF else 0
                bitBuf = bitBuf or (b shl bitCount)
                bitCount += 8
            }
            val res = bitBuf and ((1 shl n) - 1)
            bitBuf = bitBuf ushr n
            bitCount -= n
            return res
        }

        fun alignByte() {
            bitBuf = 0
            bitCount = 0
        }

        fun readByte(): Int {
            alignByte()
            return if (pos < data.size) data[pos++].toInt() and 0xFF else 0
        }

        fun readU16LE(): Int = readByte() or (readByte() shl 8)
    }

    private class ByteArrayBuilder(initialCapacity: Int) {
        private var buf = ByteArray(maxOf(initialCapacity, 64))
        private var size = 0

        fun add(b: Int) {
            if (size == buf.size) buf = buf.copyOf(buf.size * 2)
            buf[size++] = b.toByte()
        }

        fun copyBack(dist: Int, len: Int) {
            repeat(len) { add(buf[size - dist].toInt() and 0xFF) }
        }

        fun toByteArray(): ByteArray = buf.copyOf(size)
    }

    private class HuffTree(private val counts: IntArray, private val symbols: IntArray) {
        fun decode(reader: BitReader): Int {
            var code = 0
            var first = 0
            var index = 0
            for (len in 1 until counts.size) {
                code = code or reader.readBits(1)
                val count = counts[len]
                if (code - count < first) return symbols[index + (code - first)]
                index += count
                first += count
                first = first shl 1
                code = code shl 1
            }
            error("Invalid Huffman code")
        }

        companion object {
            fun fromLengths(lengths: IntArray): HuffTree {
                val maxBits = lengths.maxOrNull() ?: 0
                val counts = IntArray(maxOf(maxBits + 1, 2))
                for (l in lengths) if (l > 0) counts[l]++
                val offsets = IntArray(counts.size)
                var total = 0
                for (b in 1 until counts.size) {
                    offsets[b] = total
                    total += counts[b]
                }
                val symbols = IntArray(total)
                for (sym in lengths.indices) {
                    val l = lengths[sym]
                    if (l > 0) symbols[offsets[l]++] = sym
                }
                return HuffTree(counts, symbols)
            }
        }
    }

    private val FIXED_LIT = HuffTree.fromLengths(
        IntArray(288) { i ->
            when {
                i <= 143 -> 8
                i <= 255 -> 9
                i <= 279 -> 7
                else -> 8
            }
        },
    )

    private val FIXED_DIST = HuffTree.fromLengths(IntArray(32) { 5 })
}
