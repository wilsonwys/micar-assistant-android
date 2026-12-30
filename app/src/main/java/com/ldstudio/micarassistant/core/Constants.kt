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

    // 实时车况 iid 集合（与小米汽车 App 车辆状态页编号对齐）：
    // 电量 4.4.1、CLTC 4.4.18、WLTC 4.4.3、累计里程 13.2.1、车速 13.3.1、挡位 13.6.1；
    // 座舱 7.2.1/7.2.3/7.1.1/7.1.4、后档加热 12.1.2、极速制冷/制热 7.7.13/7.7.12；
    // 车锁 2.1.3、前备箱 2.7.1、后备箱 2.8.1（兼容旧编号 2.8.3）、充电口 8.1.1、哨兵 10.1.1；
    // 车窗 5.1.1~5.4.1、胎压 9.1.1~9.4.1（单位 9.5.1）；
    // 远程启动 13.11.4/13.11.5、定时充电 17.1.5/17.1.6/17.1.7；
    // 实时位置 13.1.8（坐标系类型：2=GCJ-02，0=WGS-84）、13.1.9（经度）、13.1.10（纬度）
    val REFRESH_IIDS = listOf(
        "4.4.1", "4.4.18", "4.4.3", "13.2.1", "13.3.1", "13.6.1",
        "7.2.1", "7.2.3", "7.1.1", "7.1.4", "12.1.2", "7.7.13", "7.7.12",
        "2.1.3", "2.7.1", "2.8.1", "2.8.3", "8.1.1", "10.1.1",
        "5.1.1", "5.2.1", "5.3.1", "5.4.1",
        "9.1.1", "9.2.1", "9.3.1", "9.4.1", "9.5.1",
        "13.11.4", "13.11.5",
        "17.1.5", "17.1.6", "17.1.7",
        "13.1.8", "13.1.9", "13.1.10"
    )

    /**
     * 实时状态轮询只请求的高频 iid 子集：电量/续航/总里程、车速/档位、车锁、门舱、充电口、车窗、胎压、实时定位。
     * 空调/座舱/哨兵/远程启动/定时充电等低频字段仍由全量同步刷新，轮询结果按 iid 合并进已有状态。
     */
    val REALTIME_IIDS = listOf(
        "4.4.1", "4.4.18", "4.4.3", "13.2.1", "13.3.1", "13.6.1",
        "2.1.3", "2.7.1", "2.8.1", "2.8.3", "8.1.1",
        "5.1.1", "5.2.1", "5.3.1", "5.4.1",
        "9.1.1", "9.2.1", "9.3.1", "9.4.1", "9.5.1",
        "13.1.8", "13.1.9", "13.1.10"
    )

    const val TIMEZONE = "Asia/Shanghai"
    const val SYNC_BATCH = 6
    const val TRIP_RETENTION_DAYS = 365
    /** 每次请求之间的最小间隔，避免短时间内大量拉取触发接口限流 */
    const val API_REQUEST_GAP_MS = 80L
    /** 自适应节流：初始每累计 60 次请求主动暂停约 2.5 秒（先设高，遇限流再逐步收紧） */
    const val API_BATCH_INITIAL = 60
    /** 限流收紧后的最小批量阈值（每 4 次请求就暂停一次，最低不再继续缩小） */
    const val API_BATCH_MIN = 4
    const val API_BATCH_PAUSE_MS = 2500L
    const val API_BATCH_MAX_PAUSE_MS = 30000L
    /** 连续成功且安静一段时间后，批量阈值缓慢恢复一档 */
    const val API_PACER_RECOVERY_STREAK = 120
    const val API_PACER_RECOVERY_QUIET_MS = 5 * 60 * 1000L
    /** 单个请求遇到普通可重试错误时的总尝试次数（含首次） */
    const val API_RETRY_TIMES = 3
    /** 遇到限流/系统繁忙时允许的尝试次数（含首次），每次由自适应节流等待后再试 */
    const val API_RATE_LIMIT_RETRY_TIMES = 5
    const val API_RETRY_BASE_MS = 700L
    /** 本地诊断日志保留天数与容量上限（单日文件与总目录双重限制） */
    const val DIAG_RETENTION_DAYS = 3
    const val DIAG_MAX_DAY_BYTES = 512 * 1024
    const val DIAG_MAX_TOTAL_BYTES = 3L * 1024 * 1024
    /** 调试 ZIP 中携带的持久化日志上限（最近文件优先，避免包过大） */
    const val DEBUG_ZIP_LOG_MAX_FILES = 4
    const val DEBUG_ZIP_LOG_MAX_CHARS_PER_FILE = 120_000
    /** 每次同步主动探测最近 N 天的行程列表，修复活跃日缺失造成的空档 */
    const val TRIP_PROBE_DAYS = 45
    /** 行程详情/轨迹失败后的退避间隔（按失败次数递增，封顶 4 小时，不丢弃待补项） */
    val TRIP_RETRY_BACKOFF_MS = longArrayOf(
        60_000L, 180_000L, 600_000L, 1_800_000L, 3_600_000L, 7_200_000L, 14_400_000L
    )
    /** 连续多条行程拉取失败（通常为网络/接口整体异常）时中止本轮，避免放大请求 */
    const val TRIP_RETRY_MAX_CONSECUTIVE_FAILURES = 3
    /** 最近 N 天（含当天）无条件重新拉取行程列表并检查空日期 */
    const val TRIP_RECENT_RECHECK_DAYS = 2
    /** 空日期缓存有效期（天）：超过后重新探测一次，避免行程延后入库被长期跳过 */
    const val TRIP_EMPTY_CACHE_DAYS = 14
    /** 手动同步硬超时（分钟） */
    const val SYNC_HARD_TIMEOUT_MINUTES = 10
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
