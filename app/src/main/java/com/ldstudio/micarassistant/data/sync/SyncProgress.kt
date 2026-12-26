package com.ldstudio.micarassistant.data.sync

import com.ldstudio.micarassistant.core.SyncPhases

/** 同步阶段顺序（用于展示「第 N/9 阶段」与整体进度） */
val SYNC_PHASE_ORDER: List<String> = listOf(
    SyncPhases.CARS,
    SyncPhases.MONTHS,
    SyncPhases.MONTH_STATS,
    SyncPhases.DATA_PAGE,
    SyncPhases.CHARGE_MONTHS,
    SyncPhases.CHARGES,
    SyncPhases.STATUS,
    SyncPhases.TRIP_DAYS,
    SyncPhases.DETAILS
)

const val SYNC_PHASE_COUNT: Int = 9

data class SyncProgress(
    val phaseNumber: Int = 1,
    val phaseCount: Int = SYNC_PHASE_COUNT,
    val stepDone: Int = 0,
    val stepTotal: Int = 0,
    val overall: Float = 0f
)

/** 根据当前游标计算阶段序号与当前阶段内的进度，供顶栏/设置页直观显示 */
fun syncProgressOf(cursor: SyncCursor): SyncProgress {
    if (cursor.phase == SyncPhases.DONE) {
        return SyncProgress(SYNC_PHASE_COUNT, SYNC_PHASE_COUNT, 1, 1, 1f)
    }
    val index = SYNC_PHASE_ORDER.indexOf(cursor.phase).let { if (it < 0) 0 else it }
    val (done, total) = when (cursor.phase) {
        SyncPhases.MONTH_STATS -> cursor.monthIdx to cursor.months.size
        SyncPhases.CHARGES -> cursor.chargeIdx to cursor.chargeMonths.size
        SyncPhases.TRIP_DAYS -> cursor.dayIdx to cursor.activeDays.size
        SyncPhases.DETAILS -> {
            val pending = cursor.pendingTrips.size
            val totalKnown = maxOf(cursor.detailTotal, pending)
            (totalKnown - pending).coerceAtLeast(0) to totalKnown
        }
        else -> 0 to 0
    }
    val fraction = when {
        total > 0 -> (done.toFloat() / total).coerceIn(0f, 1f)
        else -> 0f
    }
    val overall = ((index + fraction) / SYNC_PHASE_COUNT).coerceIn(0f, 0.995f)
    return SyncProgress(
        phaseNumber = index + 1,
        phaseCount = SYNC_PHASE_COUNT,
        stepDone = done.coerceAtLeast(0),
        stepTotal = total.coerceAtLeast(0),
        overall = overall
    )
}

/** 按当前进度与已用时间粗略估算剩余时间；进度过小或已用时太短时不估算，避免误导 */
fun estimateRemainingMs(progress: SyncProgress, elapsedMs: Long): Long? {
    if (elapsedMs < 3_000L) return null
    val fraction = progress.overall
    if (fraction < 0.06f || fraction >= 0.995f) return null
    val remaining = (elapsedMs.toDouble() * (1.0 - fraction) / fraction).toLong()
    return remaining.coerceAtLeast(1_000L)
}

/** 将毫秒格式化为「X 分 YY 秒」/「YY 秒」，用于同步耗时与预计剩余 */
fun formatDurationMs(ms: Long): String {
    val totalSec = (ms.coerceAtLeast(0L) / 1000L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return if (min > 0L) "${min} 分 ${sec.toString().padStart(2, '0')} 秒" else "${sec} 秒"
}
