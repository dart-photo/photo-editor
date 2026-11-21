package app.lumen.editor.engine

/** Minimal GIF89a reader for tests: header, logical screen, loop count, frames with delays and ARGB pixels. */
object GifTestDecoder {
    class Frame(val width: Int, val height: Int, val delayCs: Int, val palette: IntArray, val indices: IntArray) {
        val argb get() = IntArray(indices.size) { palette[indices[it]] }
    }

    class Gif(val signature: String, val width: Int, val height: Int, val loop: Int?, val frames: List<Frame>)

    fun decode(bytes: ByteArray): Gif {
        var p = 0
        fun u8() = bytes[p++].toInt() and 255
        fun u16() = u8() or (u8() shl 8)
        fun table(size: Int) = IntArray(size) { (0xFF shl 24) or (u8() shl 16) or (u8() shl 8) or u8() }
        fun subBlocks(): ByteArray {
            val out = java.io.ByteArrayOutputStream()
            while (true) {
                val n = u8()
                if (n == 0) return out.toByteArray()
                out.write(bytes, p, n)
                p += n
            }
        }
        val sig = String(bytes, 0, 6, Charsets.US_ASCII)
        p = 6
        val w = u16()
        val h = u16()
        val packed = u8()
        u8(); u8()
        val global = if (packed and 0x80 != 0) table(1 shl ((packed and 7) + 1)) else null
        var loop: Int? = null
        var delay = 0
        val frames = mutableListOf<Frame>()
        loop@ while (p < bytes.size) {
            when (u8()) {
                0x21 -> when (u8()) {
                    0xF9 -> {
                        val data = subBlocks()
                        delay = (data[1].toInt() and 255) or ((data[2].toInt() and 255) shl 8)
                    }
                    0xFF -> {
                        val id = subBlocks()
                        // The NETSCAPE id block is followed by the loop count block; subBlocks read both together.
                        if (String(id, 0, 11, Charsets.US_ASCII) == "NETSCAPE2.0") loop = (id[12].toInt() and 255) or ((id[13].toInt() and 255) shl 8)
                    }
                    else -> subBlocks()
                }
                0x2C -> {
                    u16(); u16()
                    val fw = u16()
                    val fh = u16()
                    val fp = u8()
                    val palette = if (fp and 0x80 != 0) table(1 shl ((fp and 7) + 1)) else global ?: error("no palette")
                    val minCode = u8()
                    val idx = lzwDecode(subBlocks(), minCode, fw * fh)
                    frames += Frame(fw, fh, delay, palette, idx)
                }
                0x3B -> break@loop
                else -> error("bad block at ${p - 1}")
            }
        }
        return Gif(sig, w, h, loop, frames)
    }

    /** Standard GIF LZW decoder (LSB-first codes, clear / end codes, 12-bit limit). */
    fun lzwDecode(data: ByteArray, minCodeSize: Int, count: Int): IntArray {
        val clear = 1 shl minCodeSize
        val end = clear + 1
        val prefix = IntArray(4096)
        val suffix = IntArray(4096)
        val length = IntArray(4096)
        for (i in 0 until clear) { suffix[i] = i; length[i] = 1 }
        val out = IntArray(count)
        var n = 0
        var codeSize = minCodeSize + 1
        var next = clear + 2
        var prev = -1
        var bitBuf = 0L
        var bits = 0
        var pos = 0
        fun firstOf(code: Int): Int { var c = code; while (length[c] > 1) c = prefix[c]; return suffix[c] }
        fun write(code: Int) {
            val len = length[code]
            var c = code
            for (k in len - 1 downTo 0) {
                if (n + k < count) out[n + k] = suffix[c]
                c = prefix[c]
            }
            n += len
        }
        while (true) {
            while (bits < codeSize) {
                if (pos >= data.size) error("ran out of data")
                bitBuf = bitBuf or ((data[pos++].toLong() and 255) shl bits)
                bits += 8
            }
            val code = (bitBuf and ((1L shl codeSize) - 1)).toInt()
            bitBuf = bitBuf ushr codeSize
            bits -= codeSize
            when {
                code == clear -> { codeSize = minCodeSize + 1; next = clear + 2; prev = -1 }
                code == end -> break
                prev == -1 -> { write(code); prev = code }
                else -> {
                    val first = if (code < next) firstOf(code) else firstOf(prev)
                    if (next < 4096) {
                        prefix[next] = prev; suffix[next] = first; length[next] = length[prev] + 1
                        next++
                        if (next == (1 shl codeSize) && codeSize < 12) codeSize++
                    }
                    require(code < next) { "code $code beyond table $next" }
                    write(code)
                    prev = code
                }
            }
        }
        require(n == count) { "decoded $n of $count" }
        return out
    }
}
