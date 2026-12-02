package app.lumen.editor.engine

import android.graphics.Bitmap
import android.opengl.GLES30
import app.lumen.editor.model.CropState
import app.lumen.editor.model.CurvesState
import app.lumen.editor.engine.ai.Mask
import app.lumen.editor.model.EditState
import app.lumen.editor.model.LocalPoint
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Owns the GL program and textures. Every method except the volatile setters must run
 * on the GL thread. Preview and export share the same shader, so what you see is what
 * gets saved.
 */
class EditRenderer {

    @Volatile var state: EditState = EditState()

    /** While cropping, show the whole rotated canvas so the overlay can frame it. */
    @Volatile var showFullCanvas: Boolean = false

    /** Camera live beauty strengths (smooth, bright), 0..1; 0 outside the camera screen. */
    @Volatile var liveBeauty: Pair<Float, Float> = 0f to 0f

    /** Preview zoom (ViewZoom); never applied to the full-canvas crop view or to offscreen renders. */
    @Volatile var viewZoom: ViewZoom.State = ViewZoom.State()
    @Volatile var cutoutMask: Mask? = null
    // On-screen only: tint what lies outside the mask while the cutout tool is open.
    @Volatile var showCutoutMask: Boolean = false
    @Volatile var bokehField: BokehField? = null
    /** Sky masks of the state's sky regions, by MaskStore id (loaded by the view model). */
    @Volatile var skyMasks: Map<String, app.lumen.editor.engine.ai.Mask> = emptyMap()
    @Volatile var flashField: FlashField? = null
    // On-screen only: tint the area kept sharp while the bokeh brush is in use.
    @Volatile var showBokehMask: Boolean = false
    @Volatile var faceRender: FaceRender? = null
    @Volatile var makeupRender: MakeupRender? = null
    @Volatile var hairField: HairField? = null
    /** Body reshape displacement (BodyWarp layout), added to the liquify field; null = none. */
    @Volatile var bodyWarp: FloatArray? = null
    /** Hair style displacement (HairStyleWarp layout), added to the liquify field like the body; null = none. */
    @Volatile var hairWarp: FloatArray? = null
    /** Screen background around the photo (follows the app theme). */
    @Volatile var clearRgb: FloatArray = floatArrayOf(0.07f, 0.07f, 0.08f)
    // On-screen only: tint the hair while the hair brush is in use.
    @Volatile var showHairMask: Boolean = false

    @Volatile private var bitmap: Bitmap? = null
    @Volatile private var bitmapVersion = 0

    @Volatile var maxTextureSize: Int = 4096
        private set

    private var program = 0
    private val quad = GlUtil.quad()
    private val uniforms = HashMap<String, Int>()

    private var srcTex = 0
    private var curveTex = 0
    private var lutTex = 0
    private var uploadedVersion = -1
    private var srcW = 0
    private var srcH = 0
    private var uploadedCurves: CurvesState? = null
    private var uploadedLook: String? = null
    private var maskTex = 0
    private var uploadedMosaic: List<app.lumen.editor.model.Stroke>? = null
    private var uploadedMaskAspect = 0f
    private var warpTex = 0
    private var uploadedWarp: app.lumen.editor.model.WarpState? = null
    private var uploadedWarpAspect = 0f
    private var uploadedBodyWarp: FloatArray? = null
    private var uploadedHairWarp: FloatArray? = null

    fun setBitmap(b: Bitmap) {
        bitmap = b
        bitmapVersion++
    }

