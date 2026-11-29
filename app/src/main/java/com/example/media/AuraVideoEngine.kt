package com.example.media

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.util.Log
import com.example.data.remote.ModelProviderClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Isolated Engine Adapters following V7.0 modular architecture (inspired by verified patterns from
 * darkzOGx/youtube-automation-agent + AURA native Android hardware capabilities).
 */
interface VoiceSynthesisAdapter {
    val adapterName: String
    suspend fun synthesize(text: String, language: String, outFile: File): Result<File>
}

interface VisualSceneAdapter {
    val adapterName: String
    suspend fun createVisual(prompt: String, isShorts9x16: Boolean): Result<Bitmap>
}

interface VideoRenderAdapter {
    val adapterName: String
    suspend fun render(
        scenes: List<VideoSceneSpec>,
        titleOverlay: String,
        isShorts9x16: Boolean,
        outputMp4File: File,
        audioWavFile: File?
    ): Result<RenderQualityReport>
}

class AndroidTtsVoiceAdapter(private val legacyEngine: VoiceAndVideoEngine) : VoiceSynthesisAdapter {
    override val adapterName: String = "AndroidMultilingualTTS"
    override suspend fun synthesize(text: String, language: String, outFile: File): Result<File> =
        legacyEngine.synthesizeNarrationWav(text, language, outFile)
}

class GeminiVisualSceneAdapter(private val modelClient: ModelProviderClient) : VisualSceneAdapter {
    override val adapterName: String = "NanoBanana2.1"
    override suspend fun createVisual(prompt: String, isShorts9x16: Boolean): Result<Bitmap> =
        modelClient.generateImageBitmap(prompt, landscape16x9 = !isShorts9x16)
}

/**
 * Unified AURA Video Engine (V7.0):
 * - Multi-channel isolated output directories
 * - Swappable Voice, Visual, and Render adapters
 * - Attempts real PCM-WAV -> AAC audio track + H.264 video track MP4 muxing with automatic safe fallback
 *   to video-only MP4 if an audio codec is unavailable on the current hardware.
 */
