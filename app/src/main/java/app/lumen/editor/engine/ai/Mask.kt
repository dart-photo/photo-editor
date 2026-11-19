package app.lumen.editor.engine.ai

/** 8-bit alpha mask, row-major, [width] × [height]; 255 = subject. Laid out like the SOURCE image (sampled in source uv). */
class Mask(val width: Int, val height: Int, val alpha: ByteArray) {
    init {
        require(width > 0 && height > 0 && alpha.size == width * height) { "bad mask size" }
    }
}
