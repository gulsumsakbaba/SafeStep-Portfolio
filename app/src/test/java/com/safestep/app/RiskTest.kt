package com.safestep.app

import org.json.JSONException
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class RiskTest {
    private fun risk(temp: Double, mm: Double = 0.0, humidity: Int = 50) =
        Weather(temp, mm, humidity, Instant.EPOCH).iceRisk()

    @Test fun dryColdAndThresholds() {
        assertEquals(60, risk(-2.0).score)
        assertEquals(50, risk(0.0).score)
        assertEquals(Level.MEDIUM, risk(2.0).level)
        assertEquals(Level.LOW, risk(2.01).level)
        assertEquals(Level.MEDIUM, IceRisk(69, emptyList()).level)
        assertEquals(Level.HIGH, IceRisk(70, emptyList()).level)
    }

    @Test fun moistureExplainsTheScore() {
        assertEquals(50, risk(0.0, 0.0, 84).score)
        assertEquals(65, risk(0.0, 0.0, 85).score)
        assertEquals(75, risk(0.0, 0.1, 84).score)
        val icy = risk(-3.0, 1.0, 95)
        assertEquals(100, icy.score)
        assertEquals(Level.HIGH, icy.level)
        assertEquals(listOf("Sıcaklık +60", "Yağış +25", "Nem +15"), icy.reasons)
    }

    @Test fun warmRainIsLowRisk() {
        assertEquals(55, risk(4.0, 1.0, 100).score)
        assertEquals(0, risk(4.1, 1.0, 100).score)
    }

    @Test fun readsOpenMeteoCurrent() {
        val json = """{"current":{"time":1700000000,"temperature_2m":-1.5,
            "relative_humidity_2m":90,"precipitation":0.2}}"""
        assertEquals(Weather(-1.5, 0.2, 90, Instant.ofEpochSecond(1700000000)), parseWeather(json))
    }

    @Test fun missingWeatherDoesNotMeanSafe() {
        assertThrows(JSONException::class.java) { parseWeather("""{"current":{}}""") }
        assertThrows(IllegalArgumentException::class.java) { risk(0.0, -1.0) }
        assertThrows(IllegalArgumentException::class.java) { risk(0.0, 0.0, 101) }
    }

    @Test fun rejectsInvalidPoints() {
        Point(-90.0, 180.0)
        assertThrows(IllegalArgumentException::class.java) { Point(Double.NaN, 0.0) }
        assertThrows(IllegalArgumentException::class.java) { Point(0.0, -181.0) }
    }

    @Test fun validatesReportText() {
        assertEquals("Buz", reportText(" Buz "))
        assertEquals(200, reportText("a".repeat(200)).length)
        assertThrows(IllegalArgumentException::class.java) { reportText("  ") }
        assertThrows(IllegalArgumentException::class.java) { reportText("a".repeat(201)) }
    }
}
