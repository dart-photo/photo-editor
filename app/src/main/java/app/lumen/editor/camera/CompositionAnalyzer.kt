package app.lumen.editor.camera

import android.graphics.Bitmap
import app.lumen.editor.engine.Geometry
import app.lumen.editor.model.CropState
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Lightweight per-frame visual analyzer for the live camera composition coach.
 * Runs in < 1 ms on a 24×24 downsampled frame so the viewfinder stays smooth at full frame rate,
 * with zero extra model downloads.
 */
object CompositionAnalyzer {
    const val GRID = 24

    data class FrameMetrics(
        val saliency: FloatArray,
        val gridW: Int,
        val gridH: Int,
        val skyFraction: Float,
        val horizonY: Float?,
        val avgLuma: Float = 0.5f,
        val warmSkyRatio: Float = 0f,
        val greenRatio: Float = 0f,
        val warmSubjectRatio: Float = 0f,
    )

    /**
     * Pluggable interface for an optional GAIC / aesthetic-cropping ONNX model pack.
     * When installed, its recommendation blends into [CompositionCoach.SceneSignals.modelHint].
     */
    interface ModelScorer {
        fun recommend(frame: Bitmap): CompositionCoach.ModelRecommendation?
    }

    /** Computes saliency grid, sky coverage and estimated horizon line from [frame] in output (cropped) coordinates. */
    fun analyzeFrame(frame: Bitmap): FrameMetrics {
        val small = if (frame.width != GRID || frame.height != GRID) {
            Bitmap.createScaledBitmap(frame, GRID, GRID, true)
        } else frame
        val pixels = IntArray(GRID * GRID)
        small.getPixels(pixels, 0, GRID, 0, 0, GRID, GRID)
        if (small !== frame) small.recycle()

        val luma = FloatArray(GRID * GRID)
        val sat = FloatArray(GRID * GRID)
        val skyMask = FloatArray(GRID * GRID)
        var rSum = 0f; var gSum = 0f; var bSum = 0f; var lumaSum = 0f
        var warmSkyCount = 0; var greenCount = 0; var warmSubjectCount = 0
        for (i in pixels.indices) {
            val c = pixels[i]
            val r = ((c shr 16) and 0xFF) / 255f
            val g = ((c shr 8) and 0xFF) / 255f
            val b = (c and 0xFF) / 255f
            val l = 0.299f * r + 0.587f * g + 0.114f * b
            luma[i] = l
            lumaSum += l
            val mx = max(r, max(g, b))
            val mn = min(r, min(g, b))
            val sVal = if (mx > 1e-4f) (mx - mn) / mx else 0f
            sat[i] = sVal
            rSum += r; gSum += g; bSum += b
            val yRow = i / GRID
            // Sky-like colour prior: bright & relatively cool/blue or low-saturation overcast.
            val isBlueSky = b >= r * 1.02f && b >= 0.35f && g >= r * 0.90f
            val isBrightSky = l >= 0.62f && sVal <= 0.28f
            val isWarmSky = yRow < GRID / 2 && r > b * 1.28f && r >= 0.50f && g >= 0.28f && sVal >= 0.22f
            if (isWarmSky) warmSkyCount++
            if (g > r * 1.08f && g > b * 1.08f && sVal >= 0.18f && l >= 0.16f) greenCount++
            if (yRow >= GRID / 4 && r > b * 1.25f && r >= 0.42f && g >= 0.22f && sVal >= 0.28f) warmSubjectCount++
            skyMask[i] = if (isBlueSky || isBrightSky || isWarmSky) 1f else 0f
        }
        val n = pixels.size.toFloat()
        val rMean = rSum / n; val gMean = gSum / n; val bMean = bSum / n
        val avgLuma = lumaSum / n
        val warmSkyRatio = warmSkyCount / (n * 0.5f)
        val greenRatio = greenCount / n
        val warmSubjectRatio = warmSubjectCount / (n * 0.75f)

        // Gradient + colour-contrast saliency map.
        val sal = FloatArray(GRID * GRID)
        var maxSal = 1e-4f
        val rowSky = FloatArray(GRID)
        val rowEdge = FloatArray(GRID)
        for (y in 0 until GRID) {
            var rSky = 0f
            var rEdge = 0f
            for (x in 0 until GRID) {
                val idx = y * GRID + x
                val c = pixels[idx]
                val r = ((c shr 16) and 0xFF) / 255f
                val g = ((c shr 8) and 0xFF) / 255f
                val b = (c and 0xFF) / 255f
                val lx = if (x + 1 < GRID) abs(luma[idx] - luma[idx + 1]) else 0f
                val ly = if (y + 1 < GRID) abs(luma[idx] - luma[idx + GRID]) else 0f
                val edge = lx + ly
                val colorContrast = abs(r - rMean) + abs(g - gMean) + abs(b - bMean)
                val centerBias = 1f - (abs(x / (GRID - 1f) - 0.5f) + abs(y / (GRID - 1f) - 0.5f)) * 0.35f
                val v = (edge * 0.62f + colorContrast * 0.38f) * centerBias
                sal[idx] = v
                if (v > maxSal) maxSal = v
                rSky += skyMask[idx]
                rEdge += ly
            }
            rowSky[y] = rSky / GRID
            rowEdge[y] = rEdge / GRID
        }
        for (i in sal.indices) sal[i] = (sal[i] / maxSal).coerceIn(0f, 1f)

        // Connected sky coverage starting from the top rows.
        var skyRows = 0
        var skyWeight = 0f
        for (y in 0 until GRID) {
            if (rowSky[y] >= 0.48f) {
                skyRows = y + 1
                skyWeight += rowSky[y]
            } else if (y >= 1) {
                break
            }
        }
        val skyFraction = skyWeight / GRID
        var horizonY: Float? = null
        if (skyRows in 2 until GRID - 2) {
            // Refine horizon line to the strongest horizontal edge within ±2 rows of the sky transition.
            val lo = max(1, skyRows - 2)
            val hi = min(GRID - 2, skyRows + 2)
            var bestRow = skyRows
            var bestScore = -1f
            for (y in lo..hi) {
                if (rowEdge[y] > bestScore) { bestScore = rowEdge[y]; bestRow = y }
            }
            horizonY = (bestRow + 0.5f) / GRID
        }

        return FrameMetrics(
            saliency = sal,
            gridW = GRID,
            gridH = GRID,
            skyFraction = skyFraction,
            horizonY = horizonY,
            avgLuma = avgLuma,
            warmSkyRatio = warmSkyRatio,
            greenRatio = greenRatio,
            warmSubjectRatio = warmSubjectRatio,
        )
    }

