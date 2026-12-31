package com.ldstudio.micarassistant.data.settings

import com.ldstudio.micarassistant.domain.PrivacyMask
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.put
import java.security.MessageDigest

/**
 * 导出备份脱敏：用于提供给开发者分析问题的备份。
 *
 * - 车牌保留省份简称与发牌机关字母（如 皖A******），VIN / encodeVin / 昵称 / 高德 Key 等替换为 ****
 * - 行程地址保留省市区前缀 + ****；停车位、实时定位坐标隐藏
 * - 车辆 / 用户 / 行程 / 充电 / 设备等标识统一替换为稳定的匿名 ID（同值映射一致，保留记录间关联）
 * - 轨迹与行程起终点坐标平移为相对坐标（首点为 0,0），保留轨迹形状、距离与速度分析能力
 * - 根节点写入 `sanitized: true`，导入时拒绝脱敏备份，避免覆盖真实数据
 *
 * 分析所需的里程、时长、速度、评分、能耗、充电、状态 iid 等数值字段保持不变。
 */
object BackupSanitizer {
    const val FLAG = "sanitized"
    private const val NOTE_KEY = "sanitizedNote"
    private const val MASK = "****"

    private val PLATE_RE = Regex(
        "[京津沪渝冀豫云辽黑湘皖鲁新苏浙赣鄂桂甘晋蒙陕吉闽贵粤青藏川宁琼][A-HJ-NP-Z][·\\-\\s]?[A-HJ-NP-Z0-9]{5,6}"
    )
    private val PHONE_RE = Regex("(?<!\\d)1[3-9]\\d{9}(?!\\d)")
    private val ID_CARD_RE = Regex("(?<!\\d)\\d{17}[\\dXx](?!\\d)")

    private val PLATE_KEYS = setOf("carplate", "plate", "plateno", "licenseplate", "platenumber")
    private val VIN_KEYS = setOf("vin", "encodevin", "frameno", "chassisno", "vehiclevin")
    private val ID_KEYS = setOf(
        "vid", "icccvid", "userid", "uid", "carid", "deviceid", "eui", "mobile", "phone", "phonenumber",
        "cuserid", "xiaomiid", "xiaomiuserid", "loginid", "accountid", "openid", "unionid", "tripid", "chargeid"
    )
    private val ADDRESS_KEYS = setOf(
        "startlocation", "endlocation", "tripstartlocation", "tripendlocation", "location", "address",
        "addressname", "poiname", "placename", "destination", "origin", "startaddress", "endaddress",
        "homeaddress", "companyaddress"
    )
    private val SPOT_KEYS = setOf("parkingspotnumber", "parkingspot", "parking", "spot", "parkingspacenumber")
    private val COORD_KEYS = setOf(
        "latitude", "longitude", "lat", "lng", "lon", "tripstartlatitude", "tripstartlongitude",
        "tripendlatitude", "tripendlongitude", "gpslat", "gpslng", "gpslatitude", "gpslongitude"
    )
    private val SECRET_KEYS = setOf(
        "amapkey", "token", "servicetoken", "passtoken", "ssecurity", "cookie", "authorization",
        "accesstoken", "refreshtoken", "password"
    )
    private val NICKNAME_KEYS = setOf("carname")

    private data class Ctx(val source: String, val shifted: Boolean)

    fun isSanitized(root: JsonObject): Boolean =
        (root[FLAG] as? JsonPrimitive)?.booleanOrNull == true

