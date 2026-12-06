package com.pisces312.streamclip.service

import android.content.Context
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.FFprobeKit
import com.arthenica.ffmpegkit.ReturnCode
import com.arthenica.ffmpegkit.StatisticsCallback
import com.pisces312.streamclip.util.LogCollector
import com.pisces312.streamclip.util.Mp4MetadataUtils
import com.pisces312.streamclip.model.AudioStreamInfo
import com.pisces312.streamclip.model.MediaInfo
import com.pisces312.streamclip.model.VideoStreamInfo
import org.json.JSONObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume

object FFmpegService {

    /**
     * 所有通过 [executeCommand] 启动的 FFmpeg 会话，key=sessionId，value=启动时间戳。
     *
     * 旧实现只有一个 `currentSessionId` 字段：并发会话（批量队列 + 用户手动任务）时
     * 后者会覆盖前者的 id，先完成的会话又把仍在运行的 id 清空，导致
     * `cancelCurrentSession()` 找不到会话。现在保留全部活跃会话。
     *
     * `cancelCurrentSession()` 取消**最近启动**的那个（单任务取消按钮对应用户刚点的那次任务）。
     */
    private val activeSessions = java.util.concurrent.ConcurrentHashMap<Long, Long>()

    fun cancelCurrentSession() {
        val latest = activeSessions.entries.maxByOrNull { it.value } ?: return
        FFmpegKit.cancel(latest.key)
        activeSessions.remove(latest.key)
        LogCollector.i("FFmpegService", "Cancelled session ${latest.key}")
    }

    data class Result(
        val success: Boolean,
        val outputPath: String? = null,
        val error: String? = null
    )

    data class Progress(
        val percent: Int = 0,
        val processedTimeMs: Long = 0,
        val totalTimeMs: Long = -1,
        val outputSizeBytes: Long = 0,
        val message: String = ""
    )

    data class LogLine(
        val text: String,
        val isError: Boolean = false
    )

    /**
     * Probe all media info in a single ffprobe JSON call.
     * Returns MediaInfo with video/audio streams, format tags, duration, etc.
     */
    fun probeMediaInfo(path: String): MediaInfo? {
        return try {
            val session = FFprobeKit.execute(
                "-v quiet -print_format json -show_format -show_streams \"$path\""
            )
            if (!ReturnCode.isSuccess(session.getReturnCode())) {
                LogCollector.e("FFmpegService", "probeMediaInfo: ffprobe failed, rc=${session.getReturnCode()}")
                return null
            }

            val output = session.getOutput().trim()
            if (output.isEmpty()) {
                LogCollector.e("FFmpegService", "probeMediaInfo: empty output")
                return null
            }

            val json = JSONObject(output)

            // Parse format
            val format = json.optJSONObject("format")
            val durationMs = format?.optString("duration", "-1")?.toDoubleOrNull()
                ?.let { (it * 1000).toLong() } ?: -1L
            val formatName = format?.optString("format_name", "") ?: ""
            val tags = format?.optJSONObject("tags") ?: JSONObject()

            // Parse streams
            val streams = json.optJSONArray("streams") ?: return null
            var videoStream: VideoStreamInfo? = null
            var audioStream: AudioStreamInfo? = null
            var coverIndex = -1
            var coverCodec = ""

            for (i in 0 until streams.length()) {
                val s = streams.getJSONObject(i)
                val codecType = s.optString("codec_type", "")

                if (codecType == "video") {
                    // 内嵌封面会以 attached_pic 标记的视频流出现（mov 解复用器从 covr atom 合成）。
                    // 它绝不能当成"第一条视频流"：35KB 的 mjpeg 会顶替真实视频轨，
                    // 信息卡的宽高/编码就全错了。
                    if (isAttachedPic(s)) {
                        if (coverIndex < 0) {
                            coverIndex = s.optInt("index", -1)
                            coverCodec = s.optString("codec_name", "")
                        }
                        continue
                    }
                    if (videoStream != null) continue

                    val cp = colorTag(s, "color_primaries")
                    val ct = colorTag(s, "color_transfer")
                    // ffprobe 的键是 `color_space`；写成 `colorspace` 能编译、
                    // 但永远取到空串 —— "色彩空间"一行因此从不显示。
                    val cs = colorTag(s, "color_space")

                    // Rotation from side_data (display matrix in tkhd)
                    var rotation = 0
                    val sideDataList = s.optJSONArray("side_data_list")
                    if (sideDataList != null) {
                        for (j in 0 until sideDataList.length()) {
                            val sd = sideDataList.getJSONObject(j)
                            if (sd.has("rotation")) {
                                rotation = sd.optInt("rotation", 0)
                                break
                            }
                        }
                    }

                    videoStream = VideoStreamInfo(
                        width = s.optInt("width", 0),
                        height = s.optInt("height", 0),
                        codec = s.optString("codec_name", ""),
                        frameRate = s.optString("r_frame_rate", ""),
                        pixelFormat = s.optString("pix_fmt", ""),
                        bitRate = s.optString("bit_rate", "0").toLongOrNull() ?: 0L,
                        rotation = rotation,
                        colorPrimaries = cp,
                        colorTransfer = ct,
                        colorSpace = cs
                    )
                } else if (codecType == "audio" && audioStream == null) {
                    audioStream = AudioStreamInfo(
                        codec = s.optString("codec_name", ""),
                        sampleRate = s.optInt("sample_rate", 0),
                        bitRate = s.optString("bit_rate", "0").toLongOrNull() ?: 0L,
                        channelLayout = s.optString("channel_layout", "")
                    )
                }
            }

            MediaInfo(
                path = path,
                durationMs = durationMs,
                formatName = formatName,
                formatTags = tags,
                video = videoStream,
                audio = audioStream,
                mdtaTags = Mp4MetadataUtils.readMdtaTags(path),
                coverStreamIndex = coverIndex,
                coverCodec = coverCodec
            ).also {
                LogCollector.i("FFmpegService", "probeMediaInfo: ${it.videoCodec} ${it.resolution} ${it.audioCodec} dur=${it.durationMs}ms cover=${if (it.hasEmbeddedCover) it.coverCodec else "none"}")
            }
        } catch (e: Exception) {
            LogCollector.e("FFmpegService", "probeMediaInfo failed: ${e.message}")
            null
        }
    }

