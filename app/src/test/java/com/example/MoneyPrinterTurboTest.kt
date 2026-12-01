package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.core.CryptoVault
import com.example.core.FirebaseDiagnostics
import com.example.data.remote.GoogleDriveClient
import com.example.data.remote.MoneyPrinterTurboClient
import com.example.data.remote.MptSubtitleStyle
import com.example.data.remote.MptVideoRequest
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.net.InetSocketAddress
import java.security.MessageDigest

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MoneyPrinterTurboTest {

    @Test
    fun `moneyprinter client enforces endpoint security and offline honesty`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val vault = CryptoVault(context)
        vault.deleteSecret(MoneyPrinterTurboClient.SLOT_MPT_URL)
        vault.deleteSecret(MoneyPrinterTurboClient.SLOT_MPT_API_KEY)

        val client = MoneyPrinterTurboClient(vault)
        val unconfigured = client.checkHealth()
        assertFalse(unconfigured.configured)
        assertFalse(unconfigured.reachable)
        assertEquals("NOT_CONFIGURED", unconfigured.status)

        // Remote cleartext HTTP must be rejected by security policy
        val blockedRemote = client.saveConfig("http://public-mpt.example.com:8080", "secret")
        assertTrue(blockedRemote.isFailure)

        // Unreachable local host reports OFFLINE honestly (never faked)
        val savedLocal = client.saveConfig("http://127.0.0.1:59991", "mpt-key-1")
        assertTrue(savedLocal.isSuccess)
        val offline = client.checkHealth()
        assertTrue(offline.configured)
        assertFalse(offline.reachable)
        assertEquals("OFFLINE", offline.status)
    }

    @Test
    fun `moneyprinter client handles ping, script, video task, progress polling, and verified mp4 download`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val vault = CryptoVault(context)
        val fakeMp4Bytes = "ftypisom-mock-h264-aac-mp4-stream-payload".toByteArray()
        val expectedSha256 = MessageDigest.getInstance("SHA-256").digest(fakeMp4Bytes)
            .joinToString("") { "%02x".format(it) }

        var capturedApiKey = ""
        var capturedVideoPayload = ""
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/ping") { ex ->
            capturedApiKey = ex.requestHeaders.getFirst("x-api-key") ?: ""
            val body = """{"message":"pong"}""".toByteArray()
            ex.sendResponseHeaders(200, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        server.createContext("/api/v1/scripts") { ex ->
            val body = """{"status":200,"data":{"video_script":"Autonomous creators ship faster with Edge TTS."}}""".toByteArray()
            ex.sendResponseHeaders(200, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        server.createContext("/api/v1/musics") { ex ->
            val body = """{"status":200,"data":{"files":[{"name":"ambient_tech.mp3"}]}}""".toByteArray()
            ex.sendResponseHeaders(200, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        server.createContext("/api/v1/videos") { ex ->
            capturedVideoPayload = ex.requestBody.bufferedReader().use { it.readText() }
            val body = """{"status":200,"data":{"task_id":"task_alpha_77"}}""".toByteArray()
            ex.sendResponseHeaders(200, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        server.createContext("/api/v1/tasks/task_alpha_77") { ex ->
            val body = """{"status":200,"data":{"state":4,"progress":100,"videos":["/tasks/task_alpha_77/final-1.mp4"],"terms":["ai","video"]}}""".toByteArray()
            ex.sendResponseHeaders(200, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        server.createContext("/tasks/task_alpha_77/final-1.mp4") { ex ->
            ex.sendResponseHeaders(200, fakeMp4Bytes.size.toLong())
            ex.responseBody.use { it.write(fakeMp4Bytes) }
        }
        server.start()

        try {
            val port = server.address.port
            val client = MoneyPrinterTurboClient(vault)
            assertTrue(client.saveConfig("http://127.0.0.1:$port", "prod-mpt-secret").isSuccess)

            val health = client.checkHealth()
            assertTrue(health.reachable)
            assertEquals("CONNECTED", health.status)
            assertEquals("prod-mpt-secret", capturedApiKey)

            val script = client.generateScript("AI Video Automation", "en")
            assertTrue(script.isSuccess)
            assertTrue(script.getOrThrow().contains("Edge TTS"))

            val bgm = client.listBgmTracks()
            assertTrue(bgm.isSuccess)
            assertEquals(listOf("ambient_tech.mp3"), bgm.getOrThrow())

            val spec = MptVideoRequest(
                videoSubject = "Open Source Video AI",
                videoScript = "Custom edited narration.",
                videoAspect = "16:9",
                videoCount = 2,
                videoSource = "pixabay",
                videoLanguage = "Urdu",
                voiceName = "ur-PK-AsadNeural",
                bgmType = "custom",
                bgmFile = "ambient_tech.mp3",
                bgmVolume = 0.25,
                subtitleStyle = MptSubtitleStyle(
                    enabled = true,
                    position = "top",
                    fontSize = 64,
                    textForeColor = "#FFE600"
                )
            )
            val taskId = client.submitVideoTask(spec).getOrThrow()
            assertEquals("task_alpha_77", taskId)
            assertTrue(capturedVideoPayload.contains("\"video_aspect\":\"16:9\""))
            assertTrue(capturedVideoPayload.contains("\"video_count\":2"))
            assertTrue(capturedVideoPayload.contains("\"video_source\":\"pixabay\""))
            assertTrue(capturedVideoPayload.contains("\"voice_name\":\"ur-PK-AsadNeural\""))
            assertTrue(capturedVideoPayload.contains("\"subtitle_position\":\"top\""))
            assertTrue(capturedVideoPayload.contains("\"font_size\":64"))

            val status = client.getTaskStatus(taskId).getOrThrow()
            assertTrue(status.isCompleted)
            assertEquals(100, status.progress)

            val outFile = File(context.cacheDir, "mpt_test_download.mp4")
            val (downloadedFile, sha) = client.downloadRenderedVideo(status.videos.first(), outFile).getOrThrow()
            assertTrue(downloadedFile.exists())
            assertEquals(expectedSha256, sha)
            outFile.delete()
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `google drive extracts readable pdf text and uploads mp4 files cleanly`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val vault = CryptoVault(context)
        vault.putSecret("gdrive_access_token", "drive-test-token")
        vault.putSecret("gdrive_token_expiry_ms", (System.currentTimeMillis() + 3600_000L).toString())

        var sawMultipartUpload = false
        val fakeHttp = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                if (req.url.toString().contains("upload/drive/v3/files") && req.method == "POST") {
                    sawMultipartUpload = req.body?.contentType()?.toString()?.contains("multipart/related") == true
                    Response.Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body("""{"id":"drv_up_123","name":"rendered_short.mp4","mimeType":"video/mp4","size":"42"}""".toResponseBody("application/json".toMediaType()))
                        .build()
                } else {
                    Response.Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(404)
                        .message("Not Found")
                        .body("{}".toResponseBody("application/json".toMediaType()))
                        .build()
                }
            }
            .build()

        val driveClient = GoogleDriveClient(vault, fakeHttp)
        val samplePdf = "%PDF-1.4\n1 0 obj << /Title (AI Script Brief) >> endobj\nBT (First autonomous YouTube narration) Tj ET\nhttps://drive.google.com/file/d/abc123XYZ90/view\n%%EOF".toByteArray()
        val extractedText = driveClient.extractPdfText(samplePdf)
        assertTrue(extractedText.contains("First autonomous YouTube narration"))

        val tempMp4 = File(context.cacheDir, "drive_upload_probe.mp4").apply {
            writeBytes(byteArrayOf(0x00, 0x00, 0x00, 0x18, 0x66, 0x74, 0x79, 0x70))
        }
        try {
            val uploaded = driveClient.uploadFileToDrive(tempMp4, "video/mp4", "rendered_short.mp4").getOrThrow()
            assertTrue(sawMultipartUpload)
            assertEquals("drv_up_123", uploaded.id)
        } finally {
            tempMp4.delete()
        }
    }

    @Test
    fun `firebase diagnostics classifies permanent production vs debug vs ephemeral signing certs`() {
        assertEquals(
            "PRODUCTION_VERIFIED",
            FirebaseDiagnostics.classifySigningCertificateRole("27:77:F8:0E:12:19:A3:DD:F9:CD:F2:37:6C:05:3D:A4:63:7F:DC:AB")
        )
        assertEquals(
            "DEBUG_CERT",
            FirebaseDiagnostics.classifySigningCertificateRole("8E:2D:92:B5:55:8D:53:59:A9:5F:6D:9A:75:59:2F:B0:3C:A2:34:54")
        )
        assertEquals(
            "EPHEMERAL_MISMATCH",
            FirebaseDiagnostics.classifySigningCertificateRole("1A:A2:8F:CB:9C:16:F0:42:A9:AF:F8:2E:51:C6:8D:E8:A6:1F:CA:03")
        )
        assertEquals(
            "UNAPPROVED_CERT",
            FirebaseDiagnostics.classifySigningCertificateRole("AA:BB:CC:DD:EE:FF:00:11:22:33:44:55:66:77:88:99:AA:BB:CC:DD")
        )
    }
}
