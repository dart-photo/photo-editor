package app.lumen.editor.engine

import app.lumen.editor.model.ImageLayer
import app.lumen.editor.model.Layer
import app.lumen.editor.model.PaintLayer
import app.lumen.editor.model.ShapeLayer
import app.lumen.editor.model.TextLayer
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Pure geometry for overlay layers, kept free of Android types so it is unit-testable. */
object LayerMath {
    /** Half extents (hw, hh) of a layer, normalised to output width and height. */
    data class Extent(val hw: Float, val hh: Float)

    private const val SNAP_DEG = 3f

    /** Largest sticker outline, as a fraction of the image's long side. */
    const val MAX_OUTLINE = 0.15f

    /** [layer] with "Sau chủ thể" set to [on]; freehand paint covers the whole output, so it stays as it is. */
    fun withBehind(layer: Layer, on: Boolean): Layer = when (layer) {
        is TextLayer -> layer.copy(behindSubject = on)
        is ImageLayer -> layer.copy(behindSubject = on)
        is ShapeLayer -> layer.copy(behindSubject = on)
        is PaintLayer -> layer
    }

    private fun fix(v: Float, lo: Float, hi: Float, default: Float): Float =
        if (v.isNaN()) default else v.coerceIn(lo, hi)

    fun clamp(layer: Layer): Layer = clampPose(layer).let {
        withBlend(it, ShapeMath.blendOrNormal(it.blend), LayerMask.nameOrNone(it.mask), fix(it.maskFeather, 0f, 0.5f, 0f))
    }

    private fun withBlend(layer: Layer, blend: String, mask: String, feather: Float): Layer = when (layer) {
        is TextLayer -> layer.copy(blend = blend, mask = mask, maskFeather = feather)
        is ImageLayer -> layer.copy(blend = blend, mask = mask, maskFeather = feather)
        is PaintLayer -> layer.copy(blend = blend, mask = mask, maskFeather = feather)
        is ShapeLayer -> layer.copy(blend = blend, mask = mask, maskFeather = feather)
    }

    private fun clampPose(layer: Layer): Layer = when (layer) {
        is TextLayer -> layer.copy(
            tileGap = fix(layer.tileGap, 0.02f, 0.5f, 0.15f),
            cx = fix(layer.cx, 0f, 1f, 0.5f),
            cy = fix(layer.cy, 0f, 1f, 0.5f),
            scale = fix(layer.scale, 0.02f, 0.5f, 0.08f),
            rotation = if (layer.rotation.isNaN()) 0f else layer.rotation,
            opacity = fix(layer.opacity, 0f, 1f, 1f),
        )
        is ImageLayer -> layer.copy(
            outlineWidth = fix(layer.outlineWidth, 0f, MAX_OUTLINE, 0f),
            cx = fix(layer.cx, 0f, 1f, 0.5f),
            cy = fix(layer.cy, 0f, 1f, 0.5f),
            scale = fix(layer.scale, 0.05f, 3f, 0.4f),
            rotation = if (layer.rotation.isNaN()) 0f else layer.rotation,
            opacity = fix(layer.opacity, 0f, 1f, 1f),
        )
        is PaintLayer -> layer.copy(opacity = fix(layer.opacity, 0f, 1f, 1f))
        is ShapeLayer -> layer.copy(
            cx = fix(layer.cx, 0f, 1f, 0.5f),
            cy = fix(layer.cy, 0f, 1f, 0.5f),
            scale = fix(layer.scale, 0.03f, 2f, 0.3f),
            rotation = if (layer.rotation.isNaN()) 0f else layer.rotation,
            opacity = fix(layer.opacity, 0f, 1f, 1f),
            aspect = fix(layer.aspect, 0.2f, 5f, 1f),
            strokeWidth = fix(layer.strokeWidth, 0f, 0.05f, 0f),
        )
    }

    private fun withPose(layer: Layer, cx: Float, cy: Float, scale: Float, rotation: Float): Layer = when (layer) {
        is TextLayer -> layer.copy(cx = cx, cy = cy, scale = scale, rotation = rotation)
        is ImageLayer -> layer.copy(cx = cx, cy = cy, scale = scale, rotation = rotation)
        // Paint layers cover the whole output and are not moved.
        is PaintLayer -> layer
        is ShapeLayer -> layer.copy(cx = cx, cy = cy, scale = scale, rotation = rotation)
    }

    fun move(layer: Layer, dx: Float, dy: Float): Layer =
        clamp(withPose(layer, layer.cx + dx, layer.cy + dy, layer.scale, layer.rotation))

    fun transform(layer: Layer, zoom: Float, rotateDeg: Float): Layer {
        var rot = (layer.rotation + rotateDeg) % 360f
        if (rot < 0f) rot += 360f
        // Snap so a user can land exactly on a right angle.
        for (target in floatArrayOf(0f, 90f, 180f, 270f, 360f)) {
            if (abs(rot - target) <= SNAP_DEG) rot = target % 360f
        }
        return clamp(withPose(layer, layer.cx, layer.cy, layer.scale * zoom, rot))
    }

    fun hitTest(layers: List<Layer>, x: Float, y: Float, aspect: Float, extent: (Layer) -> Extent): String? {
        for (i in layers.indices.reversed()) {
            val l = layers[i]
            // Paint layers are edited with the brush tool, never picked by a tap.
            if (l is PaintLayer) continue
            // Work in units of the output height so the layer's box is not skewed by the aspect ratio.
            val dx = (x - l.cx) * aspect
            val dy = y - l.cy
            val a = Math.toRadians(l.rotation.toDouble())
            val c = cos(a).toFloat()
            val s = sin(a).toFloat()
            val lx = dx * c + dy * s
            val ly = -dx * s + dy * c
            val e = extent(l)
            if (abs(lx) <= e.hw * aspect && abs(ly) <= e.hh) return l.id
        }
        return null
    }

    fun reorder(layers: List<Layer>, id: String, toIndex: Int): List<Layer> {
        val item = layers.firstOrNull { it.id == id } ?: return layers
        val rest = layers.filter { it.id != id }
        return rest.toMutableList().apply { add(toIndex.coerceIn(0, rest.size), item) }
    }

    fun replace(layers: List<Layer>, layer: Layer): List<Layer> =
        if (layers.any { it.id == layer.id }) layers.map { if (it.id == layer.id) layer else it } else layers + layer
}
