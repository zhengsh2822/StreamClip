package com.pisces312.streamclip

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import androidx.activity.compose.setContent
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.pisces312.streamclip.ui.app.LcAppRoot
import com.pisces312.streamclip.ui.components.LcUiState
import com.pisces312.streamclip.ui.theme.LcTheme
import com.pisces312.streamclip.util.CrashHandler
import com.pisces312.streamclip.util.LogCollector
import com.pisces312.streamclip.util.ThemeManager

/**
 * 主界面（Compose 根布局）。
 *
 * 仅负责：日志/崩溃处理初始化、权限检查、崩溃日志提示、主题切换防重入，
 * 真正的界面结构全部在 [LcAppRoot]（顶栏 + 顶部胶囊 tab + 底部液态玻璃导航 + 页面容器）。
 */
class MainActivity : BaseActivity() {

    /** 主界面有悬浮雾面顶栏，内容需要从状态栏下方穿过。 */
    override val drawsBehindStatusBar: Boolean get() = true

    private val uiState = LcUiState()

    /** 主题切换防重入：重建前连点会叠加多次 setDefaultNightMode。 */
    private var themeSwitching = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        LogCollector.init(this)
        CrashHandler(this).install()

        setContent {
            LcTheme {
                LcAppRoot(this, uiState)
            }
        }

        checkPermissions()
        checkCrashLog()
    }

    /** 主题切换（圆形揭示起点为屏幕坐标）。 */
    fun requestThemeToggle(x: Float, y: Float) {
        if (themeSwitching) return
        themeSwitching = true
        ThemeManager.rememberRevealOrigin(x, y)
        ThemeManager.toggle(this)
    }

    override fun onResume() {
        super.onResume()
        // 重建完成后恢复可点击：万一重建被跳过，标记不能永久卡住
        themeSwitching = false
    }

    private fun checkCrashLog() {
        if (LogCollector.hasCrashLog(this)) {
            uiState.alert(
                title = getString(R.string.crash_detected),
                message = getString(R.string.view_crash_log),
                positive = getString(R.string.yes),
                negative = getString(R.string.no),
                onPositive = { startActivity(Intent(this, LogActivity::class.java)) },
                onNegative = { LogCollector.clearCrashLog(this) },
                cancelable = false,
            )
        }
    }

    private fun checkPermissions() {
        // Android 11+: request MANAGE_EXTERNAL_STORAGE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (!Environment.isExternalStorageManager()) {
                uiState.alert(
                    title = getString(R.string.permission_required),
                    message = getString(R.string.permission_storage_desc),
                    positive = getString(R.string.go_to_settings),
                    negative = getString(R.string.cancel),
                    onPositive = {
                        startActivity(
                            Intent(
                                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                Uri.parse("package:$packageName")
                            )
                        )
                    },
                    cancelable = false,
                )
            }
        }

        val permissions = mutableListOf<String>()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_VIDEO)
                != PackageManager.PERMISSION_GRANTED
            ) {
                permissions.add(Manifest.permission.READ_MEDIA_VIDEO)
            }
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_AUDIO)
                != PackageManager.PERMISSION_GRANTED
            ) {
                permissions.add(Manifest.permission.READ_MEDIA_AUDIO)
            }
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                permissions.add(Manifest.permission.POST_NOTIFICATIONS)
            }
        } else if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED
            ) {
                permissions.add(Manifest.permission.READ_EXTERNAL_STORAGE)
            }
            if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED
            ) {
                permissions.add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            }
        }

        if (permissions.isNotEmpty()) {
            ActivityCompat.requestPermissions(
                this, permissions.toTypedArray(), PERMISSION_REQUEST_CODE
            )
        }
    }

    companion object {
        private const val PERMISSION_REQUEST_CODE = 100
    }
}
