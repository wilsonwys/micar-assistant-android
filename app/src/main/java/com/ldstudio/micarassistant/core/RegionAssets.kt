package com.ldstudio.micarassistant.core

import android.content.Context
import com.ldstudio.micarassistant.domain.RegionIndex
import com.ldstudio.micarassistant.domain.RegionIndexCodec

/** 离线行政区划边界资源加载器：首次使用时从 assets/regions.bin 解析并缓存在内存中。 */
object RegionAssets {
    private const val ASSET_NAME = "regions.bin"

    @Volatile
    private var cached: RegionIndex? = null

    @Volatile
    private var failed: Boolean = false

    fun load(context: Context): RegionIndex? {
        cached?.let { return it }
        if (failed) return null
        synchronized(this) {
            cached?.let { return it }
            if (failed) return null
            return runCatching {
                context.applicationContext.assets.open(ASSET_NAME).use { RegionIndexCodec.read(it) }
            }.onSuccess { cached = it }
                .onFailure {
                    failed = true
                    Diag.error("REGION", "加载行政区划数据失败", it)
                }
                .getOrNull()
        }
    }

    fun resetForTest() {
        cached = null
        failed = false
    }
}
