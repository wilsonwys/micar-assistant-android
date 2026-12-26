package com.ldstudio.micarassistant.domain

/**
 * 隐私模式（顶栏眼睛按钮）显示层脱敏规则：
 * - 车牌：保留省份简称与发牌机关字母，其余以 6 个星号代替，如 皖A12345 → 皖A******
 * - 地址：仅保留可识别的省/市/区县行政区划前缀，其余以 4 个星号代替，如 安徽省合肥市蜀山区长江西路 → 安徽省合肥市蜀山区****
 * - 无法识别行政区划的地名（POI/小区/停车场等）与停车位整体显示 ****
 * 只影响界面展示，不改动本地数据库与导出备份。
 */
object PrivacyMask {
    const val PLATE_SUFFIX = "******"
    const val ADDRESS_SUFFIX = "****"

    private const val PLACEHOLDER = "—"

    private val MUNICIPALITY_RE = Regex("^(北京市|上海市|天津市|重庆市)")
    private val PROVINCE_RE = Regex("^(.{2,12}?(?:特别行政区|自治区|省))")
    private val CITY_RE = Regex("^(.{2,12}?(?:自治州|地区|盟|市))")
    private val DISTRICT_RE = Regex("^(.{1,10}?(?:新区|自治县|自治旗|区|县|旗|市))")

    /** 这些词以「市/区」结尾但通常不是行政区划，避免把小区/超市等名称误当作城市或区县保留 */
    private val CITY_STOP_SUFFIXES = listOf(
        "城市", "超市", "夜市", "集市", "门市", "股市", "楼市", "车市", "都市", "上市", "闹市", "早市"
    )
    private val DISTRICT_STOP_SUFFIXES = listOf(
        "小区", "社区", "园区", "校区", "景区", "街区", "商区", "片区", "厂区", "营区", "站区",
        "病区", "展区", "库区", "矿区", "生活区", "办公区", "住宅区", "商业区", "工业区", "产业区",
        "别墅区", "公寓区"
    )

    /** 车牌脱敏：保留前 2 位（省份简称 + 发牌机关字母），如 皖A****** */
    fun plate(raw: String): String {
        val s = raw.trim()
        if (s.isEmpty() || s == PLACEHOLDER) return s
        val compact = s.replace(" ", "")
        if (compact.length <= 2) return PLATE_SUFFIX
        return compact.take(2) + PLATE_SUFFIX
    }

    /** 地址脱敏：保留到可识别的省市区，后面补 4 个星号；无法识别则整体显示 **** */
    fun address(raw: String): String {
        val s = raw.trim()
        if (s.isEmpty() || s == PLACEHOLDER) return s
        var rest = s
        val kept = StringBuilder()

        val muni = MUNICIPALITY_RE.find(rest)?.value
        if (muni != null) {
            kept.append(muni)
            rest = rest.substring(muni.length)
        } else {
            val province = PROVINCE_RE.find(rest)?.groupValues?.get(1)
            if (province != null) {
                kept.append(province)
                rest = rest.substring(province.length)
            }
            matchCity(rest)?.let { city ->
                kept.append(city)
                rest = rest.substring(city.length)
            }
        }

        if (kept.isNotEmpty()) {
            matchDistrict(rest)?.let { district ->
                kept.append(district)
            }
        }

        val prefix = kept.toString().trim()
        return if (prefix.isEmpty()) ADDRESS_SUFFIX else prefix + ADDRESS_SUFFIX
    }

    /** 停车位等未结构化位置信息：整体隐藏为 **** */
    fun spot(raw: String): String {
        val s = raw.trim()
        if (s.isEmpty() || s == PLACEHOLDER) return s
        return ADDRESS_SUFFIX
    }

    /**
     * 地图起点/终点气泡文案脱敏：保持「起点：」「终点：」前缀，仅处理其后的地点名；
     * 「回放位置」等普通状态文字原样返回。
     */
    fun markerLabel(text: String): String {
        return when {
            text.startsWith("起点：") -> "起点：" + address(text.removePrefix("起点："))
            text.startsWith("终点：") -> "终点：" + address(text.removePrefix("终点："))
            else -> text
        }
    }

    private fun matchCity(rest: String): String? {
        val candidate = CITY_RE.find(rest)?.groupValues?.get(1) ?: return null
        if (CITY_STOP_SUFFIXES.any { candidate.endsWith(it) }) return null
        // 「集贸市场」等：避免把「市」后面的「场」误认为完整城市名
        if (candidate.endsWith("市") && rest.getOrNull(candidate.length) == '场') return null
        return candidate
    }

    private fun matchDistrict(rest: String): String? {
        val candidate = DISTRICT_RE.find(rest)?.groupValues?.get(1) ?: return null
        if (DISTRICT_STOP_SUFFIXES.any { candidate.endsWith(it) }) return null
        // 县级市与城市同理：排除「城市」「超市」等以市结尾的普通词
        if (candidate.endsWith("市")) {
            if (CITY_STOP_SUFFIXES.any { candidate.endsWith(it) }) return null
            if (rest.getOrNull(candidate.length) == '场') return null
        }
        return candidate
    }
}
