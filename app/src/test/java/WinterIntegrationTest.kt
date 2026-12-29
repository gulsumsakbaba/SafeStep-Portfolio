package com.safestep.routes

import com.safestep.app.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class WinterIntegrationTest {
    @Test fun locationAgeAndAccuracy() {
        assertTrue(usableFix(15000, 100f, false))
        assertFalse(usableFix(15001, 10f, false))
        assertTrue(usableFix(60000, 75f, true))
        assertFalse(usableFix(60001, 10f, true))
        assertFalse(usableFix(34000, 76f, true))
        assertFalse(usableFix(-1, 1f, false))
        assertFalse(usableFix(1, 0f, false))
    }
    @Test fun hourlyWindowAndNight() {
        val weather = parseWeather("""{"current":{"time":18000,"is_day":0,"temperature_2m":-1,
            "precipitation":0,"relative_humidity_2m":70},"hourly":{"time":[3600,7200,10800,14400,18000,21600],
            "temperature_2m":[8,2,1,0,10,14],"precipitation":[9,1,0,0,8,7]}}""")
        assertEquals(3,weather.past.size)
        assertEquals(1.0,weather.past.sumOf { it.precipitation },0.0)
        assertEquals(70,weather.iceRisk().score)
        assertEquals(65,weather.copy(night=false).iceRisk().score)
        assertEquals(50,weather.copy(past=emptyList()).iceRisk().score)
        assertEquals(0,weather.copy(celsius=8.0).iceRisk().score)
        assertEquals(100,weather.copy(celsius=-5.0,humidity=94,rainMm=1.0).iceRisk().score)
    }
    @Test fun roadMetadata() {
        fun detail(vararg pairs: Pair<String,String>) = roadDetails(JSONObject(mapOf(*pairs)))
        assertEquals(.5,detail("bridge" to "viaduct").factor,.001)
        assertEquals(.55,detail("highway" to "steps").factor,.001)
        assertEquals(.16,detail("incline" to "-8%").factor,.001)
        assertTrue(detail("incline" to "10°").factor > .3)
        assertTrue(detail("shade" to "yes").factor > detail("shade" to "no").factor)
        assertTrue(detail("highway" to "residential","sidewalk" to "no").factor >
            detail("highway" to "residential","sidewalk" to "both").factor)
        assertFalse(detail("incline" to "unknown").slopeKnown)
        assertFalse(detail("covered" to "yes").shadeKnown)
        assertTrue(detail("surface" to "metal").factor > detail("surface" to "asphalt").factor)
    }
}
