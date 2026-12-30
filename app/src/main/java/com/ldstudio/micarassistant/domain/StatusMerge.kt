package com.ldstudio.micarassistant.domain

import com.ldstudio.micarassistant.core.arr
import com.ldstudio.micarassistant.core.str
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * 合并实时状态 iid：实时轮询请求全部车况 iid，但仍按 iid 合并到旧记录，
 * 避免接口偶发缺项时把已有字段冲掉；未返回的 iid 保留原值与时间戳。
 */
object StatusMerge {
    fun merge(previous: JsonObject?, update: JsonObject): JsonObject {
        val fresh = update.arr("iids").filterIsInstance<JsonObject>()
        if (fresh.isEmpty()) return previous ?: update
        val merged = LinkedHashMap<String, JsonObject>()
        previous?.arr("iids")?.filterIsInstance<JsonObject>()?.forEach { item ->
            item.str("iid")?.let { merged[it] = item }
        }
        fresh.forEach { item ->
            item.str("iid")?.let { merged[it] = item }
        }
        return buildJsonObject {
            previous?.forEach { (k, v) -> if (k != "iids") put(k, v) }
            update.forEach { (k, v) -> if (k != "iids") put(k, v) }
            put("iids", buildJsonArray { merged.values.forEach { add(it) } })
        }
    }
}
