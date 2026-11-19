package app.lumen.editor.engine

import android.graphics.Bitmap
import app.lumen.editor.model.CloneState

/** Applies clone/heal strokes to a copy of the source; the source itself is never touched so undo is just re-patching. */
object ClonePatch {
    fun apply(source: Bitmap, clone: CloneState): Bitmap {
        if (clone.strokes.isEmpty()) return source
        val out = source.copy(Bitmap.Config.ARGB_8888, true) ?: return source
        val w = out.width
        val h = out.height
        val px = IntArray(w * h)
        out.getPixels(px, 0, w, 0, 0, w, h)
        CloneMath.apply(px, w, h, clone.strokes)
        out.setPixels(px, 0, w, 0, 0, w, h)
        return out
    }
}
