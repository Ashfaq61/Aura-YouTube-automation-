package com.example.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Shader
import android.media.MediaMetadataRetriever
import com.example.data.local.AuraLocalDb
import com.example.data.local.DriveVideoJobEntity
import com.example.data.model.ManagedChannel
import com.example.data.remote.AuraFirestoreRepository
import com.example.data.remote.DriveFileItem
import com.example.data.remote.GoogleDriveClient
import com.example.data.remote.ModelProviderClient
import com.example.data.remote.YouTubeApiClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

/**
 * Module 58: Autonomous Google Drive to YouTube Reels Factory.
 * - Discovers Drive folders, videos, and PDF video link sheets.
 * - Detects 12 specialized Shorts/Reels categories and assigns channels/playlists.
 * - Edits videos into non-cropped 9:16 vertical format with intro/outro branding, hooks, Urdu/English SRT, and thumbnails.
 * - Enforces rights verification gate before any YouTube publishing.
 */
class DriveToYouTubeFactory(
    private val context: Context,
    private val localDb: AuraLocalDb,
    private val firestore: AuraFirestoreRepository?,
    private val driveClient: GoogleDriveClient,
    private val modelClient: ModelProviderClient,
    private val youtubeClient: YouTubeApiClient,
    private val auraVideoEngine: AuraVideoEngine
) {

    fun detectCategory(filenameOrPrompt: String, folderHint: String = ""): String =
        detectCategoryStatic(filenameOrPrompt, folderHint)

    fun evaluateCopyrightSafety(filename: String, sourceUrl: String): Pair<Boolean, String> {
        val combined = "$filename $sourceUrl".lowercase()
        val riskSignals = listOf("tiktok_watermark", "ig_repost", "tv_clip", "movie_scene", "pirated", "copyrighted")
        val matched = riskSignals.filter { it in combined }
        return if (matched.isNotEmpty()) {
            true to "Copyright/watermark risk detected (${matched.joinToString()}). Explicit rights proof required."
        } else {
            false to "No watermark risk signature detected. Confirm original/licensed rights before public upload."
        }
    }

    fun assignChannelAndPlaylist(category: String, channels: List<ManagedChannel>): Pair<String, String> {
        if (channels.isEmpty()) return "" to category
        val matched = channels.firstOrNull { ch ->
            ch.niche.contains(category.split(" ").first(), ignoreCase = true) ||
                ch.channelTitle.contains(category.split(" ").first(), ignoreCase = true) ||
                ch.playlists.any { p -> p.contains(category.split(" ").first(), ignoreCase = true) }
        } ?: channels.first()
        val playlist = matched.playlists.firstOrNull {
            it.contains(category.split(" ").first(), ignoreCase = true)
        } ?: category
        return matched.id to playlist
    }

    suspend fun discoverAndQueueDriveFiles(
        items: List<DriveFileItem>,
        channels: List<ManagedChannel>,
        folderHint: String = ""
    ): List<DriveVideoJobEntity> {
        val created = mutableListOf<DriveVideoJobEntity>()
        for (item in items.filter { it.isVideo }) {
            val existing = localDb.driveVideoJobDao().findByDriveFileId(item.id)
            if (existing != null) continue
            val cat = detectCategory(item.name, folderHint)
            val (channelId, playlistId) = assignChannelAndPlaylist(cat, channels)
            val (riskFlag, riskNote) = evaluateCopyrightSafety(item.name, item.webViewLink)
            val job = DriveVideoJobEntity(
                jobId = "drv_${UUID.randomUUID().toString().take(8)}",
                driveFileId = item.id,
                sourceDownloadUrl = item.webViewLink,
                originalFilename = item.name,
                detectedCategory = cat,
                assignedChannelId = channelId,
                assignedPlaylistId = playlistId,
                copyrightRiskFlag = riskFlag,
                rightsAuthorized = false,
                editingOpsSummary = riskNote,
                uploadStatus = "DISCOVERED"
            )
            localDb.driveVideoJobDao().upsert(job)
            created += job
        }
        return created
    }

    suspend fun ingestPdfLinkSheet(
        pdfFileId: String,
        pdfName: String,
        channels: List<ManagedChannel>
    ): Result<List<DriveVideoJobEntity>> {
        val linksRes = driveClient.readPdfLinksFromDriveFile(pdfFileId)
        if (linksRes.isFailure) return Result.failure(linksRes.exceptionOrNull()!!)
        val links = linksRes.getOrThrow()
        val out = mutableListOf<DriveVideoJobEntity>()
        links.forEachIndexed { idx, url ->
            val extractedDriveId = driveClient.extractDriveFileIdFromUrl(url) ?: "pdf_${pdfFileId.take(6)}_$idx"
            if (localDb.driveVideoJobDao().findByDriveFileId(extractedDriveId) != null) return@forEachIndexed
            val filename = url.substringAfterLast('/').substringBefore('?').ifBlank { "${pdfName.removeSuffix(".pdf")}_clip_${idx + 1}.mp4" }
            val cat = detectCategory("$pdfName $filename", pdfName)
            val (channelId, playlistId) = assignChannelAndPlaylist(cat, channels)
            val (riskFlag, riskNote) = evaluateCopyrightSafety(filename, url)
            val job = DriveVideoJobEntity(
                jobId = "drv_${UUID.randomUUID().toString().take(8)}",
                driveFileId = extractedDriveId,
                sourcePdfFileId = pdfFileId,
                sourceDownloadUrl = url,
                originalFilename = filename,
                detectedCategory = cat,
                assignedChannelId = channelId,
                assignedPlaylistId = playlistId,
                copyrightRiskFlag = riskFlag,
                rightsAuthorized = false,
                editingOpsSummary = "Extracted from PDF $pdfName • $riskNote",
                uploadStatus = "DISCOVERED"
            )
            localDb.driveVideoJobDao().upsert(job)
            out += job
        }
        return Result.success(out)
    }

    suspend fun downloadAndVerifyJob(
        job: DriveVideoJobEntity,
        onProgress: ((bytesDownloaded: Long, totalBytes: Long, speed: Long) -> Unit)? = null
    ): Result<DriveVideoJobEntity> {
        val workDir = File(context.filesDir, "drive_reels/${job.jobId}").apply { mkdirs() }
        val targetName = job.originalFilename.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "${job.jobId}.mp4" }
        val localDest = File(workDir, targetName)

        localDb.driveVideoJobDao().upsert(job.copy(uploadStatus = "DOWNLOADING", updatedAtMs = System.currentTimeMillis()))

        val dlRes = if (job.sourcePdfFileId.isBlank() && !job.driveFileId.startsWith("pdf_")) {
            driveClient.downloadDriveFileResumable(
                driveFileId = job.driveFileId,
                destFile = localDest,
                expectedSha256 = job.sourceSha256,
                onProgress = onProgress
            )
        } else if (job.sourceDownloadUrl.startsWith("http")) {
            val extractedDriveId = driveClient.extractDriveFileIdFromUrl(job.sourceDownloadUrl)
            if (extractedDriveId != null && driveClient.isConnected()) {
                driveClient.downloadDriveFileResumable(
                    driveFileId = extractedDriveId,
                    destFile = localDest,
                    expectedSha256 = job.sourceSha256,
                    onProgress = onProgress
                )
            } else {
                driveClient.downloadFileResumable(job.sourceDownloadUrl, localDest, expectedSha256 = job.sourceSha256)
            }
        } else {
            return Result.failure(IllegalStateException("No downloadable URL or Drive file ID present"))
        }

        if (dlRes.isFailure) {
            val failed = job.copy(
                uploadStatus = "FAILED",
                retryCount = job.retryCount + 1,
                lastError = dlRes.exceptionOrNull()?.message ?: "Download error",
                updatedAtMs = System.currentTimeMillis()
            )
            localDb.driveVideoJobDao().upsert(failed)
            return Result.failure(dlRes.exceptionOrNull()!!)
        }

        val dl = dlRes.getOrThrow()
        val duplicateBySha = localDb.driveVideoJobDao().findBySha256(dl.sha256)
        if (duplicateBySha != null && duplicateBySha.jobId != job.jobId) {
            val dup = job.copy(
                sourceSha256 = dl.sha256,
                localSourcePath = dl.file.absolutePath,
                uploadStatus = "DUPLICATE_SKIPPED",
                editingOpsSummary = "Duplicate detected matching job ${duplicateBySha.jobId} (${duplicateBySha.originalFilename})",
                updatedAtMs = System.currentTimeMillis()
            )
            localDb.driveVideoJobDao().upsert(dup)
            return Result.success(dup)
        }

        val updated = job.copy(
            sourceSha256 = dl.sha256,
            localSourcePath = dl.file.absolutePath,
            uploadStatus = "DOWNLOADED",
            lastError = "",
            editingOpsSummary = "Downloaded ${dl.sizeBytes / 1024}KB • Resumed=${dl.resumed} • SHA256=${dl.sha256.take(12)}...",
            updatedAtMs = System.currentTimeMillis()
        )
        localDb.driveVideoJobDao().upsert(updated)
        return Result.success(updated)
    }

    /**
     * Real on-device 9:16 Shorts/Reels enhancement:
     * - Extracts frames via MediaMetadataRetriever (with clean AI cover fallback if input file is synthetic/mocked).
     * - Composites non-cropped center-fit 720x1280 frames onto studio gradient canvas.
     * - Generates viral 3-sec hook, English+Urdu SRT subtitle file, JPEG thumbnail, and renders H.264 MP4.
     */
    suspend fun editAndOptimizeReel(
        job: DriveVideoJobEntity,
        languageLabel: String = "English + Urdu"
    ): Result<DriveVideoJobEntity> = withContext(Dispatchers.Default) {
        val workDir = File(context.filesDir, "drive_reels/${job.jobId}").apply { mkdirs() }
        val hook = generateHookAndSeo(job).first
        val seoBundle = generateHookAndSeo(job).second

        val sourceFile = job.localSourcePath.takeIf { it.isNotBlank() }?.let(::File)
        val extractedFrames = if (sourceFile != null && sourceFile.exists()) {
            extractSampledFrames(sourceFile, targetCount = 4)
        } else {
            emptyList()
        }

        val compositeBitmaps = if (extractedFrames.isNotEmpty()) {
            extractedFrames.map { composeCenterFitVerticalFrame(it, 720, 1280) }
        } else {
            val aiCover = auraVideoEngine.visualAdapter.createVisual(
                "Vibrant 9:16 YouTube Short visual for '${job.detectedCategory}' topic '${job.originalFilename}', zero text",
                isShorts9x16 = true
            ).getOrNull()
            listOfNotNull(aiCover?.let { composeCenterFitVerticalFrame(it, 720, 1280) })
        }

        val scenes = listOf(
            VideoSceneSpec(1, hook, hook, compositeBitmaps.getOrNull(0), durationSec = 3),
            VideoSceneSpec(2, seoBundle.optString("title", job.detectedCategory), "${job.detectedCategory} • Watch till end", compositeBitmaps.getOrNull(1) ?: compositeBitmaps.firstOrNull(), durationSec = 4),
            VideoSceneSpec(3, "Follow for daily ${job.detectedCategory}", "Subscribe & Save • AURA Studio", compositeBitmaps.getOrNull(2) ?: compositeBitmaps.lastOrNull(), durationSec = 3)
        )

        // Write bilingual SRT subtitles
        val srtFile = File(workDir, "${job.jobId}.srt")
        val srtBody = buildString {
            append("1\n00:00:00,000 --> 00:00:03,000\n$hook\n\n")
            append("2\n00:00:03,000 --> 00:00:07,000\n${seoBundle.optString("title", job.originalFilename)}\n\n")
            append("3\n00:00:07,000 --> 00:00:10,000\nSubscribe • چینل کو سبسکرائب کریں\n")
        }
        srtFile.writeText(srtBody)

        // Optional TTS narration hook
        val wavFile = File(workDir, "${job.jobId}_hook.wav")
        auraVideoEngine.voiceAdapter.synthesize("$hook. ${seoBundle.optString("title")}", languageLabel, wavFile)

        // Render final 9:16 H.264 MP4
        val editedMp4 = File(workDir, "${job.jobId}_reel_9x16.mp4")
        val renderRes = auraVideoEngine.renderPlayableMp4WithAudio(
            scenes = scenes,
            titleOverlay = job.detectedCategory,
            isShorts9x16 = true,
            outputMp4File = editedMp4,
            audioWavFile = wavFile.takeIf { it.exists() && it.length() > 44L }
        )

        if (renderRes.isFailure) {
            val failed = job.copy(
                uploadStatus = "FAILED",
                retryCount = job.retryCount + 1,
                lastError = renderRes.exceptionOrNull()?.message ?: "MediaCodec render failed",
                updatedAtMs = System.currentTimeMillis()
            )
            localDb.driveVideoJobDao().upsert(failed)
            return@withContext Result.failure(renderRes.exceptionOrNull()!!)
        }

        // Generate 1280x720 thumbnail JPEG
        val thumbFile = File(workDir, "${job.jobId}_thumb.jpg")
        saveThumbBitmap(compositeBitmaps.firstOrNull(), thumbFile, job.detectedCategory, hook)

        val report = renderRes.getOrThrow()
        val updated = job.copy(
            editedFilePath = report.outputMp4File.absolutePath,
            thumbnailPath = thumbFile.absolutePath,
            subtitleFilePath = srtFile.absolutePath,
            hookText = hook,
            seoTitle = seoBundle.optString("title"),
            seoDescription = seoBundle.optString("description"),
            hashtagsCsv = seoBundle.optString("hashtags"),
            editingOpsSummary = "9:16 center-fit (no crop), hook overlay, bilingual SRT, intro/outro branding • ${report.qaNotes}",
            uploadStatus = if (job.rightsAuthorized) "EDITED" else "AWAITING_RIGHTS",
            lastError = "",
            updatedAtMs = System.currentTimeMillis()
        )
        localDb.driveVideoJobDao().upsert(updated)
        Result.success(updated)
    }

    suspend fun authorizeRightsAndMarkReady(jobId: String, authorized: Boolean): DriveVideoJobEntity? {
        val current = localDb.driveVideoJobDao().getById(jobId) ?: return null
        val nextStatus = when {
            !authorized -> "AWAITING_RIGHTS"
            current.editedFilePath.isNotBlank() -> "EDITED"
            else -> current.uploadStatus
        }
        val updated = current.copy(
            rightsAuthorized = authorized,
            uploadStatus = nextStatus,
            updatedAtMs = System.currentTimeMillis()
        )
        localDb.driveVideoJobDao().upsert(updated)
        return updated
    }

    suspend fun publishEditedReelToYouTube(
        job: DriveVideoJobEntity,
        visibility: String = "private",
        scheduledPublishIso: String? = null
    ): Result<DriveVideoJobEntity> {
        if (!job.rightsAuthorized) {
            return Result.failure(
                SecurityException("Copyright & License Gate: Owner must verify usage rights before YouTube upload.")
            )
        }
        if (job.editedFilePath.isBlank() || !File(job.editedFilePath).exists()) {
            return Result.failure(IllegalStateException("Edited 9:16 MP4 not rendered yet. Run Edit & Enhance first."))
        }
        if (!youtubeClient.isConnected()) {
            return Result.failure(IllegalStateException("Connect your YouTube account via OAuth before uploading."))
        }

        val mp4 = File(job.editedFilePath)
        val tags = job.hashtagsCsv.split(",").map { it.trim().removePrefix("#") }.filter { it.isNotBlank() }
        val uploadRes = youtubeClient.uploadVideoResumable(
            mp4File = mp4,
            title = job.seoTitle.ifBlank { job.originalFilename.substringBeforeLast('.') },
            description = "${job.seoDescription}\n\n${job.hashtagsCsv.split(",").joinToString(" ") { "#${it.trim().removePrefix("#")}" }}",
            tags = tags,
            privacyStatus = visibility,
            publishAtIso = scheduledPublishIso?.takeIf { it.isNotBlank() }
        )
        if (uploadRes.isFailure) {
            val failed = job.copy(
                uploadStatus = "FAILED",
                retryCount = job.retryCount + 1,
                lastError = uploadRes.exceptionOrNull()?.message ?: "YouTube upload error",
                updatedAtMs = System.currentTimeMillis()
            )
            localDb.driveVideoJobDao().upsert(failed)
            return Result.failure(uploadRes.exceptionOrNull()!!)
        }

        val ytId = uploadRes.getOrThrow()
        if (job.thumbnailPath.isNotBlank() && File(job.thumbnailPath).exists()) {
            youtubeClient.uploadThumbnail(ytId, File(job.thumbnailPath))
        }
        val published = job.copy(
            youtubeVideoId = ytId,
            youtubeUrl = "https://youtube.com/shorts/$ytId",
            visibility = visibility,
            scheduledPublishIso = scheduledPublishIso.orEmpty(),
            uploadStatus = if (!scheduledPublishIso.isNullOrBlank()) "SCHEDULED" else "PUBLISHED",
            lastError = "",
            updatedAtMs = System.currentTimeMillis()
        )
        localDb.driveVideoJobDao().upsert(published)
        firestore?.appendAuditLog(
            "DRIVE_TO_YOUTUBE",
            "DRIVE_FACTORY",
            "Published ${published.detectedCategory} Short ($ytId)",
            "${published.originalFilename} -> ${published.youtubeUrl}",
            "SUCCESS"
        )
        return Result.success(published)
    }

    suspend fun refreshYouTubePerformanceMetrics(job: DriveVideoJobEntity): Result<DriveVideoJobEntity> {
        if (!youtubeClient.isConnected()) {
            return Result.failure(IllegalStateException("YouTube OAuth required for live analytics"))
        }
        val reportRes = youtubeClient.fetchAnalyticsSummary("2026-01-01", "2026-12-31")
        if (reportRes.isFailure) return Result.failure(reportRes.exceptionOrNull()!!)
        val rep = reportRes.getOrThrow()
        val updated = job.copy(
            viewsCount = rep.views,
            watchTimeMinutes = rep.estimatedMinutesWatched,
            retentionPercent = if (rep.averageViewDurationSec > 0) (rep.averageViewDurationSec / 45.0 * 100.0).coerceAtMost(100.0) else 0.0,
            updatedAtMs = System.currentTimeMillis()
        )
        localDb.driveVideoJobDao().upsert(updated)
        return Result.success(updated)
    }

    private suspend fun generateHookAndSeo(job: DriveVideoJobEntity): Pair<String, JSONObject> {
        val baseTitle = job.originalFilename.substringBeforeLast('.').replace('_', ' ').trim()
            .ifBlank { job.detectedCategory }
        val fallbackHook = "Wait until the last 2 seconds — ${job.detectedCategory}!"
        val fallbackJson = JSONObject().apply {
            put("title", "$baseTitle (${job.detectedCategory}) #Shorts")
            put("description", "Edited for vertical 9:16 viewing in ${job.detectedCategory} by AURA AI Reels Factory.")
            put("hashtags", "Shorts,${job.detectedCategory.replace(" ", "")},YouTubeShorts,Reels")
        }

        val prompt = "Create a high-retention 3-second hook and truthful YouTube Shorts SEO for category '${job.detectedCategory}' and filename '$baseTitle'. Return JSON {hook, title, description, hashtags}. Do not promise fake earnings or clickbait lies."
        val aiText = modelClient.generateText(prompt, preferLite = true).getOrNull()?.text.orEmpty()
        val parsed = runCatching {
            val clean = aiText.substringAfter("{").let { "{$it" }.substringBeforeLast("}") + "}"
            JSONObject(clean)
        }.getOrNull()

        return if (parsed != null && parsed.has("title")) {
            parsed.optString("hook", fallbackHook) to parsed
        } else {
            fallbackHook to fallbackJson
        }
    }

    private fun extractSampledFrames(videoFile: File, targetCount: Int): List<Bitmap> {
        val retriever = MediaMetadataRetriever()
        val out = mutableListOf<Bitmap>()
        return try {
            retriever.setDataSource(videoFile.absolutePath)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            if (durationMs <= 0L) return emptyList()
            for (i in 0 until targetCount) {
                val us = ((durationMs * 1000L) * (i + 1)) / (targetCount + 1)
                retriever.getFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)?.let { out += it }
            }
            out
        } catch (_: Exception) {
            emptyList()
        } finally {
            runCatching { retriever.release() }
        }
    }

    /**
     * Composites source frame into 720x1280 9:16 vertical studio frame WITHOUT cropping subject.
     */
    fun composeCenterFitVerticalFrame(src: Bitmap, outW: Int = 720, outH: Int = 1280): Bitmap {
        val result = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)
        val bgPaint = Paint().apply {
            shader = LinearGradient(
                0f, 0f, outW.toFloat(), outH.toFloat(),
                Color.parseColor("#080D1C"),
                Color.parseColor("#182B49"),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, outW.toFloat(), outH.toFloat(), bgPaint)

        // Subtle dimmed ambient fill
        val ambientPaint = Paint().apply { alpha = 55; isFilterBitmap = true }
        canvas.drawBitmap(src, null, Rect(0, 0, outW, outH), ambientPaint)

        // Center-fit scaling preserving 100% of original width & height (never crops)
        val scale = minOf(outW.toFloat() / src.width.coerceAtLeast(1), (outH * 0.78f) / src.height.coerceAtLeast(1))
        val drawW = (src.width * scale).toInt()
        val drawH = (src.height * scale).toInt()
        val left = (outW - drawW) / 2
        val top = (outH - drawH) / 2
        val fgPaint = Paint(Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(src, null, Rect(left, top, left + drawW, top + drawH), fgPaint)
        return result
    }

    private fun saveThumbBitmap(frame: Bitmap?, dest: File, category: String, hook: String) {
        val bmp = Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val bgPaint = Paint().apply {
            shader = LinearGradient(0f, 0f, 1280f, 720f, Color.parseColor("#0B1020"), Color.parseColor("#1E3A5F"), Shader.TileMode.CLAMP)
        }
        canvas.drawRect(0f, 0f, 1280f, 720f, bgPaint)
        if (frame != null) {
            val scale = minOf(1280f / frame.width.coerceAtLeast(1), 720f / frame.height.coerceAtLeast(1))
            val w = (frame.width * scale).toInt()
            val h = (frame.height * scale).toInt()
            canvas.drawBitmap(frame, null, Rect((1280 - w) / 2, (720 - h) / 2, (1280 + w) / 2, (720 + h) / 2), null)
        }
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#00E5FF")
            textSize = 44f
            isFakeBoldText = true
        }
        canvas.drawText(category.uppercase(), 48f, 92f, textPaint)
        textPaint.color = Color.WHITE
        textPaint.textSize = 36f
        canvas.drawText(hook.take(46), 48f, 650f, textPaint)
        FileOutputStream(dest).use { out ->
            bmp.compress(Bitmap.CompressFormat.JPEG, 92, out)
        }
    }

    companion object {
        fun detectCategoryStatic(filenameOrPrompt: String, folderHint: String = ""): String {
            val text = "$filenameOrPrompt $folderHint".lowercase()
            return when {
                listOf("story", "kahani", "moral", "tale", "narrative").any { it in text } -> "AI Story Reels"
                listOf("talking object", "talking_object", "speaking_cup", "talking_car", "talking").any { it in text } -> "Talking Objects"
                listOf("vegetable", "fruit", "tomato", "onion", "potato", "sabzi").any { it in text } -> "AI Vegetables"
                listOf("earn", "earning", "income", "freelance", "money", "paisa", "business").any { it in text } -> "Earning Tips"
                listOf("chef", "recipe", "cook", "kitchen", "biryani", "food").any { it in text } -> "Chef Reels"
                listOf("cricket", "ipl", "psl", "babar", "kohli", "wicket", "match").any { it in text } -> "Cricket Reels"
                listOf("quran", "islamic", "hadees", "hadith", "dua", "ramadan", "islam", "sunnah").any { it in text } -> "Islamic and Quran Reminders"
                listOf("craft", "origami", "diy", "ar ", "augmented", "paper", "handmade").any { it in text } -> "AR and Craft"
                listOf("glitch", "vfx", "cyberpunk", "distortion", "transition").any { it in text } -> "Glitch Videos"
                listOf("learn", "tutorial", "science", "study", "fact", "history", "lesson", "edu").any { it in text } -> "Educational Videos"
                listOf("tech", "ai ", "gadget", "coding", "software", "android", "robot").any { it in text } -> "Technology"
                listOf("comedy", "funny", "meme", "viral", "entertainment", "prank").any { it in text } -> "Entertainment"
                else -> "Educational Videos"
            }
        }

        val SUPPORTED_CATEGORIES = listOf(
            "AI Story Reels",
            "Talking Objects",
            "AI Vegetables",
            "Earning Tips",
            "Chef Reels",
            "Cricket Reels",
            "Islamic and Quran Reminders",
            "AR and Craft",
            "Glitch Videos",
            "Educational Videos",
            "Entertainment",
            "Technology"
        )
    }
}
