package app.lumen.editor.engine

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class QrEncoderTest {

    private fun hex(s: String): IntArray = s.trim().split(Regex("\\s+")).map { it.toInt(16) }.toIntArray()

    @Test fun galoisTablesAreInverse() {
        assertEquals(1, QrEncoder.gfExp(0))
        assertEquals(2, QrEncoder.gfExp(1))
        // α^8 = x^4 + x^3 + x^2 + 1 under 0x11D.
        assertEquals(0x1D, QrEncoder.gfExp(8))
        assertEquals(1, QrEncoder.gfExp(255))
        for (v in 1..255) assertEquals(v, QrEncoder.gfExp(QrEncoder.gfLog(v)))
        assertEquals(0, QrEncoder.gfMul(0, 77))
        assertEquals(QrEncoder.gfExp(100), QrEncoder.gfMul(QrEncoder.gfExp(60), QrEncoder.gfExp(40)))
    }

    @Test fun reedSolomonMatchesIsoAnnexExample() {
        // ISO/IEC 18004 Annex I: "01234567" at 1-M (numeric mode), 16 data codewords -> 10 EC codewords.
        val data = hex("10 20 0C 56 61 80 EC 11 EC 11 EC 11 EC 11 EC 11")
        assertArrayEquals(hex("A5 24 D4 C1 ED 36 C7 87 2C 55"), QrEncoder.reedSolomon(data, 10))
    }

    @Test fun reedSolomonMatchesHelloWorldExample() {
        // "HELLO WORLD" at 1-M (alphanumeric), worked by hand in the widely used Thonky tutorial.
        val data = intArrayOf(32, 91, 11, 120, 209, 114, 220, 77, 67, 64, 236, 17, 236, 17, 236, 17)
        assertArrayEquals(intArrayOf(196, 35, 39, 119, 235, 215, 231, 226, 93, 23), QrEncoder.reedSolomon(data, 10))
    }

    @Test fun reedSolomonOfTinyMessageCheckedByHand() {
        // Degree-2 generator: (x - 1)(x - α) = x² + 3x + 2. Message [1]: x² mod g = 3x + 2 -> remainder [3, 2].
        assertArrayEquals(intArrayOf(3, 2), QrEncoder.reedSolomon(intArrayOf(1), 2))
    }

    @Test fun formatBitsForLevelMMatchTheStandardTable() {
        val expected = listOf(
            "101010000010010", "101000100100101", "101111001111100", "101101101001011",
            "100010111111001", "100000011001110", "100111110010111", "100101010100000",
        )
        for (mask in 0..7) assertEquals("mask $mask", expected[mask].toInt(2), QrEncoder.formatBits(mask))
    }

    @Test fun versionBitsMatchTheStandardTable() {
        assertEquals(0x07C94, QrEncoder.versionBits(7))
        assertEquals(0x085BC, QrEncoder.versionBits(8))
        assertEquals(0x09A99, QrEncoder.versionBits(9))
        assertEquals(0x0A4D3, QrEncoder.versionBits(10))
    }

    @Test fun byteCapacityPerVersionAtLevelM() {
        val caps = intArrayOf(14, 26, 42, 62, 84, 106, 122, 152, 180, 213)
        for (v in 1..10) assertEquals("v$v", caps[v - 1], QrEncoder.capacity(v))
        for (v in 1..10) {
            assertEquals(v, QrEncoder.versionFor(caps[v - 1]))
            if (v < 10) assertEquals(v + 1, QrEncoder.versionFor(caps[v - 1] + 1))
        }
        assertNull(QrEncoder.versionFor(214))
        assertNull(QrEncoder.encode("x".repeat(214)))
        assertEquals(10, QrEncoder.encode("x".repeat(213))!!.version)
        assertEquals(1, QrEncoder.versionFor(0))
    }

    @Test fun totalCodewordsPerVersion() {
        val totals = intArrayOf(26, 44, 70, 100, 134, 172, 196, 242, 292, 346)
        for (v in 1..10) {
            val qr = QrEncoder.encodeBytes(ByteArray(QrEncoder.capacity(v)) { (it * 7).toByte() }, forceVersion = v)!!
            assertEquals(17 + 4 * v, qr.size)
            assertEquals(totals[v - 1], QrEncoder.totalCodewords(v))
        }
    }

    @Test fun byteModeDataCodewordsLaidOutBitByBit() {
        // "AB" = 0x41 0x42: 0100 | 00000010 | 01000001 | 01000010 | 0000 then pad EC 11 ...
        val cw = QrEncoder.dataCodewords("AB".toByteArray(), 1)
        assertEquals(16, cw.size)
        assertEquals(0x40, cw[0])
        assertEquals(0x24, cw[1])
        assertEquals(0x14, cw[2])
        assertEquals(0x20, cw[3])
        assertArrayEquals(hex("EC 11 EC 11 EC 11 EC 11 EC 11 EC 11"), cw.copyOfRange(4, 16))
    }

    @Test fun fullDataWithoutRoomForTerminatorStillFits() {
        val cw = QrEncoder.dataCodewords(ByteArray(14) { 0x55 }, 1)
        assertEquals(16, cw.size)
        assertEquals(0x40, cw[0])
        assertEquals(0xE5, cw[1])
        assertEquals(0x50, cw[15])
    }

    @Test fun version10UsesASixteenBitCount() {
        val cw = QrEncoder.dataCodewords(ByteArray(200) { 1 }, 10)
        // 0100 | 0000000011001000 -> 0x40 0x0C 0x8? ...
        assertEquals(0x40, cw[0])
        assertEquals(0x0C, cw[1])
        assertEquals(0x80, cw[2] and 0xF0)
    }

    @Test fun interleavingTakesColumnsAcrossBlocks() {
        // Version 5-M: 2 blocks of 43 data codewords and 24 EC each.
        val data = IntArray(86) { it }
        val all = QrEncoder.interleave(data, 5)
        assertEquals(134, all.size)
        assertEquals(0, all[0]); assertEquals(43, all[1]); assertEquals(1, all[2]); assertEquals(44, all[3])
        assertEquals(42, all[84]); assertEquals(85, all[85])
        val ec0 = QrEncoder.reedSolomon(data.copyOfRange(0, 43), 24)
        val ec1 = QrEncoder.reedSolomon(data.copyOfRange(43, 86), 24)
        assertEquals(ec0[0], all[86]); assertEquals(ec1[0], all[87]); assertEquals(ec1[23], all[133])
    }

    @Test fun interleavingPutsTheLongerBlocksExtraCodewordLast() {
        // Version 8-M: 2 x 38 + 2 x 39 data codewords.
        val data = IntArray(154) { it and 0xFF }
        val all = QrEncoder.interleave(data, 8)
        assertEquals(242, all.size)
        // Column 38 only exists in blocks 3 and 4, which start at 76 and 115.
        assertEquals(76 + 38, all[38 * 4])
        assertEquals(115 + 38, all[38 * 4 + 1])
    }

    @Test fun penaltyScoresTheFourRules() {
        val n = 21
        // All light: rule 1 (rows and columns of 21: 3 + 16 each, 42 lines), rule 2 (20 x 20 blocks), rule 4 (50 % off -> 100).
        val light = BooleanArray(n * n)
        assertEquals(42 * 19 + 400 * 3 + 100, QrEncoder.penalty(light, n))
        // A checkerboard has no runs or blocks and exactly ~50 % dark.
        val checker = BooleanArray(n * n) { (it / n + it % n) % 2 == 0 }
        assertEquals(0, QrEncoder.penalty(checker, n))
    }

    @Test fun penaltyFindsFinderLikePattern() {
        val n = 11
        val m = BooleanArray(n * n) { (it / n + it % n) % 2 == 0 }
        // Row 0 becomes 1011101 0000: one rule-3 hit (+40); runs and blocks change too, so compare with the row alone.
        val row = "10111010000"
        for (x in 0 until n) m[x] = row[x] == '1'
        // The other rows and columns alternate after row 0, so this is the only finder-like run.
        assertEquals(40, QrEncoder.penaltyParts(m, n)[2])
        assertEquals(QrEncoder.penaltyParts(m, n).sum(), QrEncoder.penalty(m, n))
    }

    @Test fun chosenMaskHasTheLowestPenalty() {
        val text = "https://example.com/lumen"
        val best = QrEncoder.encode(text)!!
        for (mask in 0..7) {
            val other = QrEncoder.encodeBytes(text.toByteArray(), forceMask = mask)!!
            assertTrue(QrEncoder.penalty(best.modules, best.size) <= QrEncoder.penalty(other.modules, other.size))
        }
    }

    @Test fun matricesDecodeBackForEveryVersionAndMask() {
        for (v in 1..10) for (mask in 0..7) {
            val head = "v$v m$mask é"
            val text = head + "x".repeat(QrEncoder.capacity(v) - head.toByteArray().size - 1)
            val bytes = text.toByteArray()
            val qr = QrEncoder.encodeBytes(bytes, forceVersion = v, forceMask = mask)
            assertNotNull("v$v m$mask", qr)
            val decoded = QrReader.read(qr!!.modules, qr.size)
            assertEquals(mask, decoded.mask)
            assertEquals(v, decoded.version)
            assertEquals(text, String(decoded.payload))
        }
    }

    @Test fun emptyTextStillMakesAVersion1Code() {
        val qr = QrEncoder.encode("")!!
        assertEquals(1, qr.version)
        assertEquals("", String(QrReader.read(qr.modules, qr.size).payload))
    }

    @Test fun finderPatternsTimingAndDarkModule() {
        val qr = QrEncoder.encode("hello")!!
        val n = qr.size
        fun at(x: Int, y: Int) = qr.get(x, y)
        for ((ox, oy) in listOf(0 to 0, n - 7 to 0, 0 to n - 7)) {
            for (i in 0..6) {
                assertTrue(at(ox + i, oy)); assertTrue(at(ox + i, oy + 6)); assertTrue(at(ox, oy + i)); assertTrue(at(ox + 6, oy + i))
            }
            assertFalse(at(ox + 1, oy + 1)); assertTrue(at(ox + 3, oy + 3))
        }
        for (i in 8 until n - 8) { assertEquals(i % 2 == 0, at(i, 6)); assertEquals(i % 2 == 0, at(6, i)) }
        assertTrue(at(8, n - 8))
    }

    @Test fun pixelsHaveQuietZoneAndColours() {
        val qr = QrEncoder.encode("a")!!
        val px = QrEncoder.toPixels(qr, module = 2, quiet = 4, fg = 0xFF112233.toInt(), bg = 0xFFFFFFFF.toInt())
        val side = (qr.size + 8) * 2
        assertEquals(side * side, px.size)
        assertEquals(0xFFFFFFFF.toInt(), px[0])
        assertEquals(0xFFFFFFFF.toInt(), px[7 * side + 7])
        // First finder module starts after the quiet zone.
        assertEquals(0xFF112233.toInt(), px[8 * side + 8])
        assertEquals(QrEncoder.pixelSide(qr, 2, 4), side)
    }

    /** Writes matrices for an outside decoder check when QR_DUMP_DIR is set (see the batch-27 report). */
    @Test fun dumpForExternalDecoder() {
        val dir = System.getenv("QR_DUMP_DIR") ?: return
        val samples = listOf("hello", "https://example.com/lumen?q=1", "Xin chào Việt Nam", "x".repeat(150), "y".repeat(213))
        samples.forEachIndexed { i, s ->
            val qr = QrEncoder.encode(s)!!
            val rows = (0 until qr.size).joinToString("\n") { y -> (0 until qr.size).joinToString("") { x -> if (qr.get(x, y)) "1" else "0" } }
            File(dir, "qr$i.txt").writeText(rows)
            File(dir, "qr$i.expected").writeText(s)
        }
    }
}

