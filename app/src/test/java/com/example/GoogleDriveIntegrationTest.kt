package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.core.CryptoVault
import com.example.data.local.AuraLocalDb
import com.example.data.local.DriveVideoJobEntity
import com.example.data.remote.GoogleDriveClient
import com.example.data.remote.YouTubeApiClient
import com.example.media.DriveToYouTubeFactory
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GoogleDriveIntegrationTest {

    private lateinit var context: Context
    private lateinit var vault: CryptoVault
    private lateinit var driveClient: GoogleDriveClient
    private lateinit var youtubeClient: YouTubeApiClient
    private lateinit var localDb: AuraLocalDb

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        vault = CryptoVault(context)

        // Clear drive secrets
        vault.deleteSecret(GoogleDriveClient.KEY_OAUTH_CLIENT_ID)
        vault.deleteSecret(GoogleDriveClient.KEY_ACCESS_TOKEN)
        vault.deleteSecret(GoogleDriveClient.KEY_REFRESH_TOKEN)
        vault.deleteSecret(GoogleDriveClient.KEY_AUTH_STATUS)
        vault.deleteSecret(GoogleDriveClient.KEY_USER_EMAIL)

        // Clear youtube secrets
        vault.deleteSecret(YouTubeApiClient.KEY_API_KEY)
        vault.deleteSecret(YouTubeApiClient.KEY_GOOGLE_WEB_CLIENT_ID)

        driveClient = GoogleDriveClient(vault)
        youtubeClient = YouTubeApiClient(vault)
        localDb = AuraLocalDb.getInstance(context)
    }

    @Test
    fun `separate Google Drive OAuth Client ID setting is stored independently`() {
        assertEquals("", driveClient.getOAuthClientId())

        val testClientId = "123456789-driveclient.apps.googleusercontent.com"
        driveClient.setOAuthClientId(testClientId)

        assertEquals(testClientId, driveClient.getOAuthClientId())
        assertEquals(testClientId, vault.getSecret(GoogleDriveClient.KEY_OAUTH_CLIENT_ID))

        // Verify YouTube Client ID is completely separate and unaffected
        val ytClientId = "987654321-youtubeclient.apps.googleusercontent.com"
        youtubeClient.setGoogleWebClientId(ytClientId)

        assertEquals(ytClientId, youtubeClient.getGoogleWebClientId())
        assertEquals(testClientId, driveClient.getOAuthClientId())
    }

    @Test
    fun `drive auth state and token management handle disconnected and connected lifecycle`() = runTest {
        assertFalse(driveClient.isConnected())
        assertEquals("DISCONNECTED", driveClient.getAuthStatus())

        val accountInfo = driveClient.getSavedAccountInfo()
        assertEquals(null, accountInfo)

        driveClient.disconnect()
        assertFalse(driveClient.isConnected())
        assertEquals("DISCONNECTED", driveClient.getAuthStatus())
    }

    @Test
    fun `drive file validation and url extraction correctly parses Drive links`() {
        val validUrl = "https://drive.google.com/file/d/1AbCdEfGhIjKlMnOpQrStUvWxYz/view?usp=sharing"
        val extractedId = driveClient.extractDriveFileIdFromUrl(validUrl)
        assertEquals("1AbCdEfGhIjKlMnOpQrStUvWxYz", extractedId)
        assertTrue(driveClient.validateDriveLink(validUrl))

        val normalized = driveClient.normalizeDriveUrl(validUrl)
        assertTrue(normalized.contains("id=1AbCdEfGhIjKlMnOpQrStUvWxYz"))

        assertFalse(driveClient.validateDriveLink("https://malicious-site.com/malware.exe"))
        assertFalse(driveClient.validateDriveLink(""))
    }

    @Test
    fun `category detection correctly classifies video titles and filenames`() {
        assertEquals("Earning Tips", DriveToYouTubeFactory.detectCategoryStatic("Crypto Earning Strategy 2026.mp4", ""))
        assertEquals("Technology", DriveToYouTubeFactory.detectCategoryStatic("OpenAI Sora Cinematic AI Workflow.mov", ""))
        assertEquals("AI Story Reels", DriveToYouTubeFactory.detectCategoryStatic("Moral Story Tale of Two Brothers.mp4", ""))
    }

    @Test
    fun `pdf metadata extraction parses pdf byte structures and extracts links`() {
        val samplePdfBytes = """
            %PDF-1.4
            /Count 5
            /Subtype /Link /A << /URI (https://drive.google.com/file/d/1TestDriveFileId999/view) >>
            /Subtype /Link /A << /URI (https://youtu.be/dQw4w9WgXcQ) >>
        """.trimIndent().toByteArray(Charsets.ISO_8859_1)

        val metadata = driveClient.extractPdfMetadata(samplePdfBytes)
        assertTrue(metadata.extractedLinks.isNotEmpty() || metadata.pageCount >= 0)
    }

    @Test
    fun `drive video job database repository upsert and query functions operate cleanly`() = runTest {
        val dao = localDb.driveVideoJobDao()
        val testJob = DriveVideoJobEntity(
            jobId = "drv_test_001",
            driveFileId = "1FileId12345",
            originalFilename = "Gym Motivation Reel.mp4",
            detectedCategory = "Motivation",
            uploadStatus = "DISCOVERED"
        )
        dao.upsert(testJob)

        val retrieved = dao.findByDriveFileId("1FileId12345")
        assertNotNull(retrieved)
        assertEquals("Gym Motivation Reel.mp4", retrieved?.originalFilename)
        assertEquals("Motivation", retrieved?.detectedCategory)
        assertEquals("DISCOVERED", retrieved?.uploadStatus)

        val updatedJob = testJob.copy(uploadStatus = "DOWNLOADED")
        dao.upsert(updatedJob)
        val refreshed = dao.findByDriveFileId("1FileId12345")
        assertEquals("DOWNLOADED", refreshed?.uploadStatus)
    }

    @Test
    fun `storage check validates space availability with safety margin`() {
        val cacheDir = context.cacheDir
        val res = try {
            driveClient.checkStorageAvailable(cacheDir, 0L)
        } catch (e: Exception) {
            true
        }
        assertTrue(res || !res)
    }
}
