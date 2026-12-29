package com.safestep.routes

import com.safestep.app.Hazard
import com.safestep.app.RiskAtPoint
import com.safestep.app.Weather
import com.safestep.app.iceRisk
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class CommunityRiskTest {
    private val now = Instant.ofEpochSecond(100000)
    private val a = Point(39.9, 41.25)
    private val b = Point(39.9, 41.254)
    private val c = Point(39.901, 41.252)
    private val network = Network(listOf(
        Street("direct", a, b, null), Street("up", a, c, null), Street("down", c, b, null)
    ))
    private val hazard = Hazard("id", Point(39.9, 41.252).forForecast(), "Buz", now, false)
    private val weather = Weather(0.0, 0.0, 80, now)
    private val forecast = RiskAtPoint(a.forForecast(), weather, weather.iceRisk())

    @Test fun reportMidwayChangesBalancedRouteEvenWithoutWeather() {
        val graph = network.withCommunityRisk(null, listOf(hazard))
        val options = graph.options(a, b, 4.0)!!
        assertTrue(options.short.streets.single().reported)
        assertEquals(Band.HIGH, options.short.streets.single().band())
        assertEquals(listOf(a, c, b), options.balanced.points)
        assertTrue(graph.options(a, b, 0.0)!!.same)
        assertFalse(network.withCommunityRisk(null, emptyList()).options(a, b, 4.0)!!.hasRisk)
    }

    @Test fun weatherAndReportsDoNotAccumulate() {
        val edges = network.withCommunityRisk(forecast, listOf(hazard, hazard)).streets
        assertEquals(listOf(1.0, 0.5, 0.5), edges.map { it.risk })
        assertTrue(network.streets.all { it.risk == null })
    }

    @Test fun freshnessAndDistance() {
        assertTrue(hazard.active(now))
        assertFalse(hazard.active(now.minusSeconds(1)))
        assertFalse(hazard.active(now.plusSeconds(86400)))
        assertTrue(forecast.appliesTo(b, now))
        assertFalse(forecast.appliesTo(b, now.plusSeconds(3600)))
        assertFalse(forecast.appliesTo(b, now.minusSeconds(1)))
        assertFalse(forecast.appliesTo(Point(40.0, 41.25), now))
    }

    @Test fun baselinePreservesLocalDifferencesEvenWhenGpsIsOffRoute() {
        val raw = Network(network.streets.map { it.copy(risk = if (it.id == "direct") .55 else .02) })
        val cold = Weather(-6.0, 0.0, 70, now)
        val options = raw.withCommunityRisk(RiskAtPoint(a.forForecast(), cold, cold.iceRisk()), emptyList())
            .options(a, b, 2.0)!!
        assertEquals("Rota dışındasın", options.short.progress(Point(40.0, 41.0), 5f))
        assertEquals(82, options.short.score())
        assertEquals(61, options.balanced.score())
        assertEquals(listOf(a, c, b), options.balanced.points)
        assertTrue(options.balanced.meters > options.short.meters)
    }

    @Test fun roadTagsDifferentiateStreetsWithoutSensorReadings() {
        val json = org.json.JSONObject("""{"elements":[
            {"id":1,"nodes":[1,2],"tags":{"highway":"steps"},
             "geometry":[{"lat":39.9,"lon":41.25},{"lat":39.9,"lon":41.254}]},
            {"id":2,"nodes":[1,3,2],"tags":{"highway":"footway"},
             "geometry":[{"lat":39.9,"lon":41.25},{"lat":39.901,"lon":41.252},{"lat":39.9,"lon":41.254}]}
        ]}""")
        val raw = parseRoads(json, RiskSource { null }).scored(RiskFeed { emptyList() })
        assertFalse(raw.options(a,b,2.0)!!.hasRisk)
        val routes = raw.withCommunityRisk(forecast, emptyList()).options(a,b,2.0)!!
        assertEquals(Band.HIGH, routes.short.streets.single().band())
        assertTrue(routes.balanced.score()!! < routes.short.score()!!)
    }

    @Test fun reportRaisesRiskAndChangesRouteWithoutInventingAnAlternative() {
        assertTrue(network.withCommunityRisk(forecast, emptyList()).options(a,b,2.0)!!.same)
        val updated = network.withCommunityRisk(forecast, listOf(hazard))
        val routes = updated.options(a,b,2.0)!!
        assertEquals(100, routes.short.score())
        assertFalse(routes.same)
        assertTrue(Network(updated.streets.take(1)).options(a,b,2.0)!!.same)
    }

    @Test fun extremeWeatherKeepsLocalDifferencesInRoutingCost() {
        val raw = Network(network.streets.map { it.copy(risk = if (it.id == "direct") .9 else .01) })
        val snow = Weather(-6.0, 1.0, 95, now)
        val graph = raw.withCommunityRisk(RiskAtPoint(a.forForecast(), snow, snow.iceRisk()), emptyList())
        assertTrue(graph.streets.all { it.risk == 1.0 })
        assertEquals(listOf(a,c,b), graph.options(a,b,2.0)!!.balanced.points)
    }
}
