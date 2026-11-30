package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.core.CryptoVault
import com.example.data.remote.YouTubeApiClient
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
class YouTubeAuthArchitectureTest {

    private lateinit var context: Context
    private lateinit var vault: CryptoVault
    private lateinit var youtubeClient: YouTubeApiClient

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        vault = CryptoVault(context)
        // Clean any residual secrets
        vault.deleteSecret(YouTubeApiClient.KEY_API_KEY)
        vault.deleteSecret(YouTubeApiClient.KEY_GOOGLE_WEB_CLIENT_ID)
        vault.deleteSecret(YouTubeApiClient.KEY_ACCESS_TOKEN)
        vault.deleteSecret(YouTubeApiClient.KEY_REFRESH_TOKEN)
        vault.deleteSecret(YouTubeApiClient.KEY_TOKEN_EXPIRY_MS)
        vault.deleteSecret(YouTubeApiClient.KEY_SERVER_AUTH_CODE)
        vault.deleteSecret(YouTubeApiClient.KEY_USER_EMAIL)
        vault.deleteSecret(YouTubeApiClient.KEY_AUTH_STATUS)
        vault.deleteSecret(YouTubeApiClient.KEY_GRANTED_SCOPES)
        youtubeClient = YouTubeApiClient(vault)
    }

    @Test
    fun `separate YouTube Data API Key setting is stored encrypted and manages key lifecycle`() {
        assertFalse(youtubeClient.hasApiKey())
        assertEquals(null, youtubeClient.getApiKey())

        // Save valid API Key
        val testApiKey = "AIzaSyB_SampleYouTubeDataApiKey123456"
        youtubeClient.setApiKey(testApiKey)

        assertTrue(youtubeClient.hasApiKey())
        assertEquals(testApiKey, youtubeClient.getApiKey())
        assertEquals(testApiKey, vault.getSecret(YouTubeApiClient.KEY_API_KEY))

        // Blank input deletes key
        youtubeClient.setApiKey("   ")
        assertFalse(youtubeClient.hasApiKey())
        assertEquals(null, youtubeClient.getApiKey())
    }

    @Test
    fun `separate Web Application OAuth Client ID setting is stored specifically as googleWebClientId`() {
        assertEquals("", youtubeClient.getGoogleWebClientId())

        val webClientId = "987654321-auraexample.apps.googleusercontent.com"
        youtubeClient.setGoogleWebClientId(webClientId)

        assertEquals(webClientId, youtubeClient.getGoogleWebClientId())
        // Stored under "googleWebClientId" in the Keystore vault as explicitly required
        assertEquals(webClientId, vault.getSecret("googleWebClientId"))
        assertEquals(webClientId, vault.getSecret(YouTubeApiClient.KEY_GOOGLE_WEB_CLIENT_ID))

        // Snapshot reflects web client ID configuration
        val snapshot = youtubeClient.getAuthStateSnapshot()
        assertTrue(snapshot.webClientIdConfigured)
    }

    @Test
    fun `verified YouTube scopes are correctly defined and requested`() {
        // Must request the exact verified scopes: youtube.upload, youtube.force-ssl, yt-analytics.readonly
        assertEquals("https://www.googleapis.com/auth/youtube.upload", YouTubeApiClient.SCOPE_YOUTUBE_UPLOAD)
        assertEquals("https://www.googleapis.com/auth/youtube.force-ssl", YouTubeApiClient.SCOPE_YOUTUBE_FORCE_SSL)
        assertEquals("https://www.googleapis.com/auth/yt-analytics.readonly", YouTubeApiClient.SCOPE_YT_ANALYTICS_READONLY)

        val webClientId = "12345-web.apps.googleusercontent.com"
        val request = youtubeClient.buildAuthorizationRequest(webClientId, "creator@example.com")
        assertNotNull(request)
        // Request targets account and scopes
        assertEquals("creator@example.com", request.account?.name)
        val requestedScopeStrings = request.requestedScopes.map { it.scopeUri }
        assertTrue(requestedScopeStrings.contains(YouTubeApiClient.SCOPE_YOUTUBE_UPLOAD))
        assertTrue(requestedScopeStrings.contains(YouTubeApiClient.SCOPE_YOUTUBE_FORCE_SSL))
        assertTrue(requestedScopeStrings.contains(YouTubeApiClient.SCOPE_YT_ANALYTICS_READONLY))
    }

    @Test
    fun `secure OAuth token storage preserves expiry, email, and granted scopes in Keystore`() = runTest {
        assertFalse(youtubeClient.isConnected())

        val testAccessToken = "ya29.a0AfH6SM_test_oauth_access_token_aura"
        val testRefreshToken = "1//04_test_refresh_token_offline"
        val testUserEmail = "verified_channel_owner@gmail.com"
        val scopes = listOf(
            YouTubeApiClient.SCOPE_YOUTUBE_UPLOAD,
            YouTubeApiClient.SCOPE_YOUTUBE_FORCE_SSL,
            YouTubeApiClient.SCOPE_YT_ANALYTICS_READONLY
        )

        youtubeClient.storeDirectAccessToken(
            accessToken = testAccessToken,
            expiresInSec = 3600L,
            refreshToken = testRefreshToken,
            userEmail = testUserEmail,
            scopes = scopes
        )

        assertTrue(youtubeClient.isConnected())
        assertFalse(youtubeClient.isTokenExpired())
        assertFalse(youtubeClient.isReauthorizationRequired())
        assertEquals(testUserEmail, youtubeClient.getConnectedUserEmail())
        assertEquals(scopes, youtubeClient.getGrantedScopes())

        // ensureValidAccessToken returns the current valid token without refreshing
        val tokenRes = youtubeClient.ensureValidAccessToken()
        assertTrue(tokenRes.isSuccess)
        assertEquals(testAccessToken, tokenRes.getOrThrow())

        // Snapshot reflects connected state
        val snap = youtubeClient.getAuthStateSnapshot()
        assertTrue(snap.isConnected)
        assertEquals(testUserEmail, snap.userEmail)
        assertEquals(scopes, snap.grantedScopes)
    }

    @Test
    fun `token expiry and reauthorization handling correctly identifies expired or revoked sessions`() = runTest {
        val expiredToken = "ya29.expired_token_test"
        // Store token that expired in the past
        vault.putSecret(YouTubeApiClient.KEY_ACCESS_TOKEN, expiredToken)
        vault.putSecret(YouTubeApiClient.KEY_TOKEN_EXPIRY_MS, (System.currentTimeMillis() - 10_000L).toString())

        assertTrue(youtubeClient.isTokenExpired())

        // When marked reauthorization required (e.g. after invalid_grant / HTTP 401)
        vault.putSecret(YouTubeApiClient.KEY_AUTH_STATUS, YouTubeApiClient.STATUS_REAUTHORIZATION_REQUIRED)
        assertTrue(youtubeClient.isReauthorizationRequired())
        // isConnected is false when reauthorization is required
        assertFalse(youtubeClient.isConnected())

        // ensureValidAccessToken rejects expired token requiring reauth
        val res = youtubeClient.ensureValidAccessToken()
        assertTrue(res.isFailure)
        assertTrue(res.exceptionOrNull()?.message?.contains("reconnect", ignoreCase = true) == true ||
            res.exceptionOrNull()?.message?.contains("connect", ignoreCase = true) == true)

        // Clear reauth flag
        youtubeClient.clearReauthorizationFlag()
        assertFalse(youtubeClient.isReauthorizationRequired())
    }

    @Test
    fun `OAuth access token is strictly required for uploads and private channel operations`() = runTest {
        // Given: No OAuth token configured
        assertFalse(youtubeClient.isConnected())

        // 1. fetchMyChannel must fail with unauthenticated error
        val channelRes = youtubeClient.fetchMyChannel()
        assertTrue(channelRes.isFailure)

        // 2. createPlaylist must fail without token
        val playlistRes = youtubeClient.createPlaylist("Test Playlist", "Desc")
        assertTrue(playlistRes.isFailure)

        // 3. uploadVideoResumable must fail without token
        val dummyMp4 = File(context.cacheDir, "test_reel.mp4").apply {
            writeBytes(ByteArray(1024))
        }
        val uploadRes = youtubeClient.uploadVideoResumable(
            mp4File = dummyMp4,
            title = "AURA Short",
            description = "Automation test",
            tags = listOf("ai", "shorts")
        )
        assertTrue(uploadRes.isFailure)

        // 4. uploadThumbnail must fail without token
        val dummyThumb = File(context.cacheDir, "test_thumb.jpg").apply {
            writeBytes(ByteArray(512))
        }
        val thumbRes = youtubeClient.uploadThumbnail("fake_video_id", dummyThumb)
        assertTrue(thumbRes.isFailure)
    }

    @Test
    fun `disconnectAccount clears tokens, email, scopes and marks session disconnected`() {
        youtubeClient.storeDirectAccessToken(
            accessToken = "sample_token",
            expiresInSec = 3600L,
            refreshToken = "sample_refresh",
            userEmail = "user@example.com"
        )
        assertTrue(youtubeClient.isConnected())

        youtubeClient.disconnectAccount()

        assertFalse(youtubeClient.isConnected())
        assertEquals(null, youtubeClient.getConnectedUserEmail())
        assertTrue(youtubeClient.getGrantedScopes().isEmpty())
        assertEquals(null, vault.getSecret(YouTubeApiClient.KEY_ACCESS_TOKEN))
        assertEquals(null, vault.getSecret(YouTubeApiClient.KEY_REFRESH_TOKEN))
        assertEquals(YouTubeApiClient.STATUS_DISCONNECTED, vault.getSecret(YouTubeApiClient.KEY_AUTH_STATUS))
    }
}
