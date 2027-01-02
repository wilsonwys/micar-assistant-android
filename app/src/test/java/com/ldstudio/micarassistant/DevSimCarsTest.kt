package com.ldstudio.micarassistant

import com.ldstudio.micarassistant.core.Sources
import com.ldstudio.micarassistant.domain.DataParsers
import com.ldstudio.micarassistant.domain.DevSimCars
import com.ldstudio.micarassistant.domain.StatusCalculator
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DevSimCarsTest {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    @Test
    fun simulatedCarsProduceParsableRecords() {
        val now = 1798895525000L
        for (car in DevSimCars.cars) {
            val records = DevSimCars.records(car, now)
            assertEquals(6, records.size)
            assertEquals(records.size, records.map { it.source }.distinct().size)

            val status = records.first { it.source == Sources.STATUS }
            val parsedStatus = StatusCalculator.parse(json.parseToJsonElement(status.rawJson).jsonObject)
            assertEquals(car.battery, parsedStatus.batteryLevel!!, 0.01)
            assertEquals(car.rangeKm, parsedStatus.remainingRange!!, 0.01)
            assertEquals(car.totalMileageKm, parsedStatus.totalMileage!!, 0.01)

            val detail = records.first { it.source == Sources.TRIP_DETAIL }
            val parsedDetail = DataParsers.parseTripDetail(json.parseToJsonElement(detail.rawJson).jsonObject)
            assertEquals("sim-trip-${car.index}-1", parsedDetail.tripId)
            assertEquals(car.tripKm, parsedDetail.km, 0.01)
            assertNotNull(parsedDetail.startTime)

            val month = records.first { it.source == Sources.MONTH_STATS }
            val parsedMonth = DataParsers.parseMonthStats(json.parseToJsonElement(month.rawJson).jsonObject)
            assertEquals(month.bizKey, parsedMonth.month)
            assertTrue(parsedMonth.monthMileage!! > 0.0)

            val charge = records.first { it.source == Sources.CHARGE_RECORD }
            val parsedCharge = DataParsers.parseChargeRecord(json.parseToJsonElement(charge.rawJson).jsonObject, charge.occurredOn)
            assertEquals(car.chargeKwh, parsedCharge.energy, 0.01)

            val vehicle = json.parseToJsonElement(DevSimCars.vehicleRawJson(car)).jsonObject
            assertEquals(car.name, vehicle["carName"].toString().trim('"'))
        }
    }

    @Test
    fun simVidPrefixIsRecognized() {
        assertTrue(DevSimCars.isSimVid(DevSimCars.vid(2)))
        assertTrue(DevSimCars.isSimVid(DevSimCars.vid(3)))
        assertEquals("sim-dev-car-2", DevSimCars.vid(2))
    }
}
