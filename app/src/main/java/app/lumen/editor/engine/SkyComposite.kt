package app.lumen.editor.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import app.lumen.editor.model.SkyReplace

/**
 * Sky replacement on bitmaps: places the (already graded) sky plate on the output frame, then hands the pixels to
 * [SkyMath.compose]. [photo] is the edited render, [alpha] the sky mask pushed through the same geometry (grey render,
 * red channel = sky), both at the output size. Returns a new mutable opaque bitmap; inputs are not recycled.
 */
object SkyComposite {
    fun compose(photo: Bitmap, skyPlate: Bitmap, alpha: Bitmap, sky: SkyReplace, oldSky: SkyMath.Profile): Bitmap {
        val w = photo.width
        val h = photo.height
        val a = FloatArray(w * h)
        val alphaPx = IntArray(w * h)
        val scaledAlpha = if (alpha.width == w && alpha.height == h) alpha else Bitmap.createScaledBitmap(alpha, w, h, true)
        scaledAlpha.getPixels(alphaPx, 0, w, 0, 0, w, h)
        if (scaledAlpha !== alpha) scaledAlpha.recycle()
        for (i in a.indices) a[i] = (alphaPx[i] shr 16 and 255) / 255f
        val byteAlpha = ByteArray(w * h) { (a[it] * 255f + 0.5f).toInt().toByte() }
        val skyline = SkyMath.skyline(byteAlpha, w, h)
        // Skyline softness: a light blur of the alpha (0 .. ~0.6 % of the short side).
        val r = (sky.feather.coerceIn(0f, 1f) * kotlin.math.min(w, h) * 0.006f).toInt()
        val soft = if (r > 0) SkyMath.blur(a, w, h, r) else a

        val placed = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val rect = SkyMath.placement(skyPlate.width, skyPlate.height, w, h, skyline, sky.scale, sky.x, sky.y)
        val m = Matrix().apply {
            setScale((rect[2] - rect[0]) / skyPlate.width, (rect[3] - rect[1]) / skyPlate.height)
            postTranslate(rect[0], rect[1])
            if (sky.flipH) postScale(-1f, 1f, w / 2f, h / 2f)
        }
        Canvas(placed).drawBitmap(skyPlate, m, Paint(Paint.FILTER_BITMAP_FLAG))
        val skyPx = IntArray(w * h)
        placed.getPixels(skyPx, 0, w, 0, 0, w, h)
        placed.recycle()
        val photoPx = IntArray(w * h)
        photo.getPixels(photoPx, 0, w, 0, 0, w, h)

        val newProfile = SkyMath.profile(skyPx, w, h, byteAlpha)
        val grade = SkyMath.grade(newProfile, oldSky, sky.match)
        val out = SkyMath.compose(photoPx, skyPx, soft, w, h, grade, newProfile, skyline, sky.match)
        // Mutable: layers, frames and the cutout background draw on it afterwards.
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { setPixels(out, 0, w, 0, 0, w, h) }
    }

    /** Light of the photo's own sky (under [mask], 255 = sky), for the exposure part of the match. */
    fun oldSkyProfile(photo: Bitmap, mask: app.lumen.editor.engine.ai.Mask): SkyMath.Profile {
        val w = mask.width
        val h = mask.height
        val scaled = if (photo.width == w && photo.height == h) photo else Bitmap.createScaledBitmap(photo, w, h, true)
        val px = IntArray(w * h)
        scaled.getPixels(px, 0, w, 0, 0, w, h)
        if (scaled !== photo) scaled.recycle()
        return SkyMath.profile(px, w, h, mask.alpha)
    }
}
