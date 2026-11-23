package app.lumen.editor.engine

import kotlin.math.roundToInt

/** Beat effects drawn on a finished ARGB frame: RGB split (red from the right, blue from the left) and a white flash. */
object BeatFxPixels {
    fun apply(px: IntArray, w: Int, h: Int, fx: BeatFx) {
        val d = (fx.rgbSplit * w).roundToInt()
        if (d != 0) {
            val row = IntArray(w)
            for (y in 0 until h) {
                val o = y * w
                System.arraycopy(px, o, row, 0, w)
                for (x in 0 until w) {
                    val r = row[(x + d).coerceIn(0, w - 1)] and 0x00FF0000
                    val b = row[(x - d).coerceIn(0, w - 1)] and 0x000000FF
                    px[o + x] = (row[x] and 0xFF00FF00.toInt()) or r or b
                }
            }
        }
        val f = fx.flash.coerceIn(0f, 1f)
        if (f > 0f) {
            for (i in px.indices) {
                val c = px[i]
                val r = c shr 16 and 0xFF; val g = c shr 8 and 0xFF; val b = c and 0xFF
                px[i] = (c and 0xFF000000.toInt()) or
                    ((r + (255 - r) * f).roundToInt() shl 16) or ((g + (255 - g) * f).roundToInt() shl 8) or (b + (255 - b) * f).roundToInt()
            }
        }
    }
}
