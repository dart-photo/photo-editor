package app.lumen.editor.engine

import kotlin.math.abs

/**
 * QR code encoder written from ISO/IEC 18004 (13 D6), because no library may be added: byte mode (UTF-8), error correction
 * level M, versions 1–10. Pure Kotlin so every step is unit-tested.
 */
object QrEncoder {
    const val MAX_VERSION = 10

    /** A finished symbol: [modules] is row-major, true = dark. */
    class Qr(val version: Int, val mask: Int, val size: Int, val modules: BooleanArray) {
        fun get(x: Int, y: Int): Boolean = modules[y * size + x]
    }

    // Level M block layout per version: EC codewords per block and the data length of each block (ISO table 9).
    private val EC_PER_BLOCK = intArrayOf(10, 16, 26, 18, 24, 16, 18, 22, 22, 26)
    private val BLOCKS: Array<IntArray> = arrayOf(
        intArrayOf(16), intArrayOf(28), intArrayOf(44), intArrayOf(32, 32), intArrayOf(43, 43),
        IntArray(4) { 27 }, IntArray(4) { 31 }, intArrayOf(38, 38, 39, 39), intArrayOf(36, 36, 36, 37, 37),
        intArrayOf(43, 43, 43, 43, 44),
    )
    private val ALIGN: Array<IntArray> = arrayOf(
        intArrayOf(), intArrayOf(6, 18), intArrayOf(6, 22), intArrayOf(6, 26), intArrayOf(6, 30), intArrayOf(6, 34),
        intArrayOf(6, 22, 38), intArrayOf(6, 24, 42), intArrayOf(6, 26, 46), intArrayOf(6, 28, 50),
    )

    // GF(256) with the QR field polynomial x^8 + x^4 + x^3 + x^2 + 1 (0x11D); exp is doubled so products need no modulo.
    private val EXP = IntArray(512)
    private val LOG = IntArray(256)

    init {
        var x = 1
        for (i in 0 until 255) {
            EXP[i] = x
            LOG[x] = i
            x = x shl 1
            if (x and 0x100 != 0) x = x xor 0x11D
        }
        for (i in 255 until 512) EXP[i] = EXP[i - 255]
    }

    fun gfExp(i: Int): Int = EXP[((i % 255) + 255) % 255]
    fun gfLog(v: Int): Int { require(v in 1..255); return LOG[v] }
    fun gfMul(a: Int, b: Int): Int = if (a == 0 || b == 0) 0 else EXP[LOG[a] + LOG[b]]

    fun dataCapacityCodewords(version: Int): Int = BLOCKS[version - 1].sum()
    fun totalCodewords(version: Int): Int = dataCapacityCodewords(version) + EC_PER_BLOCK[version - 1] * BLOCKS[version - 1].size

    private fun countBits(version: Int) = if (version <= 9) 8 else 16

    /** Largest byte payload for [version] at level M. */
    fun capacity(version: Int): Int = (dataCapacityCodewords(version) * 8 - 4 - countBits(version)) / 8

    /** Smallest version that holds [bytes] bytes, or null when even version 10 is too small. */
    fun versionFor(bytes: Int): Int? = (1..MAX_VERSION).firstOrNull { capacity(it) >= bytes }

    /** EC codewords for [data]: the remainder of data(x)·x^ec divided by the generator Π (x − α^i), i < ec. */
    fun reedSolomon(data: IntArray, ec: Int): IntArray {
        // Generator coefficients, highest degree first without the leading 1.
        var gen = intArrayOf(1)
        for (i in 0 until ec) {
            val next = IntArray(gen.size + 1)
            for (j in gen.indices) {
                next[j] = next[j] xor gen[j]
                next[j + 1] = next[j + 1] xor gfMul(gen[j], EXP[i])
            }
            gen = next
        }
        val rem = IntArray(ec)
        for (d in data) {
            val factor = d xor rem[0]
            System.arraycopy(rem, 1, rem, 0, ec - 1)
            rem[ec - 1] = 0
            for (j in 0 until ec) rem[j] = rem[j] xor gfMul(gen[j + 1], factor)
        }
        return rem
    }

    /** Mode indicator, count, payload, terminator, bit padding and the 0xEC / 0x11 pad codewords. */
    fun dataCodewords(data: ByteArray, version: Int): IntArray {
        val capBits = dataCapacityCodewords(version) * 8
        val bits = ArrayList<Boolean>(capBits)
        fun put(value: Int, n: Int) { for (i in n - 1 downTo 0) bits.add((value shr i) and 1 == 1) }
        put(0b0100, 4)
        put(data.size, countBits(version))
        for (b in data) put(b.toInt() and 0xFF, 8)
        require(bits.size <= capBits) { "too long for version $version" }
        put(0, minOf(4, capBits - bits.size))
        while (bits.size % 8 != 0) bits.add(false)
        val out = IntArray(capBits / 8)
        var k = 0
        while (k * 8 < bits.size) {
            var v = 0
            for (i in 0 until 8) v = (v shl 1) or (if (bits[k * 8 + i]) 1 else 0)
            out[k++] = v
        }
        var pad = 0xEC
        while (k < out.size) { out[k++] = pad; pad = if (pad == 0xEC) 0x11 else 0xEC }
        return out
    }

