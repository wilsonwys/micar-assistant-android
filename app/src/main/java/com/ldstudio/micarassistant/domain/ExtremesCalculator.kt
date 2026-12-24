package com.ldstudio.micarassistant.domain

object ExtremesCalculator {
    private data class Row(
        val tripId: String,
        val start: String,
        val end: String,
        val mileage: Double,
        val duration: Double,
        val avgSpeed: Double,
        val maxSpeed: Double,
        val from: String,
        val to: String
    ) {
        val date: String get() = start.take(10)
        val startHm: String get() = if (start.length >= 16) start.substring(11, 16) else ""
        val endHm: String get() = if (end.length >= 16) end.substring(11, 16) else ""
        val startHms: String get() = hms(start)
        val endHms: String get() = hms(end)
        private fun hms(s: String): String {
            val part = if (s.length >= 19) s.substring(11, 19) else s.drop(11).padEnd(8, '0')
            return part
        }
    }

    fun compute(details: List<TripDetail>): ExtremeResult {
        val rows = details.mapNotNull { d ->
            val start = d.startTimeRaw
            val end = d.endTimeRaw
            if (!Regex("^\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}").containsMatchIn(start) ||
                !Regex("^\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}").containsMatchIn(end)
            ) return@mapNotNull null
            Row(
                tripId = d.tripId,
                start = start,
                end = end,
                mileage = d.mileageMeters,
                duration = d.durationMs,
                avgSpeed = d.avgSpeed ?: 0.0,
                maxSpeed = d.maxSpeed ?: 0.0,
                from = d.startLocation,
                to = d.endLocation
            )
        }
        if (rows.isEmpty()) return ExtremeResult(total = 0, items = emptyList())

        val byMileage = rows.filter { it.mileage > 0 }
        val byDuration = rows.filter { it.duration > 0 }
        val byAvg = rows.filter { it.avgSpeed > 0 && it.mileage > 0 }
        val byMaxCandidate = rows.filter { it.maxSpeed > 0 && it.mileage >= 10000 }
        val maxPool = if (byMaxCandidate.isNotEmpty()) byMaxCandidate else rows.filter { it.maxSpeed > 0 }

        fun extreme(list: List<Row>, score: (Row) -> Double, max: Boolean = true): Row? {
            var best: Row? = null
            for (r in list) {
                if (best == null) {
                    best = r
                } else {
                    val better = if (max) score(r) > score(best) else score(r) < score(best)
                    if (better) best = r
                }
            }
            return best
        }

        fun extremeStr(list: List<Row>, score: (Row) -> String, max: Boolean = true): Row? {
            var best: Row? = null
            for (r in list) {
                if (best == null) {
                    best = r
                } else {
                    val cmp = score(r).compareTo(score(best))
                    val better = if (max) cmp > 0 else cmp < 0
                    if (better) best = r
                }
            }
            return best
        }

        val items = mutableListOf<ExtremeItem>()
        fun addNumeric(key: String, label: String, row: Row?, raw: (Row) -> Double, digits: Int, unit: String) {
            if (row == null) return
            val v = Math.round(raw(row) * 10) / 10.0
            items.add(
                ExtremeItem(
                    key = key, label = label, numericValue = v, digits = digits, unit = unit,
                    tripId = row.tripId, date = row.date, start = row.startHm, end = row.endHm,
                    from = row.from, to = row.to
                )
            )
        }
        fun addText(key: String, label: String, row: Row?, text: String) {
            if (row == null) return
            items.add(
                ExtremeItem(
                    key = key, label = label, textValue = text, unit = "",
                    tripId = row.tripId, date = row.date, start = row.startHm, end = row.endHm,
                    from = row.from, to = row.to
                )
            )
        }

        addNumeric("longest", "单次最远", extreme(byMileage, { it.mileage / 1000.0 }), { it.mileage / 1000.0 }, 1, "km")
        addNumeric("shortest", "单次最近", extreme(byMileage, { it.mileage / 1000.0 }, false), { it.mileage / 1000.0 }, 1, "km")
        addNumeric("longestTime", "单次最久", extreme(byDuration, { it.duration / 60000.0 }), { it.duration / 60000.0 }, 0, "分钟")
        addNumeric("shortestTime", "单次最短", extreme(byDuration, { it.duration / 60000.0 }, false), { it.duration / 60000.0 }, 0, "分钟")
        addText("earliestStart", "最早出发", extremeStr(rows, { it.startHms }, false), extremeStr(rows, { it.startHms }, false)?.startHm ?: "")
        addText("latestStart", "最晚出发", extremeStr(rows, { it.startHms }), extremeStr(rows, { it.startHms })?.startHm ?: "")
        addText("earliestEnd", "最早抵达", extremeStr(rows, { it.endHms }, false), extremeStr(rows, { it.endHms }, false)?.endHm ?: "")
        addText("latestEnd", "最晚抵达", extremeStr(rows, { it.endHms }), extremeStr(rows, { it.endHms })?.endHm ?: "")
        addNumeric("topSpeed", "最高速度", extreme(maxPool, { it.maxSpeed }), { it.maxSpeed }, 0, "km/h")
        addNumeric("fastestAvg", "最快均速", extreme(byAvg, { it.avgSpeed }), { it.avgSpeed }, 1, "km/h")
        addNumeric("slowestAvg", "最慢均速", extreme(byAvg, { it.avgSpeed }, false), { it.avgSpeed }, 1, "km/h")

        return ExtremeResult(total = rows.size, speedMinKm = 10.0, items = items)
    }
}