/**
 * Independent reader for the tests: written from the standard's description, not from the encoder, so a shared slip in
 * placement would show up. Reads the format info (both copies must agree), unmasks, walks the zigzag, de-interleaves,
 * checks every block's RS syndromes are zero and parses the byte-mode segment.
 */
object QrReader {
    class Result(val version: Int, val mask: Int, val payload: ByteArray)

    private val blocks = mapOf( // version -> (ec per block, list of data block lengths)
        1 to (10 to listOf(16)), 2 to (16 to listOf(28)), 3 to (26 to listOf(44)), 4 to (18 to listOf(32, 32)),
        5 to (24 to listOf(43, 43)), 6 to (16 to List(4) { 27 }), 7 to (18 to List(4) { 31 }),
        8 to (22 to listOf(38, 38, 39, 39)), 9 to (22 to listOf(36, 36, 36, 37, 37)), 10 to (26 to listOf(43, 43, 43, 43, 44)),
    )
    private val align = mapOf(
        2 to listOf(6, 18), 3 to listOf(6, 22), 4 to listOf(6, 26), 5 to listOf(6, 30), 6 to listOf(6, 34),
        7 to listOf(6, 22, 38), 8 to listOf(6, 24, 42), 9 to listOf(6, 26, 46), 10 to listOf(6, 28, 50),
    )

