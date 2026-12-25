package com.ldstudio.micarassistant.core

object Constants {
    const val ICCC_BASE = "https://mobile.iccc.xiaomiev.com/mobile"
    const val ACCOUNT_BASE = "https://account.xiaomi.com/pass"
    const val SID = "iccc_app_api"
    const val CALLBACK = "$ICCC_BASE/sts"
    const val APP_PACKAGE = "com.mi.car.mobile"

    // 网页版（Cloudflare Workers / iOS Runner）业务请求 UA：只配最小 Cookie（serviceToken + cUserId）
    const val UA_HTTP = "Runner/25121723 CFNetwork/3860.300.31 Darwin/25.2.0"
    // Android 端小米汽车 App 业务请求 UA：需与下方 Android 设备头成套使用
    const val UA_ANDROID_HTTP = "okhttp/3.14.9"
    // 固定模拟设备信息与 UA（不读取本机设备信息，避免与同机小米汽车 App 登录冲突；UA 与设备头保持同一套 Android 设备）
    const val DEVICE_MODEL = "25128PNA1C"
    const val DEVICE_OS_VERSION = "BP2A.250605.031.A3"
    const val ANDROID_SDK = "36"
    const val APP_VERSION = "2.3.25"
    const val APP_VERSION_CODE = "26040914"
    const val UA_PASSPORT =
        "Dalvik/2.1.0 (Linux; U; Android 15; 25128PNA1C Build/BP2A.250605.031.A3) " +
            "APP/car.mobile APPV/26040914 MK/WGlhb21pIDE1IFVsdHJh " +
            "SDKV/5.3.0 PassportSDK/5.3.0 XiaomiAccountSSO/5.3.0 " +
            "CPN/com.mi.car.mobile passport-ui/5.3.0 " +
            "DEVT/UGhvbmU= BRA/WGlhb21p DEVS/QW5kcm9pZA=="

    val CAR_VIEW_LIST = listOf(
        "SIDE_VIEW_DARK", "TOP_VIEW_DARK", "OBLIQUE_VIEW_HALF", "SIDE_VIEW_DARK_HD"
    )

    // 实时车况 iid 集合：电量/续航/里程/车速/档位、座舱与空调、门窗、胎压、远程启动
    val REFRESH_IIDS = listOf(
        "4.4.1", "4.4.3", "13.2.1", "13.3.1", "13.6.1",
        "7.2.1", "7.2.3", "7.1.1", "7.1.4", "7.7.13", "7.7.12",
        "2.1.3", "2.8.3",
        "5.1.1", "5.2.1", "5.3.1", "5.4.1",
        "9.1.1", "9.2.1", "9.3.1", "9.4.1", "9.5.1",
        "13.11.4", "13.11.5"
    )

    const val TIMEZONE = "Asia/Shanghai"
    const val SYNC_BATCH = 6
    const val TRIP_RETENTION_DAYS = 365
    const val FOOTPRINT_TRACK_STEP = 4

    const val TIRE_WARN_KPA = 230
    const val LONG_TRIP_KM = 10.0
}

object Sources {
    const val CARS = "getUserCarListV3"
    const val TRIP_MONTHS = "queryTripMonths"
    const val MONTH_STATS = "queryMonthStats"
    const val DATA_PAGE = "trip/dataPage"
    const val TRIP_LIST = "trip/list"
    const val TRIP_DETAIL = "trip/detail"
    const val TRIP_TRACK = "trip/track"
    const val CHARGE_MONTHS = "queryChargeMonths"
    const val CHARGE_MONTH = "charge/month"
    const val CHARGE_RECORD = "charge/record"
    const val PARKING = "parking-spot"
    const val STATUS = "refreshResults"

    val all = listOf(
        CARS, TRIP_MONTHS, MONTH_STATS, DATA_PAGE, TRIP_LIST, TRIP_DETAIL, TRIP_TRACK,
        CHARGE_MONTHS, CHARGE_MONTH, CHARGE_RECORD, PARKING, STATUS
    )
}

object SyncPhases {
    const val CARS = "cars"
    const val MONTHS = "months"
    const val MONTH_STATS = "month_stats"
    const val DATA_PAGE = "data_page"
    const val CHARGE_MONTHS = "charge_months"
    const val CHARGES = "charges"
    const val STATUS = "status"
    const val TRIP_DAYS = "trip_days"
    const val DETAILS = "details"
    const val DONE = "done"

    fun label(phase: String?): String = when (phase) {
        CARS -> "检查车辆"
        MONTHS -> "检查月份"
        MONTH_STATS -> "补拉月度统计"
        DATA_PAGE -> "补拉总览"
        CHARGE_MONTHS -> "检查充电月份"
        CHARGES -> "补拉充电记录"
        STATUS -> "刷新实时车况"
        TRIP_DAYS -> "补拉行程列表"
        DETAILS -> "补拉行程详情与轨迹"
        DONE -> "已完成"
        else -> "未开始"
    }
}
