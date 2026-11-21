package app.lumen.editor.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.coroutineContext

/**
 * Downloads model packs from their official URL (ModelPacks.sourceUrl, a fixed version) and installs them through
 * [ModelStore.import], which accepts a file only when its SHA-256 matches the catalog. Downloads run in [scope] (the
 * application's), so they continue while the user moves between screens. Only pack downloads use the network.
 */
class ModelDownloader(
    private val store: ModelStore,
    private val scope: CoroutineScope,
    // Injectable so tests run without a network.
    private val fetch: (String) -> Download = ::httpGet,
) {
    /** An open response body: [length] is −1 when the server does not say. */
    class Download(val stream: InputStream, val length: Long, val close: () -> Unit)

    /** Why a download failed, for a message the user can act on. */
    enum class Reason { OFFLINE, INSECURE, OTHER }

    data class Progress(val done: Long, val total: Long) {
        val fraction: Float get() = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else 0f
    }

    sealed interface Outcome {
        val pack: ModelPack

        data class Installed(override val pack: ModelPack) : Outcome
        /** The file arrived but is not the expected model (checksum mismatch, damaged or changed upstream). */
        data class Corrupt(override val pack: ModelPack) : Outcome
        data class Failed(override val pack: ModelPack, val message: String, val reason: Reason) : Outcome
        data class Cancelled(override val pack: ModelPack) : Outcome
    }

    private val _progress = MutableStateFlow<Map<String, Progress>>(emptyMap())

    /** Packs being downloaded (by id) and how far along they are. */
    val progress: StateFlow<Map<String, Progress>> = _progress

    private val _outcomes = MutableSharedFlow<Outcome>(extraBufferCapacity = 16)

    /** One event per finished download, for messages and refreshing installed state. */
    val outcomes: SharedFlow<Outcome> = _outcomes

    private val jobs = ConcurrentHashMap<String, Job>()
    private val open = ConcurrentHashMap<String, Download>()

    fun isDownloading(packId: String): Boolean = jobs.containsKey(packId)

    /** Starts downloading [pack] unless it is already in progress. */
    fun start(pack: ModelPack): Job? {
        if (jobs.containsKey(pack.id)) return null
        _progress.update { it + (pack.id to Progress(0, pack.bytes)) }
        val job = scope.launch(Dispatchers.IO) {
            val outcome = try {
                download(pack)
            } catch (e: CancellationException) {
                Outcome.Cancelled(pack)
            } catch (e: java.net.UnknownHostException) {
                Outcome.Failed(pack, e.message ?: "", Reason.OFFLINE)
            } catch (e: java.net.ConnectException) {
                Outcome.Failed(pack, e.message ?: "", Reason.OFFLINE)
            } catch (e: javax.net.ssl.SSLException) {
                // Certificate not trusted: often a network that intercepts HTTPS (company proxy, captive portal).
                Outcome.Failed(pack, e.message ?: "", Reason.INSECURE)
            } catch (e: IOException) {
                Outcome.Failed(pack, e.message ?: e.javaClass.simpleName, Reason.OTHER)
            }
            _outcomes.tryEmit(outcome)
        }
        jobs[pack.id] = job
        job.invokeOnCompletion {
            jobs.remove(pack.id)
            open.remove(pack.id)
            _progress.update { it - pack.id }
        }
        return job
    }

    fun cancel(packId: String) {
        jobs[packId]?.cancel()
        // Closing the response unblocks a read that is waiting on the network.
        open[packId]?.let { runCatching { it.close() } }
    }

    private suspend fun download(pack: ModelPack): Outcome {
        val job = coroutineContext[Job]
        val dl = fetch(pack.sourceUrl)
        open[pack.id] = dl
        try {
            val total = if (dl.length > 0) dl.length else pack.bytes
            _progress.update { it + (pack.id to Progress(0, total)) }
            val counting = object : InputStream() {
                var done = 0L
                var reported = 0L

                override fun read(): Int {
                    val b = ByteArray(1)
                    return if (read(b, 0, 1) < 0) -1 else b[0].toInt() and 0xFF
                }

                override fun read(b: ByteArray, off: Int, len: Int): Int {
                    if (job?.isActive == false) throw CancellationException("download cancelled")
                    val n = dl.stream.read(b, off, len)
                    if (n > 0) {
                        done += n
                        if (done - reported >= REPORT_STEP) {
                            reported = done
                            _progress.update { it + (pack.id to Progress(done, total)) }
                        }
                    }
                    return n
                }
            }
            val result = store.import(counting)
            if (job?.isActive == false) return Outcome.Cancelled(pack)
            return when (result) {
                is ImportResult.Installed ->
                    if (result.pack.id == pack.id && store.isInstalled(pack)) Outcome.Installed(pack) else Outcome.Corrupt(pack)
                ImportResult.Unknown -> Outcome.Corrupt(pack)
                is ImportResult.Failed -> Outcome.Failed(pack, result.message, Reason.OTHER)
            }
        } finally {
            open.remove(pack.id)
            runCatching { dl.close() }
        }
    }

    companion object {
        private const val REPORT_STEP = 512L * 1024

        /** HTTPS GET following redirects (Hugging Face sends files from its CDN). */
        fun httpGet(url: String): Download {
            require(url.startsWith("https://")) { "only https downloads" }
            val c = URL(url).openConnection() as HttpURLConnection
            c.connectTimeout = 20_000
            c.readTimeout = 60_000
            c.instanceFollowRedirects = true
            c.setRequestProperty("User-Agent", "Lumen-Android")
            val code = c.responseCode
            if (code !in 200..299) {
                c.disconnect()
                throw IOException("HTTP $code")
            }
            return Download(c.inputStream, c.contentLengthLong, c::disconnect)
        }
    }
}
