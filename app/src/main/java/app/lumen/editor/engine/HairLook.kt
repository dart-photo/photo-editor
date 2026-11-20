package app.lumen.editor.engine

import app.lumen.editor.model.EditState

/** Kotlin mirror of the hair block of the develop shader (same maths), for tests. Filled in by batch 13 task 2. */
object HairLook {
    /** True when the hair block has anything to do: a mask and a colour amount or gloss above 0. */
    fun isActive(s: EditState): Boolean {
        val h = s.hair
        fun pos(v: Float) = !v.isNaN() && v > 0f
        return h.maskId != null && (pos(h.amount) || pos(h.gloss))
    }

    /** 0 solid, 1 gradient, 2 rainbow. */
    fun modeCode(mode: String) = when (mode) { "gradient" -> 1; "rainbow" -> 2; else -> 0 }
}
