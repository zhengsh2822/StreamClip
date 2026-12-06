package com.pisces312.streamclip.ui

import android.app.Activity
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Typeface
import android.net.Uri
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.appcompat.widget.AppCompatTextView
import androidx.core.content.ContextCompat
import com.pisces312.streamclip.BuildConfig
import com.pisces312.streamclip.R
import com.pisces312.streamclip.ui.squircle.textSizeSp

/**
 * 通用弹窗：使用帮助 / 捐赠 / 关于 / 许可证。
 *
 * 抽成独立对象，供 [com.pisces312.streamclip.MainActivity] 与 [SettingsActivity] 共用，
 * 避免两个入口各写一份。
 */
object CommonDialogs {

    /** 使用帮助。 */
    fun showGuide(activity: Activity) {
        val message = buildString {
            appendLine(activity.getString(R.string.guide_h264_recommend))
            appendLine(activity.getString(R.string.guide_h264_archive))
            appendLine(activity.getString(R.string.guide_h264_balanced))
            appendLine(activity.getString(R.string.guide_h264_quick))
            appendLine()
            appendLine(activity.getString(R.string.guide_hevc_recommend))
            appendLine(activity.getString(R.string.guide_hevc_high))
            appendLine(activity.getString(R.string.guide_hevc_size))
            appendLine(activity.getString(R.string.guide_hevc_space))
            appendLine()
            appendLine(activity.getString(R.string.guide_hw_recommend))
            appendLine(activity.getString(R.string.guide_hw_1080p))
            appendLine(activity.getString(R.string.guide_hw_720p))
            appendLine(activity.getString(R.string.guide_hw_speed))
            appendLine()
            appendLine(activity.getString(R.string.guide_general_title))
            appendLine(activity.getString(R.string.guide_general_compat))
            appendLine(activity.getString(R.string.guide_general_size))
            appendLine(activity.getString(R.string.guide_general_speed))
            appendLine()
            appendLine(activity.getString(R.string.guide_merge_tip_title))
            appendLine(activity.getString(R.string.guide_merge_tip))
        }
        LcAlert.show(
            context = activity,
            title = activity.getString(R.string.guide_title),
            message = message,
            positive = activity.getString(R.string.guide_ok)
        )
    }

    /** 捐赠。 */
    fun showDonate(activity: Activity) {
        if (BuildConfig.DISTRIBUTION == "store") {
            activity.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/pisces312/StreamClip"))
            )
            return
        }