    /**
     * 封面流由 `disposition.attached_pic` 标记，不在流自身的字段上。
     */
    private fun isAttachedPic(stream: JSONObject): Boolean =
        stream.optJSONObject("disposition")?.optInt("attached_pic", 0) == 1

    /**
     * ffprobe 对"schema 里有、文件里没写"的字段返回 `"unknown"`，
     * UI 与"无此信息"同义，统一收敛成空串。
     */
    private fun colorTag(stream: JSONObject, key: String): String =
        stream.optString(key, "").takeIf { it.isNotEmpty() && it != "unknown" } ?: ""

    /**
     * Execute FFmpeg command with ffmpeg-kit
     */
    suspend fun executeCommand(
        command: String,
        outputPath: String? = null,
        totalTimeMs: Long = -1,
        onProgress: ((Progress) -> Unit)? = null,
        onLog: ((LogLine) -> Unit)? = null
    ): Result = withContext(Dispatchers.IO) {
        suspendCancellableCoroutine { continuation ->
            LogCollector.i("FFmpegService", "Executing: $command")
            val startTime = System.currentTimeMillis()

            val session = if (onProgress != null || onLog != null) {
                FFmpegKit.executeAsync(command, { session ->
                    activeSessions.remove(session.getSessionId())
                    val returnCode = session.getReturnCode()
                    val success = ReturnCode.isSuccess(returnCode)
                    val error = if (success) null else (session.getOutput().takeIf { it.isNotEmpty() } ?: "Unknown error")

                    LogCollector.i("FFmpegService", "Completed: success=$success, code=$returnCode, error=$error")

                    continuation.resume(
                        Result(
                            success = success,
                            outputPath = outputPath,
                            error = error
                        )
                    )
                }, { log ->
                    LogCollector.i("FFmpegService", log.message)
                    onLog?.invoke(LogLine(log.message, false))
                }, StatisticsCallback { statistics ->
                    val time = statistics.time.toLong()
                    if (time > 0) {
                        val percent = if (totalTimeMs > 0) {
                            ((time.toDouble() / totalTimeMs) * 100).toInt().coerceIn(0, 100)
                        } else {
                            -1
                        }

                        val elapsedMs = System.currentTimeMillis() - startTime
                        val estimatedRemainingMs = if (percent > 0 && percent < 100) {
                            (elapsedMs / percent.toDouble() * (100 - percent)).toLong()
                        } else {
                            -1
                        }

                        val outputSize = if (outputPath != null) {
                            try {
                                java.io.File(outputPath).length()
                            } catch (e: Exception) {
                                0L
                            }
                        } else 0L

                        onProgress?.invoke(Progress(
                            percent = percent,
                            processedTimeMs = time,
                            totalTimeMs = totalTimeMs,
                            outputSizeBytes = outputSize,
                            message = "Processing: ${time}ms"
                        ))
                    }
                })
            } else {
                FFmpegKit.executeAsync(command, { session ->
                    activeSessions.remove(session.getSessionId())
                    val returnCode = session.getReturnCode()
                    val success = ReturnCode.isSuccess(returnCode)
                    val error = if (success) null else (session.getOutput().takeIf { it.isNotEmpty() } ?: "Unknown error")

                    LogCollector.i("FFmpegService", "Completed: success=$success, code=$returnCode, error=$error")

                    continuation.resume(
                        Result(
                            success = success,
                            outputPath = outputPath,
                            error = error
                        )
                    )
                })
            }

            activeSessions[session.getSessionId()] = System.currentTimeMillis()

            continuation.invokeOnCancellation {
                FFmpegKit.cancel(session.getSessionId())
                activeSessions.remove(session.getSessionId())
            }
        }
    }

