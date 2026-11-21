package app.lumen.editor.engine.ai

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import app.lumen.editor.data.ModelStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.nio.FloatBuffer

/**
 * Runs ONNX models bundled in assets/models. Keeps one session at a time (models are 5–25 MB and a phone may not hold
 * several), loads lazily, and serialises runs. Call [close] when the screen that owns it goes away.
 */
class ModelRunner(context: Context, private val store: ModelStore) {
    // Telemetry off: the app uses the network only for model downloads, never for runtime telemetry.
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

    /**
     * Runs [model] on one float tensor fed to its FIRST input and returns its FIRST output flattened plus that output's shape.
     * For exports whose tensor names are generated (PaddleOCR, DDColor); fp16 outputs come back as float.
     */
    suspend fun runFirst(model: String, input: FloatArray, shape: LongArray): Pair<FloatArray, LongArray> =
        withContext(Dispatchers.Default) {
            lock.withLock {
                val s = sessionFor(model)
                val inName = s.inputNames.first()
                val outName = s.outputNames.first()
                OnnxTensor.createTensor(env, FloatBuffer.wrap(input), shape).use { tensor ->
                    s.run(mapOf(inName to tensor), setOf(outName)).use { result ->
                        val out = result.get(outName).orElseThrow { IllegalStateException("no output $outName") } as OnnxTensor
                        val buf = out.floatBuffer ?: throw IllegalStateException("output $outName is not float")
                        FloatArray(buf.remaining()).also { buf.get(it) } to (out.info as ai.onnxruntime.TensorInfo).shape
                    }
                }
            }
        }

    /**
     * Runs [model] with several float inputs (name -> data + shape) and returns the requested outputs flattened, row-major.
     * Used by MobileSAM, whose prompt decoder takes six tensors.
     */
    suspend fun runMany(model: String, inputs: Map<String, Pair<FloatArray, LongArray>>, outputs: List<String>): Map<String, FloatArray> =
        withContext(Dispatchers.Default) {
            lock.withLock {
                val s = sessionFor(model)
                val tensors = inputs.mapValues { (_, v) -> OnnxTensor.createTensor(env, FloatBuffer.wrap(v.first), v.second) }
                try {
                    s.run(tensors, outputs.toSet()).use { result ->
                        outputs.associateWith { name ->
                            val out = result.get(name).orElseThrow { IllegalStateException("no output $name") } as OnnxTensor
                            val buf = out.floatBuffer
                            FloatArray(buf.remaining()).also { buf.get(it) }
                        }
                    }
                } finally {
                    tensors.values.forEach { it.close() }
                }
            }
        }

    /**
     * Runs [model] with uint8 inputs (name -> bytes + shape) and returns the uint8 output [outputName] (MI-GAN takes and
     * returns 8-bit images).
     */
    suspend fun runBytes(model: String, inputs: Map<String, Pair<ByteArray, LongArray>>, outputName: String): ByteArray =
        withContext(Dispatchers.Default) {
            lock.withLock {
                val s = sessionFor(model)
                val tensors = inputs.mapValues { (_, v) ->
                    val buf = java.nio.ByteBuffer.allocateDirect(v.first.size).order(java.nio.ByteOrder.nativeOrder())
                    buf.put(v.first)
                    buf.position(0)
                    OnnxTensor.createTensor(env, buf, v.second, ai.onnxruntime.OnnxJavaType.UINT8)
                }
                try {
                    s.run(tensors, setOf(outputName)).use { result ->
                        val out = result.get(outputName).orElseThrow { IllegalStateException("no output $outputName") } as OnnxTensor
                        val buf = out.byteBuffer
                        ByteArray(buf.remaining()).also { buf.get(it) }
                    }
                } finally {
                    tensors.values.forEach { it.close() }
                }
            }
        }

    private fun sessionFor(model: String): OrtSession {
        session?.let { if (loadedName == model) return it }
        session?.close()
        session = null
        loadedName = null
        // Imported packs load from their file (no 50 MB byte array); bundled models come from assets.
        val imported = store.file(model)
        val created = if (imported != null) {
            env.createSession(imported.absolutePath, OrtSession.SessionOptions())
        } else {
            env.createSession(store.openAsset(model).use { it.readBytes() }, OrtSession.SessionOptions())
        }
        session = created
        loadedName = model
        return created
    }

    /** Frees [model]'s session if it is the loaded one (large models should not stay in memory after use). */
    suspend fun unload(model: String) = lock.withLock {
        if (loadedName == model) {
            session?.close()
            session = null
            loadedName = null
        }
    }

    fun close() {
        session?.close()
        session = null
        loadedName = null
    }
}
