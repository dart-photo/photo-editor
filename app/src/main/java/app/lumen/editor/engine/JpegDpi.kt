package app.lumen.editor.engine

/** Writes the print resolution into a JPEG's JFIF header, so print shops and Word size an ID photo correctly. Pure. */
object JpegDpi {
    /**
     * A copy of [jpeg] whose APP0 JFIF segment says [dpi] dots per inch (units = 1). A JFIF segment is inserted right after
     * SOI when the file has none; anything that is not a JPEG comes back unchanged.
     */
    fun withDpi(jpeg: ByteArray, dpi: Int): ByteArray {
        if (jpeg.size < 4 || (jpeg[0].toInt() and 255) != 0xFF || (jpeg[1].toInt() and 255) != 0xD8) return jpeg
        val d = dpi.coerceIn(1, 65535)
        val hasJfif = jpeg.size >= 18 && (jpeg[2].toInt() and 255) == 0xFF && (jpeg[3].toInt() and 255) == 0xE0 &&
            jpeg[6] == 'J'.code.toByte() && jpeg[7] == 'F'.code.toByte() && jpeg[8] == 'I'.code.toByte() && jpeg[9] == 'F'.code.toByte() && jpeg[10].toInt() == 0
        val out = if (hasJfif) {
            jpeg.copyOf()
        } else {
            // APP0, length 16, "JFIF\0", version 1.01, then units / densities / no thumbnail (filled below).
            val seg = byteArrayOf(0xFF.toByte(), 0xE0.toByte(), 0, 16, 0x4A, 0x46, 0x49, 0x46, 0, 1, 1, 0, 0, 0, 0, 0, 0, 0)
            jpeg.copyOfRange(0, 2) + seg + jpeg.copyOfRange(2, jpeg.size)
        }
        out[13] = 1
        out[14] = (d shr 8).toByte()
        out[15] = d.toByte()
        out[16] = (d shr 8).toByte()
        out[17] = d.toByte()
        return out
    }
}
