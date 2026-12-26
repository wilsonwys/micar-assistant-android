package com.ldstudio.micarassistant.core

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File

/** 将脱敏后的调试 ZIP 写入缓存并生成可分享的 FileProvider 地址 */
object DebugShare {
    const val MIME_ZIP = "application/zip"

    fun prepareUri(context: Context, fileName: String, bytes: ByteArray): Uri {
        val dir = File(File(context.cacheDir, "share"), "debug").apply { mkdirs() }
        // 只保留本次生成的调试包，避免缓存目录堆积
        dir.listFiles()?.forEach { f ->
            if (f.isFile && f.name != fileName) runCatching { f.delete() }
        }
        val target = File(dir, fileName)
        target.writeBytes(bytes)
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", target)
    }

    fun buildShareIntent(uri: Uri, fileName: String): Intent {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = MIME_ZIP
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, fileName)
            putExtra(Intent.EXTRA_TITLE, fileName)
            putExtra(Intent.EXTRA_TEXT, "米车助手调试包（已脱敏）")
            clipData = ClipData.newRawUri(fileName, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(send, "分享调试包 $fileName").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
}