    /** Called from onSurfaceCreated: every GL object from a previous context is gone. */
    fun onContextCreated() {
        program = GlUtil.program(Shaders.VERTEX, Shaders.DEVELOP)
        uniforms.clear()
        srcTex = GlUtil.newTexture(mipmap = true)
        curveTex = GlUtil.newTexture(linear = false)
        lutTex = GlUtil.newTexture()
        maskTex = GlUtil.newTexture()
        warpTex = GlUtil.newTexture()
        uploadedWarp = null
        uploadedWarpAspect = 0f
        uploadedBodyWarp = null
        uploadedHairWarp = null
        uploadedMosaic = null
        uploadedMaskAspect = 0f
        uploadedVersion = -1
        uploadedCurves = null
        uploadedLook = null
        maxTextureSize = GlUtil.maxTextureSize()
        RegionUniforms.onContextCreated()
        CutoutUniforms.onContextCreated()
        BokehUniforms.onContextCreated()
        FlashUniforms.onContextCreated()
        FaceWarpUniforms.onContextCreated()
        BeautyUniforms.onContextCreated()
        MakeupUniforms.onContextCreated()
        HairUniforms.onContextCreated()
    }

    fun drawToScreen(viewW: Int, viewH: Int) {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glViewport(0, 0, viewW, viewH)
        GLES30.glClearColor(clearRgb[0], clearRgb[1], clearRgb[2], 1f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
        if (!syncSource()) return
        val s = state
        val crop = if (showFullCanvas) s.crop.fullCanvas() else s.crop
        val (outW, outH) = Geometry.outputSize(srcW, srcH, crop)
        val fit = Geometry.fit(viewW.toFloat(), viewH.toFloat(), outW.toFloat() / outH)
        val box = if (showFullCanvas) fit else ViewZoom.box(fit, viewW.toFloat(), viewH.toFloat(), viewZoom)
        // GL viewport origin is bottom-left.
        GLES30.glViewport(
            box.left.toInt(), (viewH - box.top - box.height).toInt(),
            box.width.toInt(), box.height.toInt(),
        )
        draw(s.copy(crop = crop), offscreen = false)
    }

    /**
     * Renders the current state into a new bitmap. When [fullRes] is given it replaces the
     * preview texture for this render only. Output is capped at [maxSide] on the long side.
     */
    fun renderToBitmap(fullRes: Bitmap?, maxSide: Int): Bitmap {
        check(program != 0) { "GL context not ready" }
        if (fullRes != null) {
            GlUtil.uploadBitmap(srcTex, fullRes, mipmap = true)
            srcW = fullRes.width
            srcH = fullRes.height
            uploadedVersion = -1 // force the preview bitmap back on the next frame
        } else {
            check(syncSource()) { "No image loaded" }
        }
        val s = state
        val (w, h) = Geometry.outputSize(srcW, srcH, s.crop, maxSide.coerceAtMost(maxTextureSize))

        val fbo = IntArray(1)
        GLES30.glGenFramebuffers(1, fbo, 0)
        val target = GlUtil.newTexture()
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA, w, h, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, null)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo[0])
        GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, target, 0)
        try {
            check(GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER) == GLES30.GL_FRAMEBUFFER_COMPLETE) { "FBO incomplete" }
            GLES30.glViewport(0, 0, w, h)
            draw(s, offscreen = true)
            val pixels = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder())
            GLES30.glPixelStorei(GLES30.GL_PACK_ALIGNMENT, 1)
            GLES30.glReadPixels(0, 0, w, h, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, pixels)
            pixels.position(0)
            return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { copyPixelsFromBuffer(pixels) }
        } finally {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
            GLES30.glDeleteFramebuffers(1, fbo, 0)
            GlUtil.deleteTexture(target)
        }
    }

    /**
     * Demo thumbnails: renders each of [states] on [source] (a small sample photo), without the edited photo's own masks,
     * faces, hair or body warp, then puts everything back. Runs on the GL thread like [renderToBitmap].
     */
    fun renderDemos(source: Bitmap, states: List<EditState>, maxSide: Int): List<Bitmap> {
        val keep = listOf<Any?>(state, showFullCanvas, cutoutMask, showCutoutMask, bokehField, showBokehMask, faceRender, makeupRender, hairField, bodyWarp, showHairMask, flashField, hairWarp)
        showFullCanvas = false
        cutoutMask = null; showCutoutMask = false
        bokehField = null; showBokehMask = false
        faceRender = null; makeupRender = null
        hairField = null; showHairMask = false
        bodyWarp = null
        hairWarp = null
        flashField = null
        try {
            return states.map { s ->
                state = s
                renderToBitmap(source, maxSide)
            }
        } finally {
            @Suppress("UNCHECKED_CAST")
            run {
                state = keep[0] as EditState
                showFullCanvas = keep[1] as Boolean
                cutoutMask = keep[2] as Mask?
                showCutoutMask = keep[3] as Boolean
                bokehField = keep[4] as BokehField?
                showBokehMask = keep[5] as Boolean
                faceRender = keep[6] as FaceRender?
                makeupRender = keep[7] as MakeupRender?
                hairField = keep[8] as HairField?
                bodyWarp = keep[9] as FloatArray?
                showHairMask = keep[10] as Boolean
                flashField = keep[11] as FlashField?
                hairWarp = keep[12] as FloatArray?
            }
        }
    }

    /**
     * Sky replacement passes: renders [state] on [source] (the sky plate, or the sky mask as a grey image) without the
     * edited photo's own masks, faces, makeup or hair. [keepBodyWarp] keeps the body reshape field so a mask follows the
     * photo's geometry. Everything is put back afterwards. GL thread, like [renderToBitmap].
     */
    fun renderOther(source: Bitmap, state: EditState, maxSide: Int, keepBodyWarp: Boolean): Bitmap {
        val keep = listOf<Any?>(this.state, showFullCanvas, cutoutMask, showCutoutMask, bokehField, showBokehMask, faceRender, makeupRender, hairField, bodyWarp, showHairMask)
        showFullCanvas = false
        cutoutMask = null; showCutoutMask = false
        bokehField = null; showBokehMask = false
        faceRender = null; makeupRender = null
        hairField = null; showHairMask = false
        if (!keepBodyWarp) bodyWarp = null
        try {
            this.state = state
            return renderToBitmap(source, maxSide)
        } finally {
            this.state = keep[0] as EditState
            showFullCanvas = keep[1] as Boolean
            cutoutMask = keep[2] as Mask?
            showCutoutMask = keep[3] as Boolean
            bokehField = keep[4] as BokehField?
            showBokehMask = keep[5] as Boolean
            faceRender = keep[6] as FaceRender?
            makeupRender = keep[7] as MakeupRender?
            hairField = keep[8] as HairField?
            bodyWarp = keep[9] as FloatArray?
            showHairMask = keep[10] as Boolean
        }
    }

    /** Uploads the preview bitmap if it changed. Returns false when there is nothing to draw. */
    private fun syncSource(): Boolean {
        if (program == 0) return false
        val b = bitmap ?: return false
        val version = bitmapVersion
        if (version != uploadedVersion) {
            GlUtil.uploadBitmap(srcTex, b, mipmap = true)
            srcW = b.width
            srcH = b.height
            uploadedVersion = version
        }
        return true
    }

    private fun draw(s: EditState, offscreen: Boolean) {
        GLES30.glUseProgram(program)

        if (s.curves != uploadedCurves) {
            GlUtil.uploadRgba(curveTex, 256, 1, Curves.table(s.curves))
            uploadedCurves = s.curves
        }
        // A stack or a colour match is baked into one LUT (strengths included); a lone filter keeps the plain look texture, so its output is unchanged.
        val lutKey = Looks.lutKey(s.filter)
        val stacked = Looks.needsComposite(s.filter)
        if (lutKey != null && lutKey != uploadedLook) {
            GlUtil.uploadRgba(lutTex, Looks.N * Looks.N, Looks.N, (if (stacked) Looks.composite(s.filter) else null) ?: Looks.texture(s.filter.id))
            uploadedLook = lutKey
        }

        val mosaic = MosaicMask.clamp(s.mosaic)
        val useMosaic = s.mosaic.strokes.isNotEmpty()
        val maskAspect = srcW.toFloat() / srcH.coerceAtLeast(1)
        // Reference compare like the curve/LUT uploads; the aspect matters because the mask is stamped round in image space.
        if (useMosaic && (s.mosaic.strokes !== uploadedMosaic || maskAspect != uploadedMaskAspect)) {
            uploadMask(MosaicMask.rasterize(s.mosaic.strokes, maskAspect))
            uploadedMosaic = s.mosaic.strokes
            uploadedMaskAspect = maskAspect
        }

        // The body field is only drawn while the state still has a reshaped body (compare shows the original).
        val body = bodyWarp?.takeIf { it.size == WarpField.SIZE * WarpField.SIZE * 2 && BodyWarp.isActive(s.body) }
        // Same for the hair style field: only while the state still has a style (compare shows the original).
        val hairW = hairWarp?.takeIf { it.size == WarpField.SIZE * WarpField.SIZE * 2 && HairStyleWarp.isActive(s.hair) }
        val useWarp = s.warp.strokes.isNotEmpty() || s.warp.reshapes.isNotEmpty() || body != null || hairW != null
        // The field depends on the aspect (circles stay round), so re-upload when either changes.
        if (useWarp && (s.warp !== uploadedWarp || maskAspect != uploadedWarpAspect || body !== uploadedBodyWarp || hairW !== uploadedHairWarp)) {
            val field = WarpField.build(s.warp, maskAspect)
            // Offsets add: all are small, smooth backward displacements in the same source-uv grid.
            for (extra in listOfNotNull(body, hairW)) {
                for (i in field.indices) field[i] = (field[i] + extra[i]).coerceIn(-WarpField.MAX_OFFSET, WarpField.MAX_OFFSET)
            }
            uploadWarp(field)
            uploadedWarp = s.warp
            uploadedWarpAspect = maskAspect
            uploadedBodyWarp = body
            uploadedHairWarp = hairW
        }

        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, srcTex)
        GLES30.glUniform1i(loc("uSrc"), 0)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, curveTex)
        GLES30.glUniform1i(loc("uCurve"), 1)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE2)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, lutTex)
        GLES30.glUniform1i(loc("uLut"), 2)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE3)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, maskTex)
        GLES30.glUniform1i(loc("uMask"), 3)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE4)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, warpTex)
        GLES30.glUniform1i(loc("uWarp"), 4)
        GLES30.glUniform1i(loc("uUseWarp"), if (useWarp) 1 else 0)
        GLES30.glUniform1i(loc("uUseMosaic"), if (useMosaic) 1 else 0)
        GLES30.glUniform1i(loc("uMosaicStyle"), if (mosaic.style == "blur") 1 else 0)
        GLES30.glUniform1f(loc("uMosaicSize"), mosaic.size)

        setGeometry(s.crop, offscreen)

        val a = s.adjust
        GLES30.glUniform1f(loc("uExposure"), a.exposure)
        GLES30.glUniform1f(loc("uBrightness"), a.brightness)
        GLES30.glUniform1f(loc("uContrast"), a.contrast)
        GLES30.glUniform1f(loc("uHighlights"), a.highlights)
        GLES30.glUniform1f(loc("uShadows"), a.shadows)
        GLES30.glUniform1f(loc("uWhites"), a.whites)
        GLES30.glUniform1f(loc("uBlacks"), a.blacks)
        GLES30.glUniform1f(loc("uTemperature"), a.temperature)
        GLES30.glUniform1f(loc("uTint"), a.tint)
        GLES30.glUniform1f(loc("uVibrance"), a.vibrance)
        GLES30.glUniform1f(loc("uSaturation"), a.saturation)
        GLES30.glUniform1f(loc("uFade"), a.fade)
        GLES30.glUniform1f(loc("uSharpen"), a.sharpen)
        GLES30.glUniform1f(loc("uVignette"), a.vignette)
        GLES30.glUniform1f(loc("uLight"), a.light)
        GLES30.glUniform1f(loc("uDehaze"), a.dehaze)
        GLES30.glUniform1f(loc("uTexture"), a.texture)
        GLES30.glUniform1f(loc("uLiveSmooth"), liveBeauty.first)
        GLES30.glUniform1f(loc("uLiveBright"), liveBeauty.second)
        GLES30.glUniform1f(loc("uClarity"), a.clarity)
        GLES30.glUniform1f(loc("uStructure"), a.structure)
        GLES30.glUniform1f(loc("uGrain"), a.grain)
        GLES30.glUniform1f(loc("uVigRound"), a.vignetteRoundness)
        GLES30.glUniform1f(loc("uVigFeather"), a.vignetteFeather)
        // A draft from a newer build may hold NaN; the shader treats <= 0 as off.
        GLES30.glUniform1f(loc("uLocalTone"), if (a.localTone.isNaN()) 0f else a.localTone.coerceIn(0f, 1f))

        val t = s.splitTone
        GLES30.glUniform1i(loc("uUseSplit"), if (t.isIdentity) 0 else 1)
        GLES30.glUniform2f(loc("uSplitHue"), t.shadowHue, t.highlightHue)
        GLES30.glUniform2f(loc("uSplitAmount"), t.shadowAmount, t.highlightAmount)
        GLES30.glUniform1f(loc("uSplitBalance"), t.balance)

        GLES30.glUniform1i(loc("uUseHsl"), if (s.hsl.isIdentity) 0 else 1)
        GLES30.glUniform1fv(loc("uHslHue"), 8, s.hsl.hue.toFloatArray(), 0)
        GLES30.glUniform1fv(loc("uHslSat"), 8, s.hsl.saturation.toFloatArray(), 0)
        GLES30.glUniform1fv(loc("uHslLum"), 8, s.hsl.luminance.toFloatArray(), 0)

        val sel = s.selective
        GLES30.glUniform1i(loc("uSelActive"), if (sel.active) 1 else 0)
        GLES30.glUniform1f(loc("uSelHue"), sel.hue)
        GLES30.glUniform1f(loc("uSelRange"), sel.range)
        GLES30.glUniform3f(loc("uSelShift"), sel.hueShift, sel.saturation, sel.luminance)

        // Arrays are always sent at full size (zero padded); uLocalCount bounds the loop.
        val pts = s.localPoints.take(LocalPoint.MAX).map { LocalMath.clamp(it) }
        val pos = FloatArray(LocalPoint.MAX * 2)
        val rad = FloatArray(LocalPoint.MAX)
        val par = FloatArray(LocalPoint.MAX * 4)
        pts.forEachIndexed { i, p ->
            pos[i * 2] = p.x
            pos[i * 2 + 1] = p.y
            rad[i] = p.radius
            par[i * 4] = p.exposure
            par[i * 4 + 1] = p.contrast
            par[i * 4 + 2] = p.saturation
            par[i * 4 + 3] = p.temperature
        }
        GLES30.glUniform1i(loc("uLocalCount"), pts.size)
        GLES30.glUniform2fv(loc("uLocalPos"), LocalPoint.MAX, pos, 0)
        GLES30.glUniform1fv(loc("uLocalRadius"), LocalPoint.MAX, rad, 0)
        GLES30.glUniform4fv(loc("uLocalA"), LocalPoint.MAX, par, 0)

        GLES30.glUniform1i(loc("uUseCurve"), if (s.curves.isIdentity) 0 else 1)
        GLES30.glUniform1i(loc("uUseLut"), if (lutKey == null) 0 else 1)
        GLES30.glUniform1f(loc("uLutMix"), if (stacked) 1f else s.filter.intensity)

        // Clamp here too: a draft from a newer build may hold an unknown id or NaN strength.
        val fx = Effects.clamp(s.effect)
        GLES30.glUniform1i(loc("uEffect"), Effects.byId(fx.id).code)
        GLES30.glUniform1f(loc("uEffectMix"), fx.intensity)
        GLES30.glUniform1f(loc("uEffectAmount"), fx.amount)

        // Each binder owns its own uniforms (declared in its marked block of Shaders.DEVELOP).
        LensUniforms.bind(::loc, s, srcW, srcH)
        LightUniforms.bind(::loc, s, srcW, srcH)
        val cutout = cutoutMask  // one read: the same mask (or none) for both binders
        RegionUniforms.bind(::loc, s, srcW, srcH, hasCutoutMask = cutout != null, skyMasks = skyMasks)
        WheelUniforms.bind(::loc, s)
        CutoutUniforms.bind(::loc, s, cutout, offscreen, showMask = showCutoutMask && !offscreen)
        BokehUniforms.bind(::loc, s, bokehField, offscreen, showMask = showBokehMask && !offscreen)
        FlashUniforms.bind(::loc, s, flashField)
        FaceWarpUniforms.bind(::loc, s, faceRender)
        BeautyUniforms.bind(::loc, s, faceRender)
        MakeupUniforms.bind(::loc, s, makeupRender)
        HairUniforms.bind(::loc, s, hairField, showMask = showHairMask && !offscreen)

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 0, quad)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        GLES30.glDisableVertexAttribArray(0)
    }

    private fun uploadMask(mask: ByteArray) {
        val buf = ByteBuffer.allocateDirect(mask.size).order(ByteOrder.nativeOrder())
        buf.put(mask)
        buf.position(0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, maskTex)
        // Single-channel rows are not 4-byte aligned in general; the default alignment would shear the mask.
        GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 1)
        GLES30.glTexImage2D(
            GLES30.GL_TEXTURE_2D, 0, GLES30.GL_R8, MosaicMask.SIZE, MosaicMask.SIZE, 0,
            GLES30.GL_RED, GLES30.GL_UNSIGNED_BYTE, buf,
        )
    }

    private fun uploadWarp(field: FloatArray) {
        val buf = ByteBuffer.allocateDirect(field.size * 4).order(ByteOrder.nativeOrder())
        buf.asFloatBuffer().put(field)
        buf.position(0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, warpTex)
        GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 4)
        // RG16F stays linearly filterable in ES 3.0 (RG32F does not); GL_FLOAT data is converted on upload.
        GLES30.glTexImage2D(
            GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RG16F, WarpField.SIZE, WarpField.SIZE, 0,
            GLES30.GL_RG, GLES30.GL_FLOAT, buf,
        )
    }

    private fun setGeometry(crop: CropState, offscreen: Boolean) {
        val canvas = Geometry.canvasSize(srcW, srcH, crop)
        GLES30.glUniform1i(loc("uOffscreen"), if (offscreen) 1 else 0)
        GLES30.glUniform2f(loc("uSrcSize"), srcW.toFloat(), srcH.toFloat())
        GLES30.glUniform2f(loc("uCanvasSize"), canvas.width, canvas.height)
        GLES30.glUniform2f(loc("uCropMin"), crop.left, crop.top)
        GLES30.glUniform2f(loc("uCropSize"), crop.width, crop.height)
        GLES30.glUniform2f(loc("uPersp"), crop.perspectiveH, crop.perspectiveV)
        GLES30.glUniform1f(loc("uAngle"), Math.toRadians(crop.straighten.toDouble()).toFloat())
        GLES30.glUniform1i(loc("uTurns"), ((crop.quarterTurns % 4) + 4) % 4)
        GLES30.glUniform1i(loc("uFlip"), if (crop.flipH) 1 else 0)
        GLES30.glUniform1i(loc("uFlipV"), if (crop.flipV) 1 else 0)
        GLES30.glUniform1f(loc("uShort"), minOf(srcW, srcH).toFloat())
    }

    private fun loc(name: String): Int = uniforms.getOrPut(name) { GLES30.glGetUniformLocation(program, name) }
}
