package com.ldstudio.micarassistant.core

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File

/** 通过系统分享面板分享当前安装包，文件名固定为「米车助手-v版本号.apk」 */
object ApkShare {
    const val MIME_APK = "application/vnd.android.package-archive"

    fun shareFileName(): String = "${AppInfo.APP_NAME}-v${AppInfo.VERSION_NAME}.apk"

    /** 将当前安装的 base APK 复制到 cache/share，并返回 FileProvider content:// 地址 */
    fun prepareUri(context: Context): Uri {
        val source = File(context.applicationInfo.sourceDir)
        if (!source.exists()) throw IllegalStateException("找不到当前安装包")
        val dir = File(context.cacheDir, "share").apply { mkdirs() }
        // 清理历史版本，避免缓存目录堆积
        val keep = shareFileName()
        dir.listFiles()?.forEach { f ->
            if (f.isFile && f.name != keep) runCatching { f.delete() }
        }
        val target = File(dir, keep)
        if (!target.exists() || target.length() != source.length() || target.lastModified() < source.lastModified()) {
            source.copyTo(target, overwrite = true)
        }
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", target)
    }

    fun buildShareIntent(context: Context, uri: Uri): Intent {
        val name = shareFileName()
        val send = Intent(Intent.ACTION_SEND).apply {
            type = MIME_APK
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, name)
            putExtra(Intent.EXTRA_TITLE, name)
            clipData = ClipData.newRawUri(name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(send, "分享 $name").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
}