    /** Converts MediaPipe face landmark arrays (x,y pairs in source pixels/uv) into normalised output boxes + eyeY. */
    fun facesToBoxes(
        faces: List<FloatArray>,
        fw: Int,
        fh: Int,
        crop: CropState,
    ): Pair<List<CompositionCoach.NormRect>, Float?> {
        if (faces.isEmpty() || fw <= 0 || fh <= 0) return emptyList<CompositionCoach.NormRect>() to null
        val boxes = ArrayList<CompositionCoach.NormRect>(faces.size)
        var primaryEyeY: Float? = null
        var bestArea = -1f
        for (pts in faces) {
            var l = 1f; var t = 1f; var r = 0f; var b = 0f
            var i = 0
            while (i + 1 < pts.size) {
                val (ox, oy) = Geometry.sourceToOutput(pts[i], pts[i + 1], fw, fh, crop)
                if (ox < l) l = ox; if (ox > r) r = ox
                if (oy < t) t = oy; if (oy > b) b = oy
                i += 2
            }
            if (r > l && b > t) {
                val rect = CompositionCoach.NormRect(l, t, r, b).clamped()
                boxes.add(rect)
                if (rect.area > bestArea) {
                    bestArea = rect.area
                    // Left/right eye outer landmarks in MediaPipe Face Mesh (33, 263), fallback to box ratio.
                    primaryEyeY = if (pts.size > 263 * 2 + 1) {
                        val (_, ey1) = Geometry.sourceToOutput(pts[33 * 2], pts[33 * 2 + 1], fw, fh, crop)
                        val (_, ey2) = Geometry.sourceToOutput(pts[263 * 2], pts[263 * 2 + 1], fw, fh, crop)
                        (ey1 + ey2) / 2f
                    } else rect.top + rect.height * 0.36f
                }
            }
        }
        return boxes to primaryEyeY
    }
}
