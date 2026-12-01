package com.example.media

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.R
import com.example.core.CryptoVault
import com.example.data.local.AuraLocalDb
import com.example.data.remote.GoogleDriveClient
import java.io.File

/**
 * Background WorkManager worker for resilient, network-aware Google Drive video downloads.
 * Supports resumption, SHA-256 integrity verification, storage awareness, and cancellation.
 */
class DriveDownloadWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    private val notificationManager =
        appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    override suspend fun doWork(): Result {
        val driveFileId = inputData.getString(KEY_DRIVE_FILE_ID) ?: return Result.failure()
        val jobId = inputData.getString(KEY_JOB_ID) ?: driveFileId
        val destPath = inputData.getString(KEY_DEST_PATH)
        val expectedSha256 = inputData.getString(KEY_EXPECTED_SHA256).orEmpty()
        val filename = inputData.getString(KEY_FILENAME) ?: "drive_video.mp4"

        val localDb = AuraLocalDb.getInstance(applicationContext)
        val vault = CryptoVault(applicationContext)
        val driveClient = GoogleDriveClient(vault)

        val destFile = if (!destPath.isNullOrBlank()) {
            File(destPath)
        } else {
            val dir = File(applicationContext.filesDir, "drive_videos")
            dir.mkdirs()
            File(dir, "${jobId}_$filename")
        }

        createNotificationChannel()
        val notificationId = jobId.hashCode()

        // Set initial foreground info if supported
        runCatching {
            val foregroundInfo = createForegroundInfo(notificationId, filename, 0, "Starting download...")
            setForeground(foregroundInfo)
        }

        var lastProgressReportMs = 0L

        val downloadResult = driveClient.downloadDriveFileResumable(
            driveFileId = driveFileId,
            destFile = destFile,
            expectedSha256 = expectedSha256,
            onProgress = { downloaded, total, speed ->
                val now = System.currentTimeMillis()
                if (now - lastProgressReportMs >= 800) {
                    lastProgressReportMs = now
                    val pct = if (total > 0L) ((downloaded * 100) / total).toInt().coerceIn(0, 100) else 0
                    val speedStr = "${com.example.data.remote.DriveFileItem.formatByteSize(speed)}/s"

                    setProgressAsync(
                        workDataOf(
                            PROGRESS_KEY_BYTES to downloaded,
                            PROGRESS_KEY_TOTAL to total,
                            PROGRESS_KEY_PERCENT to pct,
                            PROGRESS_KEY_SPEED to speed
                        )
                    )

                    val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
                        .setContentTitle("Downloading $filename")
                        .setContentText("$pct% • $speedStr")
                        .setSmallIcon(android.R.drawable.stat_sys_download)
                        .setProgress(100, pct, total <= 0L)
                        .setOngoing(true)
                        .build()
                    notificationManager.notify(notificationId, notification)
                }
            },
            isPaused = { isStopped },
            isCancelled = { isStopped }
        )

        if (downloadResult.isFailure) {
            val err = downloadResult.exceptionOrNull()?.message ?: "Download failed"
            val existingJob = localDb.driveVideoJobDao().getById(jobId)
            if (existingJob != null) {
                localDb.driveVideoJobDao().upsert(
                    existingJob.copy(
                        uploadStatus = "FAILED",
                        lastError = err,
                        updatedAtMs = System.currentTimeMillis()
                    )
                )
            }
            notificationManager.cancel(notificationId)
            return if (runAttemptCount < 3) Result.retry() else Result.failure(workDataOf(KEY_ERROR to err))
        }

        val downloadedFile = downloadResult.getOrThrow()
        val existingJob = localDb.driveVideoJobDao().getById(jobId)
        if (existingJob != null) {
            localDb.driveVideoJobDao().upsert(
                existingJob.copy(
                    localSourcePath = downloadedFile.file.absolutePath,
                    sourceSha256 = downloadedFile.sha256,
                    uploadStatus = "DOWNLOADED",
                    lastError = "",
                    updatedAtMs = System.currentTimeMillis()
                )
            )
        }

        // Final notification update
        val finishedNotif = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setContentTitle("Downloaded $filename")
            .setContentText("Integrity verified (SHA-256). Ready for AI editing.")
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setAutoCancel(true)
            .build()
        notificationManager.notify(notificationId, finishedNotif)

        return Result.success(
            workDataOf(
                KEY_DEST_PATH to downloadedFile.file.absolutePath,
                KEY_SHA256 to downloadedFile.sha256,
                KEY_SIZE to downloadedFile.sizeBytes
            )
        )
    }

    private fun createForegroundInfo(notificationId: Int, filename: String, pct: Int, subtext: String): ForegroundInfo {
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setContentTitle("Downloading $filename")
            .setContentText(subtext)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setProgress(100, pct, true)
            .setOngoing(true)
            .build()

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(notificationId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(notificationId, notification)
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Google Drive Downloads",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows progress of Google Drive background video downloads"
            }
            notificationManager.createNotificationChannel(channel)
        }
    }

    companion object {
        const val CHANNEL_ID = "aura_drive_downloads"
        const val KEY_DRIVE_FILE_ID = "drive_file_id"
        const val KEY_JOB_ID = "job_id"
        const val KEY_FILENAME = "filename"
        const val KEY_DEST_PATH = "dest_path"
        const val KEY_EXPECTED_SHA256 = "expected_sha256"
        const val KEY_SHA256 = "sha256"
        const val KEY_SIZE = "size"
        const val KEY_ERROR = "error"

        const val PROGRESS_KEY_BYTES = "bytes"
        const val PROGRESS_KEY_TOTAL = "total"
        const val PROGRESS_KEY_PERCENT = "percent"
        const val PROGRESS_KEY_SPEED = "speed"
    }
}