    /**
     * 同步执行 FFmpeg 命令（阻塞，必须在 IO 线程调用），并登记到 [activeSessions] 以便取消。
     *
     * 供元数据保存/移除封面这类"必须先拿到会话再判断结果"的 `-c copy` 重封装使用；
     * 通过 [onSessionStarted] 可以在命令启动后立刻捕获会话。
     */
    fun executeTrackedSync(
        command: String,
        onSessionStarted: ((com.arthenica.ffmpegkit.FFmpegSession) -> Unit)? = null
    ): com.arthenica.ffmpegkit.FFmpegSession {
        val latch = java.util.concurrent.CountDownLatch(1)
        var completed: com.arthenica.ffmpegkit.FFmpegSession? = null
        val session = FFmpegKit.executeAsync(command, { s ->
            completed = s
            latch.countDown()
        })
        activeSessions[session.getSessionId()] = System.currentTimeMillis()
        onSessionStarted?.invoke(session)
        latch.await()
        activeSessions.remove(session.getSessionId())
        return completed ?: session
    }

    /**
     * Trim video without re-encoding (-c copy)
     */
    suspend fun trimVideo(
        context: Context,
        inputPath: String,
        outputPath: String,
        startSec: Double,
        durationSec: Double,
        onProgress: ((Progress) -> Unit)? = null
    ): Result {
        File(outputPath).parentFile?.mkdirs()

        val command = buildString {
            append("-y ")
            append("-i ")
            append("\"$inputPath\" ")
            append("-map_metadata 0 ")
            append("-ss $startSec ")
            append("-t $durationSec ")
            append("-c copy ")
            append("-avoid_negative_ts make_zero ")
            append("-fflags +genpts ")
            append("-f mov ")
            append("\"$outputPath\"")
        }

        LogCollector.i("FFmpegService", "Command: $command")
        return executeCommand(command, outputPath, onProgress = onProgress)
    }

    /**
     * Write format tags to a sidecar file for ffmpeg -map_metadata.
     * Uses probeMediaInfo JSON result.
     */
    private fun extractTagsToFile(inputPath: String, metadataFile: File): Boolean {
        return try {
            val info = probeMediaInfo(inputPath) ?: return false
            val tags = info.formatTags
            if (tags.length() == 0) return false
            val lines = tags.keys().asSequence().map { key -> "$key=${tags.getString(key)}" }.toList()
            if (lines.isEmpty()) return false
            metadataFile.writeText(lines.joinToString("\n"))
            true
        } catch (e: Exception) {
            LogCollector.e("FFmpegService", "Extract tags failed: ${e.message}")
            false
        }
    }