        val scrollView = ScrollView(activity)
        val layout = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 32, 48, 32)
        }

        layout.addView(AppCompatTextView(activity).apply {
            text = activity.getString(R.string.donate_support_hint)
            textSize = activity.textSizeSp(R.dimen.text_display)
            setTextColor(ContextCompat.getColor(context, R.color.lc_ink_primary))
            typeface = Typeface.create(typeface, Typeface.BOLD)
            setPadding(0, 0, 0, 16)
        })

        val qrContainer = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_HORIZONTAL
            setPadding(0, 0, 0, 16)
        }

        fun loadQrImage(assetName: String): ImageView = ImageView(activity).apply {
            layoutParams = LinearLayout.LayoutParams(400, 400).apply { marginEnd = 16 }
            try {
                activity.assets.open(assetName).use { stream ->
                    setImageBitmap(BitmapFactory.decodeStream(stream))
                }
            } catch (_: Exception) {
            }
            setOnClickListener {
                // 二维码放大：按弹窗正文宽度等比撑满。
                // 图片原始只有 229×229，若不指定尺寸，ImageView 在 AT_MOST 下只按原图像素显示，
                // 看起来就像"被限制成一条、显示不全"。
                val side = minOf(
                    LcAlert.contentWidth(activity),
                    LcAlert.contentMaxHeight(activity)
                )
                LcAlert.showCustom(
                    context = activity,
                    content = ImageView(activity).apply {
                        try {
                            activity.assets.open(assetName).use { stream ->
                                setImageBitmap(BitmapFactory.decodeStream(stream))
                            }
                        } catch (_: Exception) {
                        }
                        scaleType = ImageView.ScaleType.FIT_CENTER
                        layoutParams = android.widget.FrameLayout.LayoutParams(side, side)
                    },
                    positive = activity.getString(R.string.about_close)
                )
            }
        }

        qrContainer.addView(loadQrImage("donate-alipay.png"))
        qrContainer.addView(loadQrImage("donate-wechat.png"))
        layout.addView(qrContainer)

        layout.addView(AppCompatTextView(activity).apply {
            text = activity.getString(R.string.donate_qrcode_desc)
            textSize = activity.textSizeSp(R.dimen.text_body)
            setTextColor(ContextCompat.getColor(context, R.color.lc_ink_secondary))
            gravity = android.view.Gravity.CENTER
            setPadding(0, 16, 0, 0)
        })

        scrollView.addView(layout)

        LcAlert.showCustom(
            context = activity,
            content = scrollView,
            positive = activity.getString(R.string.about_close)
        )
    }

    /** 关于。 */
    fun showAbout(activity: Activity) {
        val versionName = try {
            activity.packageManager.getPackageInfo(activity.packageName, 0).versionName ?: "Unknown"
        } catch (e: Exception) {
            "Unknown"
        }
        val changelog = try {
            activity.assets.open("CHANGELOG.md").bufferedReader().use { it.readText() }
        } catch (e: Exception) {
            null
        }
        val historyText = if (changelog != null) {
            parseChangelogHistory(changelog)
        } else {
            activity.getString(R.string.about_changelog_fallback)
        }

        val scrollView = ScrollView(activity)
        val layout = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 32, 48, 32)
        }

        layout.addView(AppCompatTextView(activity).apply {
            text = "GitHub: https://github.com/pisces312/StreamClip"
            setTextIsSelectable(true)
            setTextColor(ContextCompat.getColor(context, R.color.lc_blue))
            paint.isUnderlineText = true
            setOnClickListener {
                activity.startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/pisces312/StreamClip"))
                )
            }
        })

        layout.addView(AppCompatTextView(activity).apply {
            text = buildString {
                appendLine()
                appendLine(activity.getString(R.string.app_name_with_version, versionName))
            }
            setTextIsSelectable(true)
            setTextColor(ContextCompat.getColor(context, R.color.lc_ink_primary))
        })

        layout.addView(AppCompatTextView(activity).apply {
            text = buildString {
                appendLine()
                appendLine(historyText)
            }
            setTextIsSelectable(true)
            setTextColor(ContextCompat.getColor(context, R.color.lc_ink_secondary))
        })

        scrollView.addView(layout)

        // 改用弹簧弹窗：支持按住下拉关闭、点击空白关闭
        LcAlert.showCustom(
            context = activity,
            content = scrollView,
            positive = activity.getString(R.string.about_close),
            negative = activity.getString(R.string.about_licenses),
            onNegative = { showLicenses(activity) }
        )
    }

    private fun parseChangelogHistory(changelog: String): String {
        val lines = changelog.lines()
        val result = mutableListOf<String>()
        var inVersionSection = false
        var currentVersion = ""
        var currentSummary = mutableListOf<String>()

        for (line in lines) {
            val trimmed = line.trim()
            when {
                trimmed.startsWith("## [") -> {
                    if (currentVersion.isNotEmpty() && currentSummary.isNotEmpty()) {
                        result.add("$currentVersion - ${currentSummary.joinToString(", ")}")
                    }
                    val versionMatch = Regex("""## \[(.+?)\]""").find(trimmed)
                    currentVersion = versionMatch?.groupValues?.get(1) ?: ""
                    currentSummary = mutableListOf()
                    inVersionSection = currentVersion != "Unreleased"
                }
                trimmed.startsWith("### ") && inVersionSection -> {}
                trimmed.startsWith("- ") && inVersionSection && currentVersion.isNotEmpty() -> {
                    val item = trimmed.removePrefix("- ").trim()
                    val boldMatch = Regex("""\*\*(.+?)\*\*""").find(item)
                    val summary = if (boldMatch != null) {
                        boldMatch.groupValues[1]
                    } else {
                        item.take(40) + if (item.length > 40) "…" else ""
                    }
                    if (summary.isNotEmpty() && !currentSummary.contains(summary)) {
                        currentSummary.add(summary)
                    }
                }
                trimmed.isEmpty() -> {}
            }
        }
        if (currentVersion.isNotEmpty() && currentSummary.isNotEmpty()) {
            result.add("$currentVersion - ${currentSummary.joinToString(", ")}")
        }
        return result.joinToString("\n")
    }

    private fun showLicenses(activity: Activity) {
        // 使用 OssComponents（上游 v2.3.0）：实际打包进 APK 的 17 个开源组件
        val scroll = ScrollView(activity)
        val layout = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(8, 4, 8, 8)
        }
        com.pisces312.streamclip.util.OssComponents.all().forEach { comp ->
            val item = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(12, 10, 12, 10)
                isClickable = true
                setOnClickListener {
                    try {
                        activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(comp.url)))
                    } catch (_: Exception) { }
                }
            }
            item.addView(AppCompatTextView(activity).apply {
                text = comp.label
                textSize = activity.textSizeSp(R.dimen.text_body)
                setTextColor(ContextCompat.getColor(activity, R.color.lc_ink_primary))
                setTypeface(typeface, android.graphics.Typeface.BOLD)
            })
            item.addView(AppCompatTextView(activity).apply {
                text = comp.coordinate ?: comp.url
                textSize = activity.textSizeSp(R.dimen.text_caption)
                setTextColor(ContextCompat.getColor(activity, R.color.lc_ink_muted))
                setPadding(0, 2, 0, 0)
            })
            layout.addView(item)
        }
        scroll.addView(layout)
        LcAlert.showCustom(
            context = activity,
            content = scroll,
            positive = activity.getString(R.string.about_close)
        )
    }

    private fun showLicenseDetail(activity: Activity, name: String, resId: Int, url: String) {
        val text = if (resId != 0) {
            try {
                activity.resources.openRawResource(resId).bufferedReader().use { it.readText() }
            } catch (e: Exception) {
                activity.getString(R.string.about_license_not_found)
            }
        } else {
            ""
        }

        val scrollView = ScrollView(activity)
        val layout = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 32, 48, 32)
        }

        layout.addView(AppCompatTextView(activity).apply {
            this.text = url
            setTextIsSelectable(true)
            setTextColor(ContextCompat.getColor(context, R.color.lc_blue))
            paint.isUnderlineText = true
            setOnClickListener {
                activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            }
            setPadding(0, 0, 0, 24)
        })

        if (text.isNotEmpty()) {
            layout.addView(AppCompatTextView(activity).apply {
                this.text = text
                setTextIsSelectable(true)
                setTextColor(ContextCompat.getColor(context, R.color.lc_ink_primary))
            })
        }

        scrollView.addView(layout)

        // 统一走 LcAlert（弹簧弹窗）：系统 AlertDialog 不支持拖拽关闭、不跟主题
        LcAlert.showCustom(
            context = activity,
            content = scrollView,
            positive = activity.getString(R.string.about_close)
        )
    }
}