class AuraVideoEngine(
    private val context: Context,
    private val legacyEngine: VoiceAndVideoEngine,
    private val modelClient: ModelProviderClient
) {
    val voiceAdapter: VoiceSynthesisAdapter = AndroidTtsVoiceAdapter(legacyEngine)
    val visualAdapter: VisualSceneAdapter = GeminiVisualSceneAdapter(modelClient)

    fun resolveChannelJobDir(channelId: String, jobId: String): File {
        val safeChannel = channelId.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "default_channel" }
        val safeJob = jobId.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "job_0" }
        return File(context.filesDir, "aura_media/$safeChannel/$safeJob").apply { mkdirs() }
    }

    suspend fun renderPlayableMp4WithAudio(
        scenes: List<VideoSceneSpec>,
        titleOverlay: String,
        isShorts9x16: Boolean,
        outputMp4File: File,
        audioWavFile: File?
    ): Result<RenderQualityReport> = withContext(Dispatchers.Default) {
        val videoOnlyFile = File(outputMp4File.parentFile, "${outputMp4File.nameWithoutExtension}_vonly.mp4")
        val baseRender = legacyEngine.renderMp4Video(
            scenes = scenes,
            titleOverlay = titleOverlay,
            isShorts9x16 = isShorts9x16,
            outputMp4File = videoOnlyFile,
            audioWavFile = audioWavFile
        )
        if (baseRender.isFailure) return@withContext baseRender
        val baseReport = baseRender.getOrThrow()

        // If we have a valid PCM WAV track, encode to AAC and mux audio + video into final MP4
        if (audioWavFile != null && audioWavFile.exists() && audioWavFile.length() > 44L) {
            val muxedOk = runCatching {
                muxVideoWithWavAsAac(videoOnlyFile, audioWavFile, outputMp4File)
            }.getOrDefault(false)

            if (muxedOk && outputMp4File.exists() && outputMp4File.length() > 4096L) {
                videoOnlyFile.delete()
                val verified = verifyMp4Metadata(outputMp4File)
                return@withContext Result.success(
                    baseReport.copy(
                        outputMp4File = outputMp4File,
                        durationMs = verified.first.coerceAtLeast(baseReport.durationMs),
                        fileSizeBytes = outputMp4File.length(),
                        passedQa = verified.second,
                        qaNotes = "Verified H.264+AAC MP4 (${baseReport.width}x${baseReport.height}, ${verified.first}ms, ${outputMp4File.length() / 1024}KB, hasAudio=${verified.third})"
                    )
                )
            }
        }

        // Fallback: move verified H.264 video-only MP4 into target path
        if (outputMp4File.exists()) outputMp4File.delete()
        if (!videoOnlyFile.renameTo(outputMp4File)) {
            videoOnlyFile.copyTo(outputMp4File, overwrite = true)
            videoOnlyFile.delete()
        }
        Result.success(baseReport.copy(outputMp4File = outputMp4File))
    }

    private fun verifyMp4Metadata(mp4: File): Triple<Long, Boolean, Boolean> {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(mp4.absolutePath)
            val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val hasVideo = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) == "yes"
            val hasAudio = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes"
            Triple(duration, hasVideo && mp4.length() > 4096L && duration > 0L, hasAudio)
        } finally {
            retriever.release()
        }
    }

    private fun muxVideoWithWavAsAac(videoMp4: File, wavFile: File, finalMp4: File): Boolean {
        val wavHeader = ByteArray(44)
        FileInputStream(wavFile).use { fis ->
            if (fis.read(wavHeader) < 44) return false
        }
        val riff = String(wavHeader, 0, 4)
        if (riff != "RIFF") return false
        val bb = ByteBuffer.wrap(wavHeader).order(ByteOrder.LITTLE_ENDIAN)
        val channels = bb.getShort(22).toInt().coerceIn(1, 2)
        val sampleRate = bb.getInt(24).takeIf { it in 8000..48000 } ?: 22050
        val pcmTotalBytes = (wavFile.length() - 44L).coerceAtLeast(0L)
        if (pcmTotalBytes < 1024L) return false

        val extractor = android.media.MediaExtractor()
        extractor.setDataSource(videoMp4.absolutePath)
        var videoTrackSourceIdx = -1
        var videoFormat: MediaFormat? = null
        for (i in 0 until extractor.trackCount) {
            val fmt = extractor.getTrackFormat(i)
            val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
            if (mime.startsWith("video/")) {
                videoTrackSourceIdx = i
                videoFormat = fmt
                break
            }
        }
        if (videoTrackSourceIdx < 0 || videoFormat == null) {
            extractor.release()
            return false
        }

        if (finalMp4.exists()) finalMp4.delete()
        val muxer = MediaMuxer(finalMp4.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        val audioEncoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        return try {
            val audioFmt = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, channels).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, 96_000)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
            }
            audioEncoder.configure(audioFmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            audioEncoder.start()

            val muxVideoTrack = muxer.addTrack(videoFormat)
            var muxAudioTrack = -1
            var muxerStarted = false

            // Wait for audio encoder output format before starting muxer
            val info = MediaCodec.BufferInfo()
            val pcmInput = FileInputStream(wavFile).apply { skip(44L) }
            val chunk = ByteArray(4096)
            var inputDone = false
            var outputDone = false
            var totalSamplesWritten = 0L
            val bytesPerSampleAllChannels = 2 * channels

            val pendingAudioSamples = mutableListOf<Pair<ByteArray, MediaCodec.BufferInfo>>()

            pcmInput.use { stream ->
                while (!outputDone) {
                    if (!inputDone) {
                        val inIdx = audioEncoder.dequeueInputBuffer(5000L)
                        if (inIdx >= 0) {
                            val buf = audioEncoder.getInputBuffer(inIdx)
                            val read = stream.read(chunk)
                            if (read <= 0) {
                                audioEncoder.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else if (buf != null) {
                                buf.clear()
                                buf.put(chunk, 0, read)
                                val ptsUs = (totalSamplesWritten * 1_000_000L) / sampleRate
                                totalSamplesWritten += (read / bytesPerSampleAllChannels)
                                audioEncoder.queueInputBuffer(inIdx, 0, read, ptsUs, 0)
                            }
                        }
                    }

                    val outIdx = audioEncoder.dequeueOutputBuffer(info, 5000L)
                    when {
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            muxAudioTrack = muxer.addTrack(audioEncoder.outputFormat)
                            muxer.start()
                            muxerStarted = true
                        }
                        outIdx >= 0 -> {
                            val outBuf = audioEncoder.getOutputBuffer(outIdx)
                            if (outBuf != null && info.size > 0 && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                                val bytes = ByteArray(info.size)
                                outBuf.position(info.offset)
                                outBuf.get(bytes)
                                val copyInfo = MediaCodec.BufferInfo().apply {
                                    set(0, bytes.size, info.presentationTimeUs, info.flags)
                                }
                                if (muxerStarted && muxAudioTrack >= 0) {
                                    muxer.writeSampleData(muxAudioTrack, ByteBuffer.wrap(bytes), copyInfo)
                                } else {
                                    pendingAudioSamples += bytes to copyInfo
                                }
                            }
                            audioEncoder.releaseOutputBuffer(outIdx, false)
                            if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outputDone = true
                        }
                    }
                }
            }

            if (!muxerStarted) return false
            pendingAudioSamples.forEach { (b, bi) ->
                muxer.writeSampleData(muxAudioTrack, ByteBuffer.wrap(b), bi)
            }

            // Copy all H.264 video frames
            extractor.selectTrack(videoTrackSourceIdx)
            val videoBuf = ByteBuffer.allocate(512 * 1024)
            val videoInfo = MediaCodec.BufferInfo()
            while (true) {
                val sampleSize = extractor.readSampleData(videoBuf, 0)
                if (sampleSize < 0) break
                videoInfo.set(0, sampleSize, extractor.sampleTime, extractor.sampleFlags)
                muxer.writeSampleData(muxVideoTrack, videoBuf, videoInfo)
                extractor.advance()
            }
            true
        } catch (e: Exception) {
            Log.w("AuraVideoEngine", "Audio+Video mux fallback to video-only: ${e.message}")
            false
        } finally {
            runCatching { extractor.release() }
            runCatching { audioEncoder.stop(); audioEncoder.release() }
            runCatching { muxer.stop(); muxer.release() }
        }
    }
}
