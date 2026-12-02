package app.lumen.editor.engine

import android.content.Context
import android.graphics.Bitmap
import android.opengl.GLSurfaceView
import app.lumen.editor.engine.ai.Mask
import app.lumen.editor.model.EditState
import kotlinx.coroutines.suspendCancellableCoroutine
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** GLSurfaceView hosting [EditRenderer]. Redraws only when the state changes. */
class PreviewView(context: Context) : GLSurfaceView(context) {

    val renderer = EditRenderer()
    private var viewW = 0
    private var viewH = 0

    init {
        setEGLContextClientVersion(3)
        preserveEGLContextOnPause = true
        setRenderer(object : Renderer {
            override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) = renderer.onContextCreated()
            override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
                viewW = width
                viewH = height
            }
            override fun onDrawFrame(gl: GL10?) = renderer.drawToScreen(viewW, viewH)
        })
        renderMode = RENDERMODE_WHEN_DIRTY
    }

    fun setImage(bitmap: Bitmap) {
        renderer.setBitmap(bitmap)
        requestRender()
    }

    fun setCutoutMask(mask: Mask?, visible: Boolean) {
        if (renderer.cutoutMask === mask && renderer.showCutoutMask == visible) return
        renderer.cutoutMask = mask
        renderer.showCutoutMask = visible
        requestRender()
    }

    fun setBokehField(field: BokehField?, visible: Boolean) {
        if (renderer.bokehField === field && renderer.showBokehMask == visible) return
        renderer.bokehField = field
        renderer.showBokehMask = visible
        requestRender()
    }

    fun setSkyMasks(masks: Map<String, app.lumen.editor.engine.ai.Mask>) {
        if (renderer.skyMasks === masks) return
        renderer.skyMasks = masks
        requestRender()
    }

    fun setFlashField(field: FlashField?) {
        if (renderer.flashField === field) return
        renderer.flashField = field
        requestRender()
    }

    fun setFaceRender(render: FaceRender?) {
        if (renderer.faceRender === render) return
        renderer.faceRender = render
        requestRender()
    }

    fun setClearColor(argb: Int) {
        val rgb = floatArrayOf(((argb shr 16) and 255) / 255f, ((argb shr 8) and 255) / 255f, (argb and 255) / 255f)
        if (renderer.clearRgb.contentEquals(rgb)) return
        renderer.clearRgb = rgb
        requestRender()
    }

    fun setBodyWarp(field: FloatArray?) {
        if (renderer.bodyWarp === field) return
        renderer.bodyWarp = field
        requestRender()
    }

    fun setHairWarp(field: FloatArray?) {
        if (renderer.hairWarp === field) return
        renderer.hairWarp = field
        requestRender()
    }

    fun setHairField(field: HairField?, visible: Boolean = false) {
        if (renderer.hairField === field && renderer.showHairMask == visible) return
        renderer.hairField = field
        renderer.showHairMask = visible
        requestRender()
    }

    fun setMakeupRender(render: MakeupRender?) {
        if (renderer.makeupRender === render) return
        renderer.makeupRender = render
        requestRender()
    }

    /** Preview zoom of the editing tools (ViewZoom). */
    fun setViewZoom(z: ViewZoom.State) {
        if (renderer.viewZoom == z) return
        renderer.viewZoom = z
        requestRender()
    }

    /** Camera live beauty (smooth, bright), 0..1 each. */
    fun setLiveBeauty(smooth: Float, bright: Float) {
        if (renderer.liveBeauty == (smooth to bright)) return
        renderer.liveBeauty = smooth to bright
        requestRender()
    }

    fun setState(state: EditState, showFullCanvas: Boolean) {
        renderer.state = state
        renderer.showFullCanvas = showFullCanvas
        requestRender()
    }

    /** Sky replacement passes ([EditRenderer.renderOther]) on the GL thread. */
    suspend fun renderOther(source: Bitmap, state: EditState, maxSide: Int, keepBodyWarp: Boolean): Bitmap = suspendCancellableCoroutine { cont ->
        queueEvent {
            try {
                cont.resume(renderer.renderOther(source, state, maxSide, keepBodyWarp))
            } catch (e: Throwable) {
                cont.resumeWithException(e)
            } finally {
                requestRender()
            }
        }
    }

    /** Renders demo thumbnails ([EditRenderer.renderDemos]) on the GL thread. */
    suspend fun renderDemos(source: Bitmap, states: List<EditState>, maxSide: Int): List<Bitmap> = suspendCancellableCoroutine { cont ->
        queueEvent {
            try {
                cont.resume(renderer.renderDemos(source, states, maxSide))
            } catch (e: Throwable) {
                cont.resumeWithException(e)
            } finally {
                requestRender()
            }
        }
    }

    /** Renders the current state off-screen on the GL thread. */
    suspend fun render(fullRes: Bitmap?, maxSide: Int): Bitmap = suspendCancellableCoroutine { cont ->
        queueEvent {
            try {
                val out = renderer.renderToBitmap(fullRes, maxSide)
                cont.resume(out)
            } catch (e: Throwable) {
                cont.resumeWithException(e)
            } finally {
                requestRender()
            }
        }
    }
}
