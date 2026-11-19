package app.lumen.editor.engine.ai

import android.graphics.Bitmap

/** Turns a photo into a subject mask with one of the bundled models (06 §6.1). Stub: Task 1 fills it. */
object Segmenter {
    /** Runs the model for [mode] ("subject" | "portrait") on [source]; the mask has the model's resolution scaled to the source aspect. */
    suspend fun segment(runner: ModelRunner, source: Bitmap, mode: String): Mask = Mask(1, 1, byteArrayOf(-1))
}
