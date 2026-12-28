package com.ldstudio.micarassistant.domain

/** 单月充电汇总：电量与电费（电费按记录实际/估算结果累加，该月无任何可计算电费时为 null） */
data class MonthlyChargeStat(
    val month: String,
    val label: String,
    val energy: Double,
    val fee: Double?,
    val costedCount: Int
)

private class MonthAcc {
    var energy: Double = 0.0
    var fee: Double = 0.0
    var costed: Int = 0
}

/** 月份显示：2026-12 → 26/12 */
fun monthLabel(month: String): String =
    if (month.length >= 7) "${month.substring(2, 4)}/${month.substring(5, 7)}" else month

/**
 * 按月份汇总充电记录，按月份升序返回。
 * 忽略缺少有效日期（yyyy-MM）的记录；电费按分累加后统一四舍五入到分。
 */
fun summarizeChargeByMonth(
    records: List<ChargeRecord>,
    costOf: (ChargeRecord) -> ChargeCost
): List<MonthlyChargeStat> {
    val map = LinkedHashMap<String, MonthAcc>()
    for (r in records) {
        val month = r.date.take(7)
        if (month.length != 7 || month[4] != '-') continue
        val acc = map.getOrPut(month) { MonthAcc() }
        acc.energy += r.energy
        val amount = costOf(r).amount
        if (amount != null && amount.isFinite() && amount >= 0.0) {
            acc.fee += amount
            acc.costed++
        }
    }
    return map.entries.sortedBy { it.key }.map { (month, acc) ->
        MonthlyChargeStat(
            month = month,
            label = monthLabel(month),
            energy = acc.energy,
            fee = if (acc.costed > 0) roundToCents(acc.fee) else null,
            costedCount = acc.costed
        )
    }
}
