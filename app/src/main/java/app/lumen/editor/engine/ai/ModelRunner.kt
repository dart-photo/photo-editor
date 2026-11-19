package app.lumen.editor.engine.ai

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.nio.FloatBuffer

/**
 * Runs ONNX models bundled in assets/models. Keeps one session at a time (models are 5–25 MB and a phone may not hold
 * several), loads lazily, and serialises runs. Call [close] when the screen that owns it goes away.
 */
class ModelRunner(context: Context) {
    private val assets = context.applicationContext.assets
    // Telemetry off as well: the manifest already removes INTERNET, this keeps the runtime from trying.
    private val env: OrtEnvironment = OrtEnvironment.getEnvironment().also { runCatching { it.setTelemetry(false) } }
    private val lock = Mutex()
    private var loadedName: String? = null
    private var session: OrtSession? = null

    /** Runs [model] (file name in assets/models) on one float tensor; returns the named output flattened, row-major. */
    suspend fun run(model: String, inputName: String, input: FloatArray, shape: LongArray, outputName: String): FloatArray =
        withContext(Dispatchers.Default) {
            lock.withLock {
                val s = sessionFor(model)
                OnnxTensor.createTensor(env, FloatBuffer.wrap(input), shape).use { tensor ->
                    s.run(mapOf(inputName to tensor), setOf(outputName)).use { result ->
                        val out = result.get(outputName).orElseThrow { IllegalStateException("no output $outputName") } as OnnxTensor
                        val buf = out.floatBuffer
                        FloatArray(buf.remaining()).also { buf.get(it) }
                    }
                }
            }
        }

    private fun sessionFor(model: String): OrtSession {
        session?.let { if (loadedName == model) return it }
        session?.close()
        session = null
        loadedName = null
        val bytes = assets.open("models/$model").use { it.readBytes() }
        val created = env.createSession(bytes, OrtSession.SessionOptions())
        session = created
        loadedName = model
        return created
    }

    fun close() {
        session?.close()
        session = null
        loadedName = null
    }
}