    /**
     * Merge videos using concat demuxer (lossless, no re-encode).
     * Preserves metadata (GPS etc.) from the first video.
     */
    suspend fun mergeVideos(
        context: Context,
        inputPaths: List<String>,
        outputPath: String,
        onProgress: ((Progress) -> Unit)? = null
    ): Result {
        if (inputPaths.size < 2) {
            return Result(false, error = "MERGE_NEED_2")
        }

        val concatFile = File.createTempFile("concat_list", ".txt", context.cacheDir)
        concatFile.writeText(inputPaths.joinToString("\n") { "file '${it.replace("'", "'\\''")}'" })

        val command = "-y -f concat -safe 0 -i \"${concatFile.absolutePath}\" -c copy -fflags +genpts -avoid_negative_ts make_zero -reset_timestamps 1 \"$outputPath\""

        val result = executeCommand(command, outputPath, onProgress = onProgress)
        concatFile.delete()

        // Apply metadata from first video to merged output
        if (result.success) {
            val metadataFile = File.createTempFile("metadata", ".txt", context.cacheDir)
            try {
                if (extractTagsToFile(inputPaths[0], metadataFile)) {
                    val metadataCmd = "-y -i \"$outputPath\" -map_metadata 0 -i \"${metadataFile.absolutePath}\" -map_metadata 1 -c copy -f mov \"$outputPath.tmp\""
                    val metadataResult = executeCommand(metadataCmd, "$outputPath.tmp")
                    if (metadataResult.success) {
                        java.io.File("$outputPath.tmp").renameTo(java.io.File(outputPath))
                    }
                }
            } catch (e: Exception) {
                LogCollector.e("FFmpegService", "Apply metadata failed: ${e.message}")
            } finally {
                metadataFile.delete()
            }
        }

        return result
    }

    /**
     * Extract audio from video.
     *
     * @param format 目标音频格式（AAC / MP3 / FLAC / WAV）；为 null 时按源编码无损直出（`-c:a copy`）。
     *               指定格式且与源编码一致时同样走无损直出。
     */
    suspend fun extractAudio(
        context: Context,
        inputPath: String,
        outputPath: String,
        format: String? = null,
        onProgress: ((Progress) -> Unit)? = null
    ): Result {
        File(outputPath).parentFile?.mkdirs()

        val codec = when (format?.uppercase()) {
            null, "COPY" -> "copy"
            "AAC" -> "aac"
            "MP3" -> "libmp3lame"
            "FLAC" -> "flac"
            "WAV" -> "pcm_s16le"
            else -> "copy"
        }

        val command = if (codec == "copy") {
            "-y -i \"$inputPath\" -vn -c:a copy \"$outputPath\""
        } else {
            "-y -i \"$inputPath\" -vn -c:a $codec \"$outputPath\""
        }
        LogCollector.i("FFmpegService", "Command: $command")
        return executeCommand(command, outputPath, onProgress = onProgress)
    }

    /**
     * Compress video with hardware or software encoder
     */
    suspend fun compressVideo(
        context: Context,
        inputPath: String,
        outputPath: String,
        width: Int,
        height: Int,
        videoBitrate: Int,
        audioBitrate: Int,
        useHwEncoder: Boolean = true,
        onProgress: ((Progress) -> Unit)? = null
    ): Result {
        File(outputPath).parentFile?.mkdirs()

        val command = buildString {
            append("-y -i \"$inputPath\"")
            append(" -map_metadata 0")

            if (useHwEncoder) {
                append(" -c:v hevc_mediacodec -vendor.hevc-mediacodec.bitrate-mode 1")
                append(" -b:v ${videoBitrate}k -maxrate ${videoBitrate}k")
                append(" -bufsize ${(videoBitrate * 2)}k")
            } else {
                append(" -c:v libx265")
                append(" -b:v ${videoBitrate}k -maxrate ${videoBitrate}k")
                append(" -bufsize ${(videoBitrate * 2)}k")
                append(" -preset fast -tune ssim")
            }

            append(" -vf \"scale=$width:$height:flags=lanczos\"")
            append(" -c:a aac -b:a ${audioBitrate}k")
            append(" -movflags +faststart")
            append(" -tag:v hvc1")
            append(" \"$outputPath\"")
        }

        LogCollector.i("FFmpegService", "Command: $command")
        val totalTimeMs = probeMediaInfo(inputPath)?.durationMs ?: -1L
        return executeCommand(command, outputPath, totalTimeMs, onProgress = onProgress)
    }

    /**
     * Compress audio (re-encode to lower bitrate)
     */
    suspend fun compressAudio(
        context: Context,
        inputPath: String,
        outputPath: String,
        audioBitrate: Int,
        onProgress: ((Progress) -> Unit)? = null
    ): Result {
        File(outputPath).parentFile?.mkdirs()

        val command = buildString {
            append("-y -i \"$inputPath\"")
            append(" -map_metadata 0")
            append(" -c:a aac -b:a ${audioBitrate}k")
            append(" -vn")
            append(" \"$outputPath\"")
        }

        LogCollector.i("FFmpegService", "Command: $command")
        val totalTimeMs = probeMediaInfo(inputPath)?.durationMs ?: -1L
        return executeCommand(command, outputPath, totalTimeMs, onProgress = onProgress)
    }
}
