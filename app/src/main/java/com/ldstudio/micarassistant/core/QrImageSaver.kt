package com.ldstudio.micarassistant.core

import android.content.ContentValues
import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/** 二维码图片保存：下载二维码 PNG 并写入系统相册（Android 10+ 走 MediaStore，无需存储权限） */
object QrImageSaver {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    fun saveToGallery(
        context: Context,
        imageUrl: String,
        now: Long = System.currentTimeMillis()
    ): Result<Uri> = runCatching {
        val bytes = client.newCall(
            Request.Builder()
                .url(imageUrl)
                .header("User-Agent", Constants.UA_PASSPORT)
                .get()
                .build()
        ).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("二维码图片下载失败 HTTP ${resp.code}")
            resp.body?.bytes() ?: throw IllegalStateException("二维码图片为空")
        }
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            ?: throw IllegalStateException("二维码图片解析失败")
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "micar_qr_$now.png")
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.DATE_ADDED, now / 1000)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/MicarAssistant")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException("无法写入系统相册")
        try {
            resolver.openOutputStream(uri)?.use { out ->
                if (!bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)) {
                    throw IllegalStateException("二维码写入失败")
                }
            } ?: throw IllegalStateException("无法打开相册输出流")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val done = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
                resolver.update(uri, done, null, null)
            }
        } catch (e: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            throw e
        }
        uri
    }
}
