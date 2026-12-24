package com.pisces312.streamclip.model

import androidx.annotation.StringRes
import com.pisces312.streamclip.R

data class CompressConfig(
    val encoder: String = "h264_mediacodec",
    val bitrate: Int = 2000,           // 硬编码码率 (kbps)
    val crf: Int = 23,                 // 软编码 CRF (0-51)
    val resolution: String = "original",
    val frameRate: String = "original", // 帧率
    val preset: String = "medium",     // 软编码预设
    val audioEncoder: String = "copy",
    val audioBitrate: String = "128",  // 音频码率 (kbps)
    val audioSampleRate: String = "copy", // 音频采样率（默认复制，避免 swresample native crash）
    val rotation: Int = -1,            // 旋转角度 (-1=保持不变, 0/90/180/270)，通过修改 MP4 tkhd display matrix 实现无损旋转
    val isHardware: Boolean = true,
    val copyMetadata: Boolean = true   // Copy all metadata from source
) : java.io.Serializable {
    internal fun canRetryWithNv12(source: VideoStreamInfo?): Boolean =
        isHardware && source?.pixelFormat in EIGHT_BIT_420_FORMATS && !isHdrTransfer(source?.colorTransfer)

    fun toFFmpegCommand(
        inputPath: String,
        outputPath: String,
        source: VideoStreamInfo? = null,
        retryWithNv12: Boolean = false
    ): String {
        val cmd = StringBuilder("-y ")

        // Prevent FFmpeg from auto-rotating pixels during decode.
        // Without this, FFmpeg rotates pixels based on source tkhd, but then
        // Mp4RotationUtils writes a NEW rotation matrix — causing double rotation
        // (pixels already rotated + tkhd rotation = squished display).
        // With -noautorotate, pixels stay in original orientation and tkhd controls display.
        cmd.append("-noautorotate ")

        cmd.append("-i \"$inputPath\" ")
        val streamIndex = source?.streamIndex ?: -1
        cmd.append(if (streamIndex >= 0) "-map 0:$streamIndex " else "-map 0:V:0 ")

        // Copy all metadata from source (global + per-stream/chapter)
        if (copyMetadata) {
            cmd.append("-map_metadata 0 ")
        }

        // Rotation is handled post-encoding by directly modifying the MP4 tkhd display matrix.
        // FFmpeg 6.0+ (ffmpeg-kit 8.1) does not support -metadata rotate or -display_rotation for output.
        // See Mp4RotationUtils.setRotation() called after ffmpeg completes.

        val isHdr = isHdrTransfer(source?.colorTransfer)

        // 色彩参数已按上游 v2.3.0 移除（原 -color_primaries / -color_trc / -colorspace /
        // -color_range tv）：
        // - color_primaries / color_trc 属于**输入侧**选项，写在输出侧不生效；
        // - colorspace 只写矩阵，会让容器与码流各说一半；
        // - color_range tv 对全范围源是空操作（实测带与不带输出逐字节相同）。
        // 容器 colr 标签由压缩完成后的 Mp4MetadataUtils.copyColorTag() 原样移植负责。

        if (isHdr && encoder == "hevc_mediacodec" && source?.pixelFormat == "yuv420p10le") {
            cmd.append("-profile:v main10 ")
        }

        // Video encoder
        cmd.append("-c:v $encoder ")

        // 像素格式策略（上游 v2.4.1）：
        // - 8-bit 4:2:0 硬编先用 yuv420p，configure 失败才重试一次 nv12（见 FFmpegService）；
        // - 其余输入用 "+源格式" 禁止 FFmpeg 静默替换成编码器兼容格式（避免 HDR / 高位深
        //   输入被自动降级成 8-bit）；
        // - 探测不到像素格式时退化为 "+"，与上游保持一致。
        val sourceFormat = source?.pixelFormat.orEmpty().takeUnless { it == "unknown" }.orEmpty()
        val allowHardwareConversion = canRetryWithNv12(source)
        val pixelFormat = if (allowHardwareConversion) {
            if (retryWithNv12) "nv12" else "yuv420p"
        } else {
            // '+' forbids FFmpeg from silently substituting an encoder-compatible format.
            "+$sourceFormat"
        }
        cmd.append("-pix_fmt $pixelFormat ")

        // Rate control
        if (isHardware) {
            cmd.append("-b:v ${bitrate}k ")
        } else {
            cmd.append("-crf $crf ")
            cmd.append("-preset $preset ")
        }

        // Resolution
        val filters = mutableListOf<String>()
        if (resolution != "original") {
            val scaleFactor = SCALE_FACTORS.find { it.id == resolution }
            if (scaleFactor != null) {
                // 确保缩放后宽高为偶数（HEVC/H264 编码器要求）
                filters.add("scale=trunc(iw/${scaleFactor.factor}/2)*2:trunc(ih/${scaleFactor.factor}/2)*2")
            }
        }
        if (!allowHardwareConversion && sourceFormat.isNotEmpty()) {
            // An explicit scale filter can still choose another format even with -pix_fmt +fmt.
            filters.add("format=$sourceFormat")
        }

        if (filters.isNotEmpty()) {
            cmd.append("-vf ${filters.joinToString(",")} ")
        }

        // Frame rate
        if (frameRate != "original") {
            cmd.append("-r $frameRate ")
        }
        
        // Audio
        if (audioEncoder == "none") {
            cmd.append("-an ")
        } else {
            cmd.append("-map 0:a? -c:a $audioEncoder ")
            if (audioEncoder != "copy") {
                if (audioBitrate != "copy") {
                    cmd.append("-b:a ${audioBitrate}k ")
                }
                if (audioSampleRate != "copy") {
                    cmd.append("-ar $audioSampleRate ")
                }
            }
        }

        // Note: hevc_metadata BSF to write VUI was tested but causes playback issues
        // (video freezes on one frame). Only container-level nclx box flags are used.
        // On Android, ffprobe reads bitstream VUI (empty → bt470bg default),
        // while desktop ffprobe reads both VUI and nclx box → correct values.

        // Format: use MOV format to preserve GPS metadata (moov/udta/xyz atom)
        // Android MediaMetadataRetriever reads xyz atom, not loci
        cmd.append("-f mov ")

        cmd.append("\"$outputPath\"")

        return cmd.toString()
    }
    
    /**
     * 对应的软件编码配置（硬件编码不可用时降级重试用）。
     *
     * 编码器按 H.264 / H.265 对应降级，码率控制从 `-b:v` 切到 CRF + preset。
     */
    val softwareFallback: CompressConfig
        get() = copy(
            encoder = if (encoder.startsWith("hevc", ignoreCase = true)) "libx265" else "libx264",
            isHardware = false
        )

    companion object {
        /**
         * 是否为「硬件编码器不可用」类错误。
         *
         * 典型来源（上游 issue #6）：
         * - `android.media.MediaCodec$CodecException: Error 0xffffffc3`
         * - `MediaCodec configure failed, Generic error in an external library`
         * - `Could not open encoder before EOF`
         *
         * 这类错误是设备能力问题，换软编码即可完成，不该直接判失败。
         */
        fun isHardwareEncoderFailure(error: String?): Boolean {
            if (error.isNullOrBlank()) return false
            return error.contains("mediacodec", ignoreCase = true) ||
                error.contains("CodecException", ignoreCase = true) ||
                error.contains("Could not open encoder", ignoreCase = true) ||
                error.contains("Generic error in an external library", ignoreCase = true)
        }

        // 所有选项标签一律存**字符串资源 id**，由使用处 getString() 取文案，
        // 保证切换语言时下拉选项跟随翻译（历史坑：这里曾直接写死中文）。

        private val EIGHT_BIT_420_FORMATS = setOf("yuv420p", "yuvj420p", "nv12", "nv21")

        private fun isHdrTransfer(colorTransfer: String?): Boolean =
            colorTransfer == "arib-std-b67" || colorTransfer == "smpte2084"

        // Hardware encoders
        val HW_ENCODERS = listOf(
            "h264_mediacodec" to R.string.encoder_h264_hw,
            "hevc_mediacodec" to R.string.encoder_h265_hw
        )

        // Software encoders
        val SW_ENCODERS = listOf(
            "libx264" to R.string.encoder_h264_sw,
            "libx265" to R.string.encoder_h265_sw
        )

        val BITRATES = listOf(
            500 to R.string.br_500k,
            1000 to R.string.br_1m,
            2000 to R.string.br_2m,
            4000 to R.string.br_4m,
            8000 to R.string.br_8m,
            12000 to R.string.br_12m
        )

        // Scale factor options for resolution reduction
        data class ScaleFactor(
            val id: String,
            val factor: Float,
            @StringRes val labelRes: Int
        )

        val SCALE_FACTORS = listOf(
            ScaleFactor("scale_1_5", 1.5f, R.string.scale_1_5),
            ScaleFactor("scale_2_25", 2.25f, R.string.scale_2_25),
            ScaleFactor("scale_3_0", 3.0f, R.string.scale_3_0)
        )

        val PRESETS = listOf(
            "ultrafast" to R.string.preset_ultrafast,
            "superfast" to R.string.preset_superfast,
            "veryfast" to R.string.preset_veryfast,
            "faster" to R.string.preset_faster,
            "fast" to R.string.preset_fast,
            "medium" to R.string.preset_medium,
            "slow" to R.string.preset_slow,
            "slower" to R.string.preset_slower,
            "veryslow" to R.string.preset_veryslow
        )

        val AUDIO_ENCODERS = listOf(
            "none" to R.string.opt_none,
            "copy" to R.string.cfg_copy,
            "aac" to R.string.fmt_aac,
            "libmp3lame" to R.string.fmt_mp3,
            "flac" to R.string.fmt_flac
        )

        val AUDIO_BITRATES = listOf(
            "copy" to R.string.cfg_copy,
            "64" to R.string.abr_64,
            "96" to R.string.abr_96,
            "128" to R.string.abr_128,
            "192" to R.string.abr_192,
            "256" to R.string.abr_256,
            "320" to R.string.abr_320
        )

        val AUDIO_SAMPLE_RATES = listOf(
            "copy" to R.string.cfg_copy,
            "22050" to R.string.asr_22050,
            "44100" to R.string.asr_44100,
            "48000" to R.string.asr_48000
        )

        val FRAME_RATES = listOf(
            "original" to R.string.cfg_original,
            "24" to R.string.fr_24,
            "25" to R.string.fr_25,
            "30" to R.string.fr_30,
            "60" to R.string.fr_60
        )

        // Rotation options (tkhd display matrix, zero-loss)
        val ROTATIONS = listOf(
            -1 to R.string.rot_keep,
            0 to R.string.rot_0,
            90 to R.string.rot_90,
            180 to R.string.rot_180,
            270 to R.string.rot_270
        )

        // Help texts
        val HELP_TEXTS = mapOf(
            "encoder" to "cfg_help_encoder",
            "bitrate" to "cfg_help_bitrate",
            "crf" to "cfg_help_crf",
            "preset" to "cfg_help_preset",
            "framerate" to "cfg_help_framerate",
            "resolution" to "cfg_help_resolution",
            "audio" to "cfg_help_audio",
            "audioBitrate" to "cfg_help_audio_bitrate",
            "audioSampleRate" to "cfg_help_audio_sample_rate",
            "rotation" to "cfg_help_rotation"
        )
    }
}