    /** Splits [data] into the version's blocks, adds EC to each and interleaves column by column (data first, then EC). */
    fun interleave(data: IntArray, version: Int): IntArray {
        val lens = BLOCKS[version - 1]
        val ec = EC_PER_BLOCK[version - 1]
        val blocks = ArrayList<IntArray>()
        val ecs = ArrayList<IntArray>()
        var off = 0
        for (len in lens) {
            val b = data.copyOfRange(off, off + len)
            off += len
            blocks.add(b)
            ecs.add(reedSolomon(b, ec))
        }
        val out = IntArray(totalCodewords(version))
        var k = 0
        for (i in 0 until lens.max()) for (b in blocks) if (i < b.size) out[k++] = b[i]
        for (i in 0 until ec) for (e in ecs) out[k++] = e[i]
        return out
    }

    /** 15-bit format word for level M (bits 00) and [mask]: BCH(15,5) with 0x537, XOR 0x5412. */
    fun formatBits(mask: Int): Int {
        val data = mask and 7
        var rem = data
        repeat(10) { rem = (rem shl 1) xor ((rem ushr 9) * 0x537) }
        return ((data shl 10) or (rem and 0x3FF)) xor 0x5412
    }

    /** 18-bit version word: BCH(18,6) with 0x1F25. */
    fun versionBits(version: Int): Int {
        var rem = version
        repeat(12) { rem = (rem shl 1) xor ((rem ushr 11) * 0x1F25) }
        return (version shl 12) or (rem and 0xFFF)
    }

    fun encode(text: String): Qr? = encodeBytes(text.toByteArray(Charsets.UTF_8))

    /** Encodes [data]; [forceVersion] / [forceMask] are for tests. Null when it does not fit. */
    fun encodeBytes(data: ByteArray, forceVersion: Int = 0, forceMask: Int = -1): Qr? {
        val version = if (forceVersion > 0) forceVersion.takeIf { it <= MAX_VERSION && capacity(it) >= data.size } else versionFor(data.size)
        version ?: return null
        val codewords = interleave(dataCodewords(data, version), version)
        val size = 17 + 4 * version
        val base = BooleanArray(size * size)
        val isFn = BooleanArray(size * size)
        drawFunctionPatterns(base, isFn, size, version)
        drawCodewords(base, isFn, size, codewords)
        val masks = if (forceMask in 0..7) listOf(forceMask) else (0..7).toList()
        var best: Qr? = null
        var bestScore = Int.MAX_VALUE
        for (mask in masks) {
            val m = base.copyOf()
            applyMask(m, isFn, size, mask)
            drawFormat(m, size, mask)
            val score = penalty(m, size)
            if (score < bestScore) { bestScore = score; best = Qr(version, mask, size, m) }
        }
        return best
    }

    private fun drawFunctionPatterns(m: BooleanArray, fn: BooleanArray, n: Int, version: Int) {
        fun set(x: Int, y: Int, dark: Boolean) { m[y * n + x] = dark; fn[y * n + x] = true }
        // Timing patterns first; finders and alignment overwrite where they cross.
        for (i in 0 until n) { set(6, i, i % 2 == 0); set(i, 6, i % 2 == 0) }
        for ((cx, cy) in listOf(3 to 3, n - 4 to 3, 3 to n - 4)) {
            for (dy in -4..4) for (dx in -4..4) {
                val x = cx + dx
                val y = cy + dy
                if (x !in 0 until n || y !in 0 until n) continue
                val d = maxOf(abs(dx), abs(dy))
                // Rings: dark 3×3 core, light ring, dark ring, light separator.
                set(x, y, d != 2 && d != 4)
            }
        }
        val a = ALIGN[version - 1]
        for (i in a.indices) for (j in a.indices) {
            // The three corners already hold finders.
            if ((i == 0 && j == 0) || (i == 0 && j == a.size - 1) || (i == a.size - 1 && j == 0)) continue
            for (dy in -2..2) for (dx in -2..2) set(a[i] + dx, a[j] + dy, maxOf(abs(dx), abs(dy)) != 1)
        }
        // Reserve the format areas (written per mask later) and the dark module.
        drawFormat(m, n, 0, fn)
        if (version >= 7) {
            val bits = versionBits(version)
            for (i in 0 until 18) {
                val bit = (bits shr i) and 1 == 1
                val p = n - 11 + i % 3
                val q = i / 3
                set(p, q, bit)
                set(q, p, bit)
            }
        }
    }