    fun isSanitized(text: String): Boolean {
        val root = runCatching { Json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return false
        return isSanitized(root)
    }

    fun sanitizeJson(text: String): String {
        val root = Json.parseToJsonElement(text) as? JsonObject
            ?: throw IllegalArgumentException("备份内容不是有效的 JSON 对象")
        return sanitize(root).toString()
    }

    fun sanitize(root: JsonObject): JsonObject = buildJsonObject {
        root.forEach { (k, v) ->
            when (k) {
                "records" -> {
                    if (v is JsonArray) put("records", JsonArray(v.map { sanitizeRecord(it) })) else put(k, v)
                }
                "settings" -> {
                    if (v is JsonObject) put("settings", sanitizeSettings(v)) else put(k, v)
                }
                FLAG, NOTE_KEY -> Unit
                else -> put(k, v)
            }
        }
        put(FLAG, true)
        put(NOTE_KEY, "已脱敏，仅供开发分析，不能导入恢复")
    }

    private fun sanitizeRecord(el: JsonElement): JsonElement {
        val o = el as? JsonObject ?: return sanitizeElement(el, Ctx("", false))
        val source = (o["source"] as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty()
        val ctx = Ctx(source, false)
        return buildJsonObject {
            o.forEach { (k, v) ->
                when (normalize(k)) {
                    "source" -> put(k, v)
                    "bizkey" -> {
                        val s = (v as? JsonPrimitive)?.takeIf { it.isString }?.content
                        if (!s.isNullOrBlank() && looksLikeOpaqueId(s)) put(k, JsonPrimitive(pseudonym(s))) else put(k, v)
                    }
                    "vid" -> {
                        val s = (v as? JsonPrimitive)?.takeIf { it.isString }?.content
                        if (!s.isNullOrBlank()) put(k, JsonPrimitive(pseudonym(s))) else put(k, v)
                    }
                    "rawjson" -> {
                        val s = (v as? JsonPrimitive)?.takeIf { it.isString }?.content
                        put(k, JsonPrimitive(sanitizeRaw(s, source)))
                    }
                    else -> put(k, v)
                }
            }
        }
    }

    private fun sanitizeRaw(raw: String?, source: String): String {
        if (raw.isNullOrBlank()) return raw.orEmpty()
        val el = runCatching { Json.parseToJsonElement(raw) }.getOrNull()
            ?: return scrubText(raw)
        val sanitized = when (source) {
            "trip/track" -> sanitizeTrack(el)
            "trip/detail" -> sanitizeDetail(el)
            "refreshResults" -> sanitizeStatus(el)
            else -> sanitizeElement(el, Ctx(source, false))
        }
        return sanitized.toString()
    }

    /** 轨迹坐标整体平移：以首个有效点为原点，保留轨迹形状、距离与速度关系，隐藏真实位置 */
    private fun sanitizeTrack(el: JsonElement): JsonElement {
        val obj = el as? JsonObject ?: return sanitizeElement(el, Ctx("trip/track", false))
        val track = obj["locationTrack"] as? JsonArray
            ?: return sanitizeElement(obj, Ctx("trip/track", false))
        val base = track.firstNotNullOfOrNull { p ->
            val po = p as? JsonObject ?: return@firstNotNullOfOrNull null
            val lat = numberOrNull(po, "latitude", "lat")
            val lng = numberOrNull(po, "longitude", "lng", "lon")
            if (lat != null && lng != null) lat to lng else null
        } ?: (0.0 to 0.0)
        val shifted = JsonArray(track.map { p ->
            val po = p as? JsonObject ?: return@map p
            buildJsonObject {
                po.forEach { (k, v) ->
                    when (normalize(k)) {
                        "latitude", "lat" -> {
                            val lat = numberOrNull(po, "latitude", "lat") ?: base.first
                            put(k, JsonPrimitive(round6(lat - base.first)))
                        }
                        "longitude", "lng", "lon" -> {
                            val lng = numberOrNull(po, "longitude", "lng", "lon") ?: base.second
                            put(k, JsonPrimitive(round6(lng - base.second)))
                        }
                        else -> put(k, v)
                    }
                }
            }
        })
        val replaced = buildJsonObject {
            obj.forEach { (k, v) ->
                if (k == "locationTrack") put(k, shifted) else put(k, v)
            }
        }
        return sanitizeElement(replaced, Ctx("trip/track", true))
    }

    /** 行程详情起终点坐标平移：起点置 0,0，终点保留相对位移 */
    private fun sanitizeDetail(el: JsonElement): JsonElement {
        val obj = el as? JsonObject ?: return sanitizeElement(el, Ctx("trip/detail", false))
        val sLat = numberOrNull(obj, "tripStartLatitude")
        val sLng = numberOrNull(obj, "tripStartLongitude")
        val eLat = numberOrNull(obj, "tripEndLatitude")
        val eLng = numberOrNull(obj, "tripEndLongitude")
        val shifted = buildJsonObject {
            obj.forEach { (k, v) ->
                when (normalize(k)) {
                    "tripstartlatitude" -> put(k, JsonPrimitive(0.0))
                    "tripstartlongitude" -> put(k, JsonPrimitive(0.0))
                    "tripendlatitude" -> put(
                        k,
                        JsonPrimitive(if (eLat != null && sLat != null) round6(eLat - sLat) else 0.0)
                    )
                    "tripendlongitude" -> put(
                        k,
                        JsonPrimitive(if (eLng != null && sLng != null) round6(eLng - sLng) else 0.0)
                    )
                    else -> put(k, v)
                }
            }
        }
        return sanitizeElement(shifted, Ctx("trip/detail", true))
    }

    /** 实时状态隐藏当前 GPS 定位（13.1.9 经度 / 13.1.10 纬度），其余车况字段保留 */
    private fun sanitizeStatus(el: JsonElement): JsonElement {
        val obj = el as? JsonObject ?: return sanitizeElement(el, Ctx("refreshResults", false))
        val iids = obj["iids"] as? JsonArray
        val replaced = if (iids == null) obj else buildJsonObject {
            obj.forEach { (k, v) ->
                if (k == "iids") {
                    put(k, JsonArray(iids.map { item ->
                        val io = item as? JsonObject ?: return@map item
                        val iid = (io["iid"] as? JsonPrimitive)?.content
                        if (iid == "13.1.9" || iid == "13.1.10") {
                            buildJsonObject {
                                io.forEach { (ik, iv) ->
                                    if (ik == "value") put(ik, JsonNull) else put(ik, iv)
                                }
                            }
                        } else io
                    }))
                } else put(k, v)
            }
        }
        return sanitizeElement(replaced, Ctx("refreshResults", false))
    }

    private fun sanitizeElement(el: JsonElement, ctx: Ctx): JsonElement = when (el) {
        is JsonObject -> buildJsonObject {
            el.forEach { (k, v) -> put(k, sanitizeField(k, v, ctx)) }
        }
        is JsonArray -> JsonArray(el.map { sanitizeElement(it, ctx) })
        is JsonPrimitive -> if (el.isString) JsonPrimitive(scrubText(el.content)) else el
        else -> el
    }

    private fun sanitizeField(key: String, value: JsonElement, ctx: Ctx): JsonElement {
        val nk = normalize(key)
        if (value is JsonPrimitive) {
            if (value.isString) {
                val raw = value.content
                if (raw.isBlank()) return value
                return when {
                    nk in PLATE_KEYS -> JsonPrimitive(PrivacyMask.plate(raw))
                    nk in VIN_KEYS -> JsonPrimitive(MASK)
                    nk in SPOT_KEYS -> JsonPrimitive(PrivacyMask.spot(raw))
                    nk in ADDRESS_KEYS -> JsonPrimitive(PrivacyMask.address(raw))
                    nk in ID_KEYS -> JsonPrimitive(pseudonym(raw))
                    nk in SECRET_KEYS -> JsonPrimitive(MASK)
                    nk in NICKNAME_KEYS -> JsonPrimitive(MASK)
                    nk in COORD_KEYS -> if (ctx.shifted) value else JsonPrimitive(0.0)
                    else -> JsonPrimitive(scrubText(raw))
                }
            }
            if (nk in COORD_KEYS && !ctx.shifted) return JsonPrimitive(0.0)
            return value
        }
        return sanitizeElement(value, ctx)
    }

    private fun sanitizeSettings(o: JsonObject): JsonObject = buildJsonObject {
        o.forEach { (k, v) ->
            when (normalize(k)) {
                "selectedvid", "logindeviceid", "lastlogindeviceid", "logineui" -> {
                    val s = (v as? JsonPrimitive)?.takeIf { it.isString }?.content
                    if (!s.isNullOrBlank()) put(k, JsonPrimitive(pseudonym(s))) else put(k, v)
                }
                "amapkey" -> {
                    val s = (v as? JsonPrimitive)?.takeIf { it.isString }?.content
                    put(k, JsonPrimitive(if (s.isNullOrBlank()) "" else MASK))
                }
                "actualfees" -> {
                    val fees = v as? JsonObject
                    if (fees != null) put(k, buildJsonObject {
                        fees.forEach { (fk, fv) ->
                            put(if (fk.isNotBlank()) pseudonym(fk) else fk, fv)
                        }
                    }) else put(k, v)
                }
                else -> put(k, v)
            }
        }
    }

    /** 同一原始标识始终映射到同一匿名 ID，保留行程/充电/车辆记录之间的关联 */
    fun pseudonym(raw: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        val hex = digest.take(4).joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
        return "id_$hex"
    }

    private fun scrubText(raw: String): String {
        var s = raw.replace(PLATE_RE) { m -> PrivacyMask.plate(m.value) }
        s = s.replace(PHONE_RE) { "1** **** ****" }
        s = s.replace(ID_CARD_RE) { "<身份证号>" }
        return s
    }

    private fun normalize(key: String): String =
        key.lowercase().filter { it.isLetterOrDigit() }

    private fun looksLikeOpaqueId(s: String): Boolean {
        if (s.contains('_')) return true
        if (s.length < 8) return false
        val hasLetter = s.any { it.isLetter() }
        val hasDigit = s.any { it.isDigit() }
        return hasLetter && hasDigit
    }

    private fun numberOrNull(o: JsonObject, vararg keys: String): Double? {
        for (k in keys) {
            val p = o[k] as? JsonPrimitive ?: continue
            p.doubleOrNull?.let { return it }
            if (p.isString) p.content.toDoubleOrNull()?.let { return it }
        }
        return null
    }

    private fun round6(v: Double): Double = Math.round(v * 1_000_000.0) / 1_000_000.0
}
