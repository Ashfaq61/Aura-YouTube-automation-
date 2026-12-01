package com.example.media

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.core.CryptoVault
import com.example.data.local.AuraLocalDb
import com.example.data.remote.GoogleDriveClient

/**
 * Background WorkManager periodic worker for automatic Google Drive folder monitoring.
 * Detects newly added videos, prevents duplicate processing, applies exclusion rules,
 * and notifies the user.
 */
class DriveFolderMonitorWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    private val notificationManager =
        appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    override suspend fun doWork(): Result {
        val folderId = inputData.getString(KEY_FOLDER_ID) ?: return Result.success()
        val folderName = inputData.getString(KEY_FOLDER_NAME) ?: "Drive Folder"
        val excludeCsv = inputData.getString(KEY_EXCLUDE_PATTERNS).orEmpty()
        val excludePatterns = excludeCsv.split(",").map { it.trim() }.filter { it.isNotBlank() }

        val vault = CryptoVault(applicationContext)
        val driveClient = GoogleDriveClient(vault)
        if (!driveClient.isConnected()) {
            return Result.success()
        }

        val localDb = AuraLocalDb.getInstance(applicationContext)
        val existingJobs = localDb.driveVideoJobDao().getAllOnce()
        val knownDriveIds = existingJobs.map { it.driveFileId }.toSet()

        val newVideosRes = driveClient.checkForNewVideosInFolder(folderId, knownDriveIds, excludePatterns)
        if (newVideosRes.isFailure) {
            return Result.retry()
        }

        val newVideos = newVideosRes.getOrThrow()
        if (newVideos.isEmpty()) {
            return Result.success(workDataOf(KEY_NEW_FILES_COUNT to 0))
        }

        // Queue newly detected videos
        for (video in newVideos) {
            val cat = DriveToYouTubeFactory.detectCategoryStatic(video.name, folderName)
            val job = com.example.data.local.DriveVideoJobEntity(
                jobId = "drv_${java.util.UUID.randomUUID().toString().take(8)}",
                driveFileId = video.id,
                sourceDownloadUrl = video.webViewLink,
                originalFilename = video.name,
                detectedCategory = cat,
                rightsAuthorized = false, // Require explicit rights approval before upload
                editingOpsSummary = "Discovered via automatic Drive monitoring in '$folderName'",
                uploadStatus = "DISCOVERED"
            )
            localDb.driveVideoJobDao().upsert(job)
        }

        createNotificationChannel()
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setContentTitle("New Drive Videos Detected")
            .setContentText("Discovered ${newVideos.size} new video(s) in '$folderName'. Ready for review.")
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setAutoCancel(true)
            .build()
        notificationManager.notify(NOTIFICATION_ID, notification)

        return Result.success(workDataOf(KEY_NEW_FILES_COUNT to newVideos.size))
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Drive Folder Monitor",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Alerts when new videos are discovered in monitored Google Drive folders"
            }
            notificationManager.createNotificationChannel(channel)
        }
    }

    companion object {
        const val CHANNEL_ID = "aura_drive_monitor"
        const val NOTIFICATION_ID = 5821
        const val KEY_FOLDER_ID = "folder_id"
        const val KEY_FOLDER_NAME = "folder_name"
        const val KEY_EXCLUDE_PATTERNS = "exclude_patterns"
        const val KEY_NEW_FILES_COUNT = "new_files_count"
    }
}
