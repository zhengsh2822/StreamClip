package com.pisces312.streamclip.util

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import androidx.core.content.FileProvider
import com.pisces312.streamclip.R
import java.io.File

/**
 * 打开 / 定位 / 分享本地文件（**统一实现**，行为对齐上游 `FileOpenHelper`）。
 *
 * ## 「所在位置」的真实可行路径
 * 系统没有"在文件管理器中选中某个文件"的公开 API，目录 URI 的两级方案：
 * 1. 一级：`ACTION_VIEW` + externalstorage 目录 document URI。
 *    定制 ROM 上普通应用会被 `UriGrantsManagerService` 拒绝（SecurityException），
 *    用 `adb shell am start` 测试成功属于假阳性（shell 权限更高）。
 * 2. 二级（本机实际生效）：`ACTION_OPEN_DOCUMENT` + `EXTRA_INITIAL_URI`，
 *    打开系统文件选择器并定位到该目录 —— 与上游 App 的表现一致。
 *
 * `Android/data`、`Android/obb` 对文件管理器不可见，直接判为私有目录：
 * 把路径写入剪贴板并提示，而不是弹一个进不去的界面。
 */
object FileOpener {

    private const val TAG = "FileOpener"
    private const val AUTHORITY_EXTERNAL_STORAGE = "com.android.externalstorage.documents"
    private const val MIME_VIDEO = "video/*"

    enum class RevealResult {
        OPENED,

        /** 目录在 Android/data、Android/obb 或应用私有路径下，系统文件管理器无法访问 */
        PRIVATE_DIR,

        /** 目录不存在或已被移动 */
        MISSING,

        /** 没有可用的处理器 */
        NO_HANDLER
    }

    /**
     * 定位文件所在目录并给出用户可理解的反馈。
     *
     * @param notify 面向用户的提示回调（由调用方转成 Compose Toast）
     * @return true 表示已成功唤起
     */
    fun reveal(context: Context, filePath: String?, notify: ((String) -> Unit)? = null): Boolean {
        if (filePath.isNullOrBlank()) return false
        val file = File(filePath)
        return when (revealInFileManager(context, file)) {
            RevealResult.OPENED -> true
            RevealResult.MISSING -> {
                notify?.invoke(context.getString(R.string.location_missing))
                false
            }
            RevealResult.PRIVATE_DIR -> {
                copyPath(context, file.absolutePath)
                notify?.invoke(context.getString(R.string.location_private_dir))
                false
            }
            RevealResult.NO_HANDLER -> {
                copyPath(context, file.absolutePath)
                notify?.invoke(context.getString(R.string.location_failed))
                false
            }
        }
    }

    /**
     * 在系统文件管理器 / 文件选择器中定位到文件所在目录。
     */
    fun revealInFileManager(context: Context, file: File): RevealResult {
        val dir = file.parentFile ?: return RevealResult.MISSING
        if (!dir.exists()) return RevealResult.MISSING
        val documentId = externalStorageDocumentId(dir) ?: return RevealResult.PRIVATE_DIR
        val dirUri = DocumentsContract.buildDocumentUri(AUTHORITY_EXTERNAL_STORAGE, documentId)

        // 一级：直接把目录 document URI 交给文件管理器（与上游一致，带 grant 标志）。
        // 普通应用在多数 ROM 上会被系统拒绝，失败即降到二级。
        val direct = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(dirUri, DocumentsContract.Document.MIME_TYPE_DIR)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        if (tryStart(context, direct)) return RevealResult.OPENED

        // 二级：文件选择器定位到该目录（上游实际生效的路径）
        val picker = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = MIME_VIDEO
            putExtra(DocumentsContract.EXTRA_INITIAL_URI, dirUri)
        }
        if (tryStart(context, picker)) return RevealResult.OPENED
        return RevealResult.NO_HANDLER
    }

    /** 用外部应用打开文件（按 mime 选择播放器/查看器）。 */
    fun openFile(context: Context, path: String?, mime: String = "*/*"): Boolean {
        if (path.isNullOrBlank()) return false
        val file = File(path)
        if (!file.exists()) return false
        val uri = runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }.getOrNull() ?: return false
        return tryStart(context, Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        })
    }

    /** 分享文件。 */
    fun share(context: Context, path: String?, mime: String, chooserTitle: String?): Boolean {
        if (path.isNullOrBlank()) return false
        val file = File(path)
        if (!file.exists()) return false
        val uri = runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }.getOrNull() ?: return false
        val send = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return tryStart(context, Intent.createChooser(send, chooserTitle))
    }

    /** 复制路径到剪贴板。 */
    fun copyPath(context: Context, path: String) {
        try {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("path", path))
        } catch (e: Exception) {
            android.util.Log.w(TAG, "clipboard failed: ${e.message}")
        }
    }

    /** 启动 Activity，失败（无匹配 / 权限异常）返回 false。 */
    private fun tryStart(context: Context, intent: Intent): Boolean {
        val target = if (context is android.app.Activity) intent
        else Intent(intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(target)
            true
        } catch (e: Exception) {
            android.util.Log.w(TAG, "startActivity failed: ${intent.action}", e)
            false
        }
    }

    /**
     * 把目录绝对路径转换成 ExternalStorageProvider 的 documentId。
     * 主存储：`primary:DCIM/Camera`；可移动存储：`1A2B-3C4D:Movies`。
     *
     * SAF 解析出来的路径常是 `/sdcard/...`（主存储软链接），而
     * [Environment.getExternalStorageDirectory] 返回 `/storage/emulated/0`，
     * 直接字符串比较会误判成私有目录，因此同时尝试绝对路径、规范路径与别名映射。
     */
    private fun externalStorageDocumentId(dir: File): String? {
        val primaryRoot = Environment.getExternalStorageDirectory().absolutePath
        val absolute = dir.absolutePath
        val canonical = try {
            dir.canonicalPath
        } catch (e: Exception) {
            absolute
        }
        val candidates = linkedSetOf(absolute, canonical)
        for (p in listOf(absolute, canonical)) {
            if (p.startsWith("/sdcard/")) {
                candidates.add("$primaryRoot/" + p.removePrefix("/sdcard/"))
            }
        }
        for (path in candidates) {
            val relative = when {
                path == primaryRoot -> ""
                path.startsWith("$primaryRoot/") -> path.removePrefix("$primaryRoot/")
                else -> null
            }
            if (relative != null) {
                if (isRestricted(relative)) return null
                return if (relative.isEmpty()) "primary:" else "primary:$relative"
            }
        }
        // 可移动存储：/storage/XXXX-XXXX/...
        val pattern = Regex("^/storage/([^/]+)(?:/(.*))?$")
        val match = pattern.find(canonical) ?: pattern.find(absolute) ?: return null
        val volume = match.groupValues[1]
        if (volume == "emulated" || volume == "self") return null
        val rest = match.groupValues[2]
        if (isRestricted(rest)) return null
        return if (rest.isEmpty()) "$volume:" else "$volume:$rest"
    }

    private fun isRestricted(relativePath: String): Boolean {
        val p = relativePath.lowercase()
        return p == "android/data" || p.startsWith("android/data/") ||
            p == "android/obb" || p.startsWith("android/obb/")
    }
}
