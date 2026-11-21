package app.lumen.editor.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.UnknownHostException
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ModelDownloaderTest {
    @get:Rule val tmp = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @After fun tearDown() = scope.cancel()

    private fun sha(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }

    private val body = ByteArray(2_000_000) { (it * 31 % 251).toByte() }
    private val one = ModelPack("one", listOf(ModelFile("one.onnx", sha(body), body.size.toLong())), "https://example.test/one", "MIT")

    private val partA = "part-a".toByteArray()
    private val partB = "part-b".toByteArray()
    private val zip = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { z -> for ((n, b) in listOf("a.bin" to partA, "b.bin" to partB)) { z.putNextEntry(ZipEntry(n)); z.write(b); z.closeEntry() } }
    }.toByteArray()
    private val two = ModelPack(
        "two",
        listOf(ModelFile("a.onnx", sha(partA), 6), ModelFile("b.onnx", sha(partB), 6)),
        "https://example.test/two.zip", "MIT", zipSha256 = sha(zip),
    )

    private fun store() = ModelStore(File(tmp.root, "models"), null, listOf(one, two))

    private fun leftovers() = File(tmp.root, "models").listFiles().orEmpty().map { it.name }.filter { it.endsWith(".tmp") || it.endsWith(".part") }

    private fun serving(bytes: Map<String, ByteArray>): (String) -> ModelDownloader.Download = { url ->
        val b = bytes[url] ?: throw java.io.IOException("HTTP 404")
        ModelDownloader.Download(b.inputStream(), b.size.toLong()) {}
    }

    private fun run(d: ModelDownloader, pack: ModelPack, afterStart: () -> Unit = {}): ModelDownloader.Outcome = runBlocking {
        val got = async(Dispatchers.Unconfined) { d.outcomes.first() }
        d.start(pack)
        afterStart()
        withTimeout(10_000) { got.await() }
    }

    @Test fun matchingFileIsInstalledAndProgressCleared() {
        val s = store()
        val d = ModelDownloader(s, scope, serving(mapOf(one.sourceUrl to body)))
        assertEquals(ModelDownloader.Outcome.Installed(one), run(d, one))
        assertTrue(s.isInstalled(one))
        assertTrue(leftovers().isEmpty())
        runBlocking { withTimeout(5_000) { while (d.isDownloading(one.id)) kotlinx.coroutines.delay(10) } }
        assertFalse(d.progress.value.containsKey(one.id))
    }

    @Test fun wrongBytesAreRejectedAsCorrupt() {
        val s = store()
        val d = ModelDownloader(s, scope, serving(mapOf(one.sourceUrl to "not the model".toByteArray())))
        assertEquals(ModelDownloader.Outcome.Corrupt(one), run(d, one))
        assertFalse(s.isInstalled(one))
        assertTrue(leftovers().isEmpty())
    }

    @Test fun packZipInstallsEveryFile() {
        val s = store()
        val d = ModelDownloader(s, scope, serving(mapOf(two.sourceUrl to zip)))
        assertEquals(ModelDownloader.Outcome.Installed(two), run(d, two))
        assertTrue(s.isInstalled(two))
    }

    @Test fun noNetworkIsReportedAsOffline() {
        val d = ModelDownloader(store(), scope) { throw UnknownHostException("example.test") }
        val r = run(d, one)
        assertTrue(r is ModelDownloader.Outcome.Failed && r.reason == ModelDownloader.Reason.OFFLINE)
    }

    @Test fun httpErrorIsAFailureNotOffline() {
        val d = ModelDownloader(store(), scope, serving(emptyMap()))
        val r = run(d, one)
        assertTrue(r is ModelDownloader.Outcome.Failed && r.reason == ModelDownloader.Reason.OTHER && r.message.contains("404"))
    }

    @Test fun untrustedCertificateIsReportedAsInsecure() {
        val d = ModelDownloader(store(), scope) { throw javax.net.ssl.SSLHandshakeException("Trust anchor for certification path not found.") }
        val r = run(d, one)
        assertTrue(r is ModelDownloader.Outcome.Failed && r.reason == ModelDownloader.Reason.INSECURE)
    }

    @Test fun cancelStopsAndLeavesNothingBehind() {
        val s = store()
        // Endless slow body: only cancel can end it.
        val slow = object : InputStream() {
            override fun read(): Int { Thread.sleep(1); return 1 }
            override fun read(b: ByteArray, off: Int, len: Int): Int { Thread.sleep(2); b[off] = 1; return 1 }
        }
        val d = ModelDownloader(s, scope) { ModelDownloader.Download(slow, -1) {} }
        val r = run(d, one) {
            Thread.sleep(50)
            assertTrue(d.isDownloading(one.id))
            d.cancel(one.id)
        }
        assertEquals(ModelDownloader.Outcome.Cancelled(one), r)
        assertFalse(s.isInstalled(one))
        assertTrue(leftovers().isEmpty())
    }

    @Test fun secondStartWhileRunningIsIgnored() {
        val slow = object : InputStream() {
            override fun read(): Int = 1
            override fun read(b: ByteArray, off: Int, len: Int): Int { Thread.sleep(2); b[off] = 1; return 1 }
        }
        var fetches = 0
        val d = ModelDownloader(store(), scope) { fetches++; ModelDownloader.Download(slow, -1) {} }
        run(d, one) {
            Thread.sleep(30)
            assertEquals(null, d.start(one))
            d.cancel(one.id)
        }
        assertEquals(1, fetches)
    }
}
