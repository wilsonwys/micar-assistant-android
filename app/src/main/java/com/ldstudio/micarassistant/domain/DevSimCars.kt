package com.ldstudio.micarassistant.domain

import com.ldstudio.micarassistant.core.Sources
import com.ldstudio.micarassistant.core.TimeUtil
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * 开发者调试用的模拟车辆数据：不依赖网络，直接写本地数据库，
 * 用于查看多车切换、总览大框切换按钮以及各页面按 vid 隔离的效果。
 */
object DevSimCars {
    const val VID_PREFIX = "sim-dev-"
    private val dayFmt = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.CHINA)
    private val dateTimeFmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.CHINA)

    data class SimCar(
        val index: Int,
        val vid: String,
        val name: String,
        val model: String,
        val plate: String,
        val battery: Double,
        val rangeKm: Double,
        val totalMileageKm: Double,
        val tripKm: Double,
        val tripDayOffset: Long,
        val chargeKwh: Double,
        val avgEnergy: Double,
        val bestEnergy: Double
    )

    data class DevRecord(
        val source: String,
        val bizKey: String,
        val occurredOn: String?,
        val rawJson: String
    )

    fun vid(index: Int): String = "${VID_PREFIX}car-$index"
    fun isSimVid(vid: String): Boolean = vid.startsWith(VID_PREFIX)

    val cars: List<SimCar> = listOf(
        SimCar(
            index = 2,
            vid = vid(2),
            name = "模拟车辆 2",
            model = "YU7 GT 模拟",
            plate = "沪A·SIM02",
            battery = 72.0,
            rangeKm = 462.0,
            totalMileageKm = 12860.0,
            tripKm = 28.6,
            tripDayOffset = 1,
            chargeKwh = 48.5,
            avgEnergy = 15.8,
            bestEnergy = 12.9
        ),
        SimCar(
            index = 3,
            vid = vid(3),
            name = "模拟车辆 3",
            model = "SU7 Max 模拟",
            plate = "沪A·SIM03",
            battery = 35.0,
            rangeKm = 218.0,
            totalMileageKm = 5420.0,
            tripKm = 15.4,
            tripDayOffset = 2,
            chargeKwh = 31.2,
            avgEnergy = 14.6,
            bestEnergy = 11.8
        )
    )

    fun byIndex(index: Int): SimCar? = cars.firstOrNull { it.index == index }

    fun vehicleRawJson(car: SimCar): String = buildJsonObject {
        put("carName", car.name)
        put("carModel", car.model)
        put("carPlate", car.plate)
        put("currentCar", false)
        put("defaultCarMark", false)
    }.toString()

    fun records(car: SimCar, now: Long): List<DevRecord> {
        val today = Instant.ofEpochMilli(now).atZone(TimeUtil.zone).toLocalDate()
        val tripDay = today.minusDays(car.tripDayOffset)
        val month = tripDay.format(dayFmt).take(7)
        val tripStart = tripDay.atTime(10 + (car.index - 2) * 3, 20)
        val tripEnd = tripStart.plusMinutes(36)
        val tripStartStr = tripStart.format(dateTimeFmt)
        val tripEndStr = tripEnd.format(dateTimeFmt)
        val dayStr = tripDay.format(dayFmt)
        val tripId = "sim-trip-${car.index}-1"
        val chargeStart = tripDay.minusDays(1).atTime(21, 10)
        val chargeId = "sim-charge-${car.index}-1"
        val mileageMeters = car.tripKm * 1000.0
        val durationMs = 36 * 60_000.0
        val cltc = car.rangeKm * 1.32

        fun iid(code: String, value: String) = buildJsonObject {
            put("iid", code)
            put("value", value)
            put("timestamp", now)
        }

        val status = buildJsonObject {
            put("iids", buildJsonArray {
                add(iid("4.4.1", car.battery.toInt().toString()))
                add(iid("4.4.3", car.rangeKm.toInt().toString()))
                add(iid("4.4.18", cltc.toInt().toString()))
                add(iid("13.2.1", car.totalMileageKm.toInt().toString()))
                add(iid("13.3.1", "0"))
                add(iid("13.6.1", "0"))
                add(iid("2.1.3", "2"))
                add(iid("2.7.1", "2"))
                add(iid("2.8.1", "2"))
                add(iid("8.1.1", "2"))
                add(iid("10.1.1", "0"))
                add(iid("7.1.1", "0"))
                add(iid("7.2.1", "22.5"))
                add(iid("7.2.3", "23.0"))
                add(iid("5.1.1", "0"))
                add(iid("5.2.1", "0"))
                add(iid("5.3.1", "0"))
                add(iid("5.4.1", "0"))
                add(iid("9.1.1", "250"))
                add(iid("9.2.1", "250"))
                add(iid("9.3.1", "250"))
                add(iid("9.4.1", "250"))
                add(iid("9.5.1", "0"))
            })
        }

        val dataPage = buildJsonObject {
            put("stat", buildJsonObject {
                put("totalMileage", car.totalMileageKm)
                put("carBindDays", 320)
            })
            put("energyStat", buildJsonObject {
                put("avyEnergyConsumption", car.avgEnergy)
                put("bestEnergyConsumption", car.bestEnergy)
                put("title", "近30天能耗")
                put("rank", "66%")
                put("province", "上海")
            })
            put("noaStat", buildJsonObject {
                put("adMileagePercent", "18%")
                put("adMileage", 238000)
            })
        }

        val monthStats = buildJsonObject {
            put("month", month)
            put("commonStats", buildJsonObject {
                put("monthMileage", car.tripKm * 3.2)
                put("availDays", 12)
            })
            put("energyStats", buildJsonObject {
                put("avgEnergyConsumption", car.avgEnergy)
                put("bestEnergyConsumption", car.bestEnergy)
                put("totalEnergyConsumption", car.tripKm * 3.2 * car.avgEnergy / 100.0)
                put("drivingEnergyPercent", 72.0)
                put("tempCtrlEnergyPercent", 15.0)
                put("deviceEnergyPercent", 8.0)
                put("otherEnergyPercent", 5.0)
            })
            put("dayStats", buildJsonObject {
                put("maxTripMileage", mileageMeters)
                put("maxTripDuration", durationMs)
            })
            put("noaStats", buildJsonObject {
                put("adMileage", mileageMeters * 0.18)
            })
        }

        val tripList = buildJsonObject {
            put("dayStr", dayStr)
            put("carTripList", buildJsonArray {
                add(buildJsonObject {
                    put("tripId", tripId)
                    put("tripStartTime", tripStartStr)
                    put("tripEndTime", tripEndStr)
                    put("drivingMileage", mileageMeters)
                    put("drivingDuration", durationMs)
                    put("startLocation", "模拟起点")
                    put("endLocation", "模拟终点")
                    put("avgSpeed", car.tripKm / 0.6)
                    put("maxSpeed", 78.0 + car.index)
                })
            })
        }

        val tripDetail = buildJsonObject {
            put("tripId", tripId)
            put("tripStartTime", tripStartStr)
            put("tripEndTime", tripEndStr)
            put("tripStartLocation", "模拟起点")
            put("tripEndLocation", "模拟终点")
            put("drivingMileage", mileageMeters)
            put("drivingDuration", durationMs)
            put("avgSpeed", car.tripKm / 0.6)
            put("maxSpeed", 78.0 + car.index)
            put("tripEnergyConsumption", car.avgEnergy)
            put("noaMileage", mileageMeters * 0.18)
            put("drivingPerformance", buildJsonArray {
                add(buildJsonObject {
                    put("item", "平稳驾驶")
                    put("score", "92")
                })
            })
            put("energyPerformance", buildJsonArray {
                add(buildJsonObject {
                    put("item", "能耗表现")
                    put("score", "88")
                })
            })
        }

        val chargeRecord = buildJsonObject {
            put("chargeId", chargeId)
            put("startTime", chargeStart.format(dateTimeFmt))
            put("energy", car.chargeKwh)
            put("type", "DC")
            put("duration", 1800)
            put("batteryEnergy", car.chargeKwh * 0.92)
        }

        return listOf(
            DevRecord(Sources.STATUS, "latest", null, status.toString()),
            DevRecord(Sources.DATA_PAGE, "summary", null, dataPage.toString()),
            DevRecord(Sources.MONTH_STATS, month, "$month-01", monthStats.toString()),
            DevRecord(Sources.TRIP_LIST, dayStr.replace("-", ""), dayStr, tripList.toString()),
            DevRecord(Sources.TRIP_DETAIL, tripId, dayStr, tripDetail.toString()),
            DevRecord(Sources.CHARGE_RECORD, chargeId, chargeStart.format(dayFmt), chargeRecord.toString())
        )
    }
}
