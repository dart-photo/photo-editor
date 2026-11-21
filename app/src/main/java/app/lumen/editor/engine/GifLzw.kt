package app.lumen.editor.engine

/** GIF variable-length LZW (GIF89a appendix F): LSB-first codes, clear / end codes, 12-bit limit. Pure. */
object GifLzw {
    private const val MAX_CODES = 4096
    private const val HASH_SIZE = 8192    // power of two, about twice the code count, for short probe chains

    /** Raw LZW bytes (not yet split into 255-byte sub-blocks) for palette [indices]; [minCodeSize] is 2..8. */
    fun encode(indices: ByteArray, minCodeSize: Int): ByteArray {
        require(minCodeSize in 2..8)
        val out = java.io.ByteArrayOutputStream(indices.size / 2 + 16)
        val clear = 1 shl minCodeSize
        val end = clear + 1
        // Open addressing: key = prefix code << 8 | next index, value = its code.
        val keys = IntArray(HASH_SIZE)
        val values = IntArray(HASH_SIZE)
        var codeSize = minCodeSize + 1
        var next = clear + 2
        var bitBuf = 0L
        var bits = 0

        fun emit(code: Int) {
            bitBuf = bitBuf or (code.toLong() shl bits)
            bits += codeSize
            while (bits >= 8) {
                out.write((bitBuf and 255).toInt())
                bitBuf = bitBuf ushr 8
                bits -= 8
            }
            // The decoder lags one entry behind, so the width grows once the next free code no longer fits.
            if (codeSize < 12 && next >= (1 shl codeSize)) codeSize++
        }

        fun reset() {
            keys.fill(-1)
            codeSize = minCodeSize + 1
            next = clear + 2
        }

        reset()
        emit(clear)
        if (indices.isNotEmpty()) {
            var prefix = indices[0].toInt() and 255
            for (i in 1 until indices.size) {
                val k = indices[i].toInt() and 255
                val key = (prefix shl 8) or k
                var h = (key * -0x61c88647) ushr (32 - 13)    // Fibonacci hashing into 2^13 slots
                var found = -1
                while (keys[h] != -1) {
                    if (keys[h] == key) { found = values[h]; break }
                    h = (h + 1) and (HASH_SIZE - 1)
                }
                if (found >= 0) {
                    prefix = found
                    continue
                }
                emit(prefix)
                if (next < MAX_CODES) {
                    keys[h] = key
                    values[h] = next++
                } else {
                    // Table full: start over so the codes keep adapting to the picture.
                    emit(clear)
                    reset()
                }
                prefix = k
            }
            emit(prefix)
        }
        emit(end)
        if (bits > 0) out.write((bitBuf and 255).toInt())
        return out.toByteArray()
    }
}
