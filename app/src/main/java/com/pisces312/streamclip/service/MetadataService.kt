package com.pisces312.streamclip.service

import com.arthenica.ffmpegkit.ReturnCode
import com.pisces312.streamclip.model.MediaInfo
import com.pisces312.streamclip.model.VideoMetadata
import com.pisces312.streamclip.util.LogCollector
import com.pisces312.streamclip.util.Mp4MetadataUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object MetadataService {

    /**
     * Read metadata from a video file using probeMediaInfo.
     */
    suspend fun readMetadata(path: String): Result<VideoMetadata> = withContext(Dispatchers.IO) {
        try {
            val info = FFmpegService.probeMediaInfo(path)
                ?: return@withContext Result.failure("FFprobe failed")

            val metadata = info.toVideoMetadata()
            LogCollector.d("MetadataService", "Read metadata: title=${metadata.title}, creationTime=${metadata.creationTime}")

            Result.success(metadata)
        } catch (e: Exception) {
            LogCollector.e("MetadataService", "Read metadata failed: ${e.message}")
            Result.failure(e.message ?: "Unknown error")
        }
    }

    /**
     * 读取完整媒体信息（含内嵌封面状态），供元数据页展示封面区块。
     */
    suspend fun readMediaInfo(path: String): Result<MediaInfo> = withContext(Dispatchers.IO) {
        try {
            val info = FFmpegService.probeMediaInfo(path)
                ?: return@withContext Result.failure("FFprobe failed")
            LogCollector.d(
                "MetadataService",
                "Read media info: cover=${if (info.hasEmbeddedCover) info.coverCodec else "none"}"
            )
            Result.success(info)
        } catch (e: Exception) {
            LogCollector.e("MetadataService", "Read media info failed: ${e.message}")
            Result.failure(e.message ?: "Unknown error")
        }
    }

    /**
     * Save metadata to a new video file using FFmpeg.
     * Uses -c copy for lossless modification.
     */
    suspend fun saveMetadata(
        inputPath: String,
        outputPath: String,
        metadata: VideoMetadata,
        original: VideoMetadata
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val changedArgs = metadata.buildMetadataArgs(original)
            if (changedArgs.isEmpty()) {
                return@withContext Result.failure("No changes to save")
            }

            val command = buildString {
                append("-i \"$inputPath\"")
                append(" -map_metadata 0")
                changedArgs.forEach { append(" $it") }
                append(" -c copy \"$outputPath\"")
            }

            val failure = remux(command, inputPath, outputPath)
            if (failure != null) return@withContext failure

            LogCollector.d("MetadataService", "Metadata saved to $outputPath")
            Result.success(Unit)
        } catch (e: Exception) {
            LogCollector.e("MetadataService", "Save metadata failed: ${e.message}")
            Result.failure(e.message ?: "Unknown error")
        }
    }

    /**
     * 移除内嵌封面（`disposition.attached_pic` 流，即 `moov/udta/meta/ilst` 里的 `covr` atom）。
     *
     * 做法是 `-c copy` 重封装时用负 map 排除封面流，其余流原样复制；
     * 封面被排除后，优先读封面的文件管理器/播放器会回退到首帧缩略图。
     */
    suspend fun removeCover(
        inputPath: String,
        outputPath: String,
        coverStreamIndex: Int
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            if (coverStreamIndex < 0) {
                return@withContext Result.failure("No embedded cover")
            }
            if (outputPath == inputPath) {
                return@withContext Result.failure("Output path equals input path")
            }
            val command = "-i \"$inputPath\" -map 0 -map -0:$coverStreamIndex -map_metadata 0 -c copy \"$outputPath\""
            val failure = remux(command, inputPath, outputPath)
            if (failure != null) return@withContext failure
            LogCollector.d("MetadataService", "Cover removed, saved to $outputPath")
            Result.success(Unit)
        } catch (e: Exception) {
            LogCollector.e("MetadataService", "Remove cover failed: ${e.message}")
            Result.failure(e.message ?: "Unknown error")
        }
    }

    /**
     * 执行一次 `-c copy` 重封装，并补回 ffmpeg mov 封装器会丢掉的厂商 mdta 键
     * （机型/镜头等；`-map_metadata 0` 只写进 format 字典，`mov_write_udta_tag()`
     * 会静默忽略它们）。
     *
     * @return 失败时返回 failure，成功返回 null。
     */
    private suspend fun remux(command: String, inputPath: String, outputPath: String): Result<Unit>? {
        LogCollector.d("MetadataService", "Executing: $command")
        val session = FFmpegService.executeTrackedSync(command)
        if (!ReturnCode.isSuccess(session.getReturnCode())) {
            return Result.failure("FFmpeg failed: ${session.getAllLogsAsString()}")
        }
        if (!Mp4MetadataUtils.copyCameraMetadata(inputPath, outputPath)) {
            return Result.failure("mdta metadata restore failed")
        }
        return null
    }

    /**
     * Generate output path for metadata-edited file.
     * Appends [suffix] before the extension.
     */
    fun generateOutputPath(inputPath: String, suffix: String = "_meta"): String {
        val lastDot = inputPath.lastIndexOf('.')
        return if (lastDot > 0) {
            "${inputPath.substring(0, lastDot)}$suffix${inputPath.substring(lastDot)}"
        } else {
            "${inputPath}$suffix"
        }
    }

    data class Result<T>(
        val success: Boolean,
        val data: T? = null,
        val error: String? = null
    ) {
        companion object {
            fun <T> success(data: T): Result<T> = Result(true, data)
            fun <T> failure(error: String): Result<T> = Result(false, null, error)
        }
    }
}
