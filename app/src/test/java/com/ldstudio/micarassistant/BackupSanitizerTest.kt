package com.ldstudio.micarassistant

import com.ldstudio.micarassistant.data.settings.BackupSanitizer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupSanitizerTest {
    private val vid = "HXMQBKJ9NWHMWKKD9"
    private val tripId = "1452288633739730995_1766659931910_202512"
    private val chargeId = "HXMQBKJ9NWHMWKKD9_1797343201"

    private fun record(source: String, bizKey: String, raw: String, vid: String = this.vid): JsonObject =
        buildJsonObject {
            put("source", source)
            put("biz_key", bizKey)
            put("vid", vid)
            put("occurred_on", "2025-12-25")
            put("raw_json", raw)
            put("first_seen", "2026-12-31T00:00:00Z")
            put("updated_at", "2026-12-31T00:00:00Z")
        }

    private fun sampleRoot(): JsonObject = buildJsonObject {
        put("exportedAt", "2026-12-31T00:00:00Z")
        put("app", "米车助手 Android")
        put("records", buildJsonArray {
            add(record(
                "getUserCarListV3",
                vid,
                """{"carPlate":"皖AB10905","vin":"LSV1234567890ABCD","encodeVin":"U1ZWMQ==","carName":"呱呱","carModel":"Xiaomi YU7 Pro","vid":"$vid"}"""
            ))
            add(record(
                "trip/list",
                "20251225",
                """{"dayStr":"20251225","carTripList":[{"tripId":"$tripId","drivingMileage":3077,"startLocation":"合肥市中国邮政储蓄银行安徽省分行运营中心附近","endLocation":"合肥市云谷名庭附近"}]}"""
            ))
            add(record(
                "trip/detail",
                tripId,
                """{"tripId":"$tripId","icccVid":"3780801748071874728","userId":"87371016","tripStartLocation":"合肥市中国邮政储蓄银行安徽省分行运营中心附近","tripEndLocation":"合肥市云谷名庭附近","tripStartLatitude":31.708884,"tripStartLongitude":117.278452,"tripEndLatitude":31.713543,"tripEndLongitude":117.261731,"drivingMileage":3077,"avgSpeed":"21.0","maxSpeed":69}"""
            ))
            add(record(
                "trip/track",
                tripId,
                """{"tripId":"$tripId","locationType":0,"locationTrack":[{"times":"2025-12-25 18:29:16","longitude":117.283951,"latitude":31.706906},{"times":"2025-12-25 18:29:28","longitude":117.284015,"latitude":31.706817},{"times":"2025-12-25 18:29:42","longitude":117.283986,"latitude":31.706532}]}"""
            ))
            add(record(
                "charge/record",
                chargeId,
                """{"startTime":1797343201000,"energy":"35.9","type":"AC","chargeId":"$chargeId","duration":35455}"""
            ))
            add(record("parking-spot", "parking", """{"parkingSpotNumber":"B2-123"}"""))
            add(record(
                "refreshResults",
                "latest",
                """{"result":null,"iids":[{"iid":"13.1.8","value":2,"timestamp":1},{"iid":"13.1.9","value":"117.26820055555555","timestamp":1},{"iid":"13.1.10","value":"31.712440833333332","timestamp":1},{"iid":"13.3.1","value":30.0,"timestamp":1}]}"""
            ))
        })
        put("settings", buildJsonObject {
            put("theme", "system")
            put("selectedVid", vid)
            put("loginDeviceId", "i9RkohUpWT44e9vq")
            put("lastLoginDeviceId", "i9RkohUpWT44e9vq")
            put("loginEui", "eui-secret")
            put("amapKey", "amap-secret-key")
            put("actualFees", buildJsonObject { put(chargeId, 12.34) })
        })
    }

    private fun records(root: JsonObject): Map<String, JsonObject> =
        (root["records"] as JsonArray).map { it.jsonObject }.associateBy {
            (it["source"] as JsonPrimitive).content
        }

    private fun raw(root: JsonObject, source: String): JsonObject =
        Json.parseToJsonElement((records(root).getValue(source)["raw_json"] as JsonPrimitive).content).jsonObject

    @Test
    fun sanitizedBackupMasksPersonalAndLocationFields() {
        val original = sampleRoot()
        val sanitized = BackupSanitizer.sanitize(original)
        val text = sanitized.toString()

        assertTrue(BackupSanitizer.isSanitized(sanitized))
        assertTrue(BackupSanitizer.isSanitized(text))
        assertFalse(BackupSanitizer.isSanitized(original))
        assertFalse(BackupSanitizer.isSanitized(text.replace("\"sanitized\":true", "\"sanitized\":false")))

        // 原始对象不被就地修改
        assertTrue(original.toString().contains("皖AB10905"))
        assertTrue(original.toString().contains("合肥市中国邮政储蓄银行"))

        // 任何敏感值都不应出现在脱敏结果中
        listOf(
            "皖AB10905", "LSV1234567890ABCD", "U1ZWMQ==", "呱呱", "中国邮政储蓄银行", "云谷名庭",
            "31.708884", "117.278452", "31.713543", "117.261731", "31.706906", "117.283951",
            "117.26820055555555", "31.712440833333332", "HXMQBKJ9NWHMWKKD9", "3780801748071874728",
            "87371016", "B2-123", "i9RkohUpWT44e9vq", "eui-secret", "amap-secret-key"
        ).forEach { assertFalse("脱敏结果不应包含 $it", text.contains(it)) }

        val car = raw(sanitized, "getUserCarListV3")
        assertEquals("皖A******", (car["carPlate"] as JsonPrimitive).content)
        assertEquals("****", (car["vin"] as JsonPrimitive).content)
        assertEquals("****", (car["encodeVin"] as JsonPrimitive).content)
        assertEquals("****", (car["carName"] as JsonPrimitive).content)
        assertEquals("Xiaomi YU7 Pro", (car["carModel"] as JsonPrimitive).content)

        val list = raw(sanitized, "trip/list").let {
            (it["carTripList"] as JsonArray).first().jsonObject
        }
        assertEquals("合肥市****", (list["startLocation"] as JsonPrimitive).content)
        assertEquals("合肥市****", (list["endLocation"] as JsonPrimitive).content)
        assertEquals("3077", (list["drivingMileage"] as JsonPrimitive).content)

        val detail = raw(sanitized, "trip/detail")
        assertEquals("合肥市****", (detail["tripStartLocation"] as JsonPrimitive).content)
        assertEquals("合肥市****", (detail["tripEndLocation"] as JsonPrimitive).content)
        assertEquals("3077", (detail["drivingMileage"] as JsonPrimitive).content)
        assertEquals("21.0", (detail["avgSpeed"] as JsonPrimitive).content)
        assertEquals("69", (detail["maxSpeed"] as JsonPrimitive).content)

        val parking = raw(sanitized, "parking-spot")
        assertEquals("****", (parking["parkingSpotNumber"] as JsonPrimitive).content)
    }

    @Test
    fun identifiersArePseudonymizedConsistentlyAcrossRecords() {
        val sanitized = BackupSanitizer.sanitize(sampleRoot())
        val recs = records(sanitized)
        val car = raw(sanitized, "getUserCarListV3")
        val list = raw(sanitized, "trip/list").let { (it["carTripList"] as JsonArray).first().jsonObject }
        val detail = raw(sanitized, "trip/detail")
        val track = raw(sanitized, "trip/track")
        val charge = raw(sanitized, "charge/record")
        val settings = sanitized["settings"]!!.jsonObject

        val carVid = (car["vid"] as JsonPrimitive).content
        assertTrue(carVid.startsWith("id_"))
        assertEquals(carVid, (recs.getValue("getUserCarListV3")["vid"] as JsonPrimitive).content)
        assertEquals(carVid, (recs.getValue("getUserCarListV3")["biz_key"] as JsonPrimitive).content)
        assertEquals(carVid, (settings["selectedVid"] as JsonPrimitive).content)

        val maskedTripId = (detail["tripId"] as JsonPrimitive).content
        assertTrue(maskedTripId.startsWith("id_"))
        assertEquals(maskedTripId, (list["tripId"] as JsonPrimitive).content)
        assertEquals(maskedTripId, (track["tripId"] as JsonPrimitive).content)
        assertEquals(maskedTripId, (recs.getValue("trip/detail")["biz_key"] as JsonPrimitive).content)
        assertEquals(maskedTripId, (recs.getValue("trip/track")["biz_key"] as JsonPrimitive).content)

        val maskedChargeId = (charge["chargeId"] as JsonPrimitive).content
        assertTrue(maskedChargeId.startsWith("id_"))
        assertEquals(maskedChargeId, (recs.getValue("charge/record")["biz_key"] as JsonPrimitive).content)
        val feeKeys = (settings["actualFees"] as JsonObject).keys
        assertEquals(setOf(maskedChargeId), feeKeys)

        // 设备号匿名化且保持两者一致
        assertEquals(
            (settings["loginDeviceId"] as JsonPrimitive).content,
            (settings["lastLoginDeviceId"] as JsonPrimitive).content
        )
        assertTrue((settings["loginDeviceId"] as JsonPrimitive).content.startsWith("id_"))
        assertEquals("****", (settings["amapKey"] as JsonPrimitive).content)
        assertEquals("system", (settings["theme"] as JsonPrimitive).content)
    }

    @Test
    fun coordinatesAreShiftedButShapeAndSpeedFieldsRemain() {
        val sanitized = BackupSanitizer.sanitize(sampleRoot())

        val track = raw(sanitized, "trip/track")
        val pts = track["locationTrack"] as JsonArray
        val p0 = pts[0].jsonObject
        val p1 = pts[1].jsonObject
        assertEquals(0.0, (p0["latitude"] as JsonPrimitive).content.toDouble(), 1e-9)
        assertEquals(0.0, (p0["longitude"] as JsonPrimitive).content.toDouble(), 1e-9)
        // 相对位移与原始数据一致（保留轨迹形状、距离与速度分析）
        assertEquals(31.706817 - 31.706906, (p1["latitude"] as JsonPrimitive).content.toDouble(), 1e-6)
        assertEquals(117.284015 - 117.283951, (p1["longitude"] as JsonPrimitive).content.toDouble(), 1e-6)
        assertEquals("2025-12-25 18:29:16", (p0["times"] as JsonPrimitive).content)
        assertEquals("2025-12-25 18:29:28", (p1["times"] as JsonPrimitive).content)

        val detail = raw(sanitized, "trip/detail")
        assertEquals(0.0, (detail["tripStartLatitude"] as JsonPrimitive).content.toDouble(), 1e-9)
        assertEquals(0.0, (detail["tripStartLongitude"] as JsonPrimitive).content.toDouble(), 1e-9)
        assertEquals(31.713543 - 31.708884, (detail["tripEndLatitude"] as JsonPrimitive).content.toDouble(), 1e-6)
        assertEquals(117.261731 - 117.278452, (detail["tripEndLongitude"] as JsonPrimitive).content.toDouble(), 1e-6)

        val status = raw(sanitized, "refreshResults")
        val iids = (status["iids"] as JsonArray).map { it.jsonObject }.associateBy {
            (it["iid"] as JsonPrimitive).content
        }
        assertTrue(iids.getValue("13.1.9")["value"] is JsonNull)
        assertTrue(iids.getValue("13.1.10")["value"] is JsonNull)
        assertEquals("30.0", (iids.getValue("13.3.1")["value"] as JsonPrimitive).content)
        assertEquals("2", (iids.getValue("13.1.8")["value"] as JsonPrimitive).content)
    }

    @Test
    fun freeTextPlateIsMaskedAndMalformedRawIsScrubbed() {
        val root = buildJsonObject {
            put("records", buildJsonArray {
                add(record(
                    "trip/list",
                    "20251225",
                    """{"dayStr":"20251225","note":"车主皖AB10905，电话13812345678，证件340123199001011234"}"""
                ))
                add(record("trip/detail", "trip_1", "not-json 皖AB10905 13812345678"))
            })
        }
        val sanitized = BackupSanitizer.sanitize(root)
        val text = sanitized.toString()
        assertFalse(text.contains("皖AB10905"))
        assertFalse(text.contains("13812345678"))
        assertFalse(text.contains("340123199001011234"))
        val list = raw(sanitized, "trip/list")
        assertEquals("车主皖A******，电话1** **** ****，证件<身份证号>", (list["note"] as JsonPrimitive).content)
        val malformed = (records(sanitized).getValue("trip/detail")["raw_json"] as JsonPrimitive).content
        assertTrue(malformed.contains("皖A******"))
        assertTrue(malformed.contains("1** **** ****"))
    }

    @Test
    fun sanitizedJsonIsRejectedByImportGuard() {
        val sanitizedText = BackupSanitizer.sanitizeJson(sampleRoot().toString())
        assertTrue(BackupSanitizer.isSanitized(sanitizedText))
        assertFalse(BackupSanitizer.isSanitized(sampleRoot().toString()))
        assertNotEquals(
            Json.parseToJsonElement(sanitizedText),
            Json.parseToJsonElement(sampleRoot().toString())
        )
        // 无法解析为 JSON 对象时抛出异常
        assertTrue(runCatching { BackupSanitizer.sanitizeJson("[]") }.isFailure)
        assertNull(runCatching { Json.parseToJsonElement(sanitizedText).jsonObject["missing"] }.getOrNull())
    }
}