    private fun drawFormat(m: BooleanArray, n: Int, mask: Int, fn: BooleanArray? = null) {
        val bits = formatBits(mask)
        fun set(x: Int, y: Int, dark: Boolean) { m[y * n + x] = dark; if (fn != null) fn[y * n + x] = true }
        fun bit(i: Int) = (bits shr i) and 1 == 1
        // Copy 1 around the top-left finder.
        for (i in 0..5) set(8, i, bit(i))
        set(8, 7, bit(6))
        set(8, 8, bit(7))
        set(7, 8, bit(8))
        for (i in 9..14) set(14 - i, 8, bit(i))
        // Copy 2 split under the top-right finder and beside the bottom-left one.
        for (i in 0..7) set(n - 1 - i, 8, bit(i))
        for (i in 8..14) set(8, n - 15 + i, bit(i))
        set(8, n - 8, true)
    }

    /** Fills the non-function modules in the two-column zigzag from the bottom-right, skipping the vertical timing column. */
    private fun drawCodewords(m: BooleanArray, fn: BooleanArray, n: Int, cw: IntArray) {
        var i = 0
        val total = cw.size * 8
        var right = n - 1
        while (right >= 1) {
            if (right == 6) right = 5
            val upward = ((right + 1) and 2) == 0
            for (vert in 0 until n) {
                val y = if (upward) n - 1 - vert else vert
                for (j in 0..1) {
                    val x = right - j
                    if (fn[y * n + x]) continue
                    // Remainder bits past the last codeword stay light.
                    if (i < total) {
                        m[y * n + x] = (cw[i ushr 3] shr (7 - (i and 7))) and 1 == 1
                        i++
                    }
                }
            }
            right -= 2
        }
    }

    private fun maskHit(mask: Int, x: Int, y: Int): Boolean = when (mask) {
        0 -> (x + y) % 2 == 0
        1 -> y % 2 == 0
        2 -> x % 3 == 0
        3 -> (x + y) % 3 == 0
        4 -> (x / 3 + y / 2) % 2 == 0
        5 -> x * y % 2 + x * y % 3 == 0
        6 -> (x * y % 2 + x * y % 3) % 2 == 0
        else -> ((x + y) % 2 + x * y % 3) % 2 == 0
    }

    private fun applyMask(m: BooleanArray, fn: BooleanArray, n: Int, mask: Int) {
        for (y in 0 until n) for (x in 0 until n) if (!fn[y * n + x] && maskHit(mask, x, y)) m[y * n + x] = !m[y * n + x]
    }

    private val FINDER_A = booleanArrayOf(true, false, true, true, true, false, true, false, false, false, false)
    private val FINDER_B = booleanArrayOf(false, false, false, false, true, false, true, true, true, false, true)

    /** The four penalty rules N1 (runs), N2 (2×2 blocks), N3 (finder-like 1011101 + 4 light), N4 (dark balance). */
    fun penaltyParts(m: BooleanArray, n: Int): IntArray {
        var p1 = 0
        var p2 = 0
        var p3 = 0
        for (line in 0 until n) for (horizontal in listOf(true, false)) {
            fun at(i: Int) = if (horizontal) m[line * n + i] else m[i * n + line]
            var run = 1
            for (i in 1..n) {
                if (i < n && at(i) == at(i - 1)) run++ else {
                    if (run >= 5) p1 += 3 + (run - 5)
                    run = 1
                }
            }
            for (i in 0..n - 11) {
                var a = true
                var b = true
                for (k in 0 until 11) {
                    if (at(i + k) != FINDER_A[k]) a = false
                    if (at(i + k) != FINDER_B[k]) b = false
                }
                if (a) p3 += 40
                if (b) p3 += 40
            }
        }
        for (y in 0 until n - 1) for (x in 0 until n - 1) {
            val c = m[y * n + x]
            if (c == m[y * n + x + 1] && c == m[(y + 1) * n + x] && c == m[(y + 1) * n + x + 1]) p2 += 3
        }
        val dark = m.count { it }
        val p4 = 10 * (abs(dark * 100 / (n * n) - 50) / 5)
        return intArrayOf(p1, p2, p3, p4)
    }

    fun penalty(m: BooleanArray, n: Int): Int = penaltyParts(m, n).sum()

    fun pixelSide(qr: Qr, module: Int, quiet: Int): Int = (qr.size + 2 * quiet) * module

    /** ARGB pixels of [qr] with a [quiet]-module light border, [module] px per module. */
    fun toPixels(qr: Qr, module: Int, quiet: Int, fg: Int, bg: Int): IntArray {
        val side = pixelSide(qr, module, quiet)
        val px = IntArray(side * side) { bg }
        for (y in 0 until qr.size) for (x in 0 until qr.size) {
            if (!qr.get(x, y)) continue
            val x0 = (x + quiet) * module
            val y0 = (y + quiet) * module
            for (dy in 0 until module) {
                val row = (y0 + dy) * side
                for (dx in 0 until module) px[row + x0 + dx] = fg
            }
        }
        return px
    }
}