    private fun gfMulSlow(a: Int, b: Int): Int {
        var x = a; var y = b; var r = 0
        while (y > 0) {
            if (y and 1 != 0) r = r xor x
            x = x shl 1
            if (x and 0x100 != 0) x = x xor 0x11D
            y = y shr 1
        }
        return r
    }

    fun read(m: BooleanArray, n: Int): Result {
        val version = (n - 17) / 4
        fun mod(row: Int, col: Int) = m[row * n + col]
        // Format copy 1, MSB (bit 14) first.
        val p1 = listOf(8 to 0, 8 to 1, 8 to 2, 8 to 3, 8 to 4, 8 to 5, 8 to 7, 8 to 8, 7 to 8, 5 to 8, 4 to 8, 3 to 8, 2 to 8, 1 to 8, 0 to 8)
        // Format copy 2: bits 14..8 up column 8 from the bottom-left finder, bits 7..0 along row 8 under the top-right one.
        val p2 = (0 until 7).map { (n - 1 - it) to 8 } + (0 until 8).map { 8 to (n - 8 + it) }
        fun bits(ps: List<Pair<Int, Int>>) = ps.fold(0) { acc, (r, c) -> (acc shl 1) or (if (mod(r, c)) 1 else 0) }
        val f1 = bits(p1) xor 0x5412
        val f2 = bits(p2) xor 0x5412
        check(f1 == f2) { "format copies differ" }
        check(f1 shr 13 == 0) { "level is not M" }
        val mask = (f1 shr 10) and 7
        // Format BCH check: the 15-bit word is divisible by 0x537.
        var rem = f1
        for (i in 14 downTo 10) if (rem shr i and 1 == 1) rem = rem xor (0x537 shl (i - 10))
        check(rem == 0) { "format BCH" }
        check(mod(n - 8, 8)) { "dark module" }

        val fn = BooleanArray(n * n)
        fun mark(r0: Int, c0: Int, h: Int, w: Int) { for (r in r0 until r0 + h) for (c in c0 until c0 + w) if (r in 0 until n && c in 0 until n) fn[r * n + c] = true }
        mark(0, 0, 9, 9); mark(0, n - 8, 9, 8); mark(n - 8, 0, 8, 9)
        mark(6, 0, 1, n); mark(0, 6, n, 1)
        val a = align[version].orEmpty()
        for (r in a) for (c in a) {
            if ((r == 6 && c == 6) || (r == 6 && c == a.last()) || (r == a.last() && c == 6)) continue
            mark(r - 2, c - 2, 5, 5)
        }
        if (version >= 7) { mark(0, n - 11, 6, 3); mark(n - 11, 0, 3, 6) }

        fun masked(r: Int, c: Int): Boolean = when (mask) {
            0 -> (r + c) % 2 == 0
            1 -> r % 2 == 0
            2 -> c % 3 == 0
            3 -> (r + c) % 3 == 0
            4 -> (r / 2 + c / 3) % 2 == 0
            5 -> (r * c) % 2 + (r * c) % 3 == 0
            6 -> ((r * c) % 2 + (r * c) % 3) % 2 == 0
            else -> ((r + c) % 2 + (r * c) % 3) % 2 == 0
        }
        val bitsOut = ArrayList<Int>()
        var col = n - 1
        var up = true
        while (col > 0) {
            if (col == 6) col--
            val rows = if (up) (n - 1 downTo 0) else (0 until n)
            for (r in rows) for (c in listOf(col, col - 1)) {
                if (!fn[r * n + c]) bitsOut.add(if (mod(r, c) != masked(r, c)) 1 else 0)
            }
            up = !up
            col -= 2
        }
        val (ec, lens) = blocks.getValue(version)
        val total = lens.sum() + ec * lens.size
        val cws = IntArray(total) { i -> (0 until 8).fold(0) { acc, b -> (acc shl 1) or bitsOut[i * 8 + b] } }
        val blk = lens.map { ArrayList<Int>() }
        var k = 0
        for (i in 0 until lens.max()) for (b in lens.indices) if (i < lens[b]) blk[b].add(cws[k++])
        for (i in 0 until ec) for (b in lens.indices) blk[b].add(cws[k++])
        val data = ArrayList<Int>()
        for ((b, cw) in blk.withIndex()) {
            // Syndrome S_j = c(α^j) must vanish for j in 0 until ec.
            for (j in 0 until ec) {
                var alpha = 1
                repeat(j) { alpha = gfMulSlow(alpha, 2) }
                var s = 0
                for (c in cw) s = gfMulSlow(s, alpha) xor c
                check(s == 0) { "block $b syndrome $j" }
            }
            data.addAll(cw.subList(0, lens[b]))
        }
        var pos = 0
        fun take(nBits: Int): Int {
            var v = 0
            repeat(nBits) { v = (v shl 1) or ((data[pos / 8] shr (7 - pos % 8)) and 1); pos++ }
            return v
        }
        check(take(4) == 4) { "not byte mode" }
        val count = take(if (version >= 10) 16 else 8)
        val payload = ByteArray(count) { take(8).toByte() }
        return Result(version, mask, payload)
    }
}
