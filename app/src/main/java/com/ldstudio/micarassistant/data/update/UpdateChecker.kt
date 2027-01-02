package com.ldstudio.micarassistant.data.update

import com.ldstudio.micarassistant.core.AppInfo
import com.ldstudio.micarassistant.domain.UpdateInfo
import com.ldstudio.micarassistant.domain.UpdateReleaseParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/** 读取 GitHub 最新 Release，判断是否有高于当前版本的正式版 */
class UpdateChecker(
    private val apiUrl: String = AppInfo.UPDATE_API_URL,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .callTimeout(12, TimeUnit.SECONDS)
        .build()
) {
    suspend fun check(currentVersion: String = AppInfo.VERSION_NAME): Result<UpdateInfo?> =
        withContext(Dispatchers.IO) {
            runCatching {
                val request = Request.Builder()
                    .url(apiUrl)
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "MicarAssistant/${AppInfo.VERSION_NAME}")
                    .build()
                client.newCall(request).execute().use { resp ->
                    if (!resp.isSuccessful) throw IllegalStateException("检查更新失败：HTTP ${resp.code}")
                    UpdateReleaseParser.parse(resp.body?.string().orEmpty(), currentVersion)
                }
            }
        }
}
