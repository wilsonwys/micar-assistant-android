package com.ldstudio.micarassistant.domain

/**
 * 实时状态轮询与全量同步的周期约束、以及状态变化后的联动刷新判定。
 * 全量同步走 WorkManager 周期任务，系统要求最低 15 分钟；实时状态轮询由应用内协程控制，最低 1 秒。
 */
object RealtimePolicy {
    const val MIN_INTERVAL_SECONDS: Long = 1L
    const val MAX_INTERVAL_SECONDS: Long = 60L * 60L
    const val SYNC_MIN_INTERVAL_MINUTES: Long = 15L
    const val SYNC_MAX_INTERVAL_MINUTES: Long = 24L * 60L

    fun normalizeIntervalSeconds(value: Long): Long =
        value.coerceIn(MIN_INTERVAL_SECONDS, MAX_INTERVAL_SECONDS)

    fun normalizeSyncIntervalMinutes(value: Long): Long =
        value.coerceIn(SYNC_MIN_INTERVAL_MINUTES, SYNC_MAX_INTERVAL_MINUTES)

    /** 从 D 档切到 P 档：行程刚结束，联动补拉行程与轨迹 */
    fun shouldRefreshTrips(previous: StatusInfo?, current: StatusInfo): Boolean =
        previous != null && previous.gear == 3 && current.gear == 0

    /** 充电口由打开变为关闭：可能刚结束充电，联动补拉充电记录 */
    fun shouldRefreshCharges(previous: StatusInfo?, current: StatusInfo): Boolean =
        previous != null && previous.chargePort == 1 && current.chargePort == 2
}
