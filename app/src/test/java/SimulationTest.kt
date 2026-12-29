package com.safestep.routes

import org.junit.Assert.*
import org.junit.Test

class SimulationTest {
    private val a=Point(39.9,41.24)
    private val b=Point(39.901,41.24)
    private val c=Point(39.9005,41.2405)
    private val graph=Network(listOf(Street("ab",a,b,null),Street("ac",a,c,.98),Street("cb",c,b,null)))
    @Test fun gpsAndAlternative() {
        val gps=Point(39.90001,41.24)
        val routes=graph.simulated(gps,b)!!.options(gps,b,2.0)!!
        assertEquals(90,routes.short.score())
        assertEquals(8,routes.balanced.score())
        assertNotNull(routes.short.ahead(gps,5f))
        assertNull(routes.balanced.ahead(gps,5f))
        assertNull(graph.streets.first().risk)
        assertEquals(.98,graph.streets[1].risk!!,.001)
    }
    @Test fun noFakeRoads()=assertNull(graph.simulated(a,Point(40.0,41.24)))
    @Test fun noAlternative() {
        val single=Network(listOf(Street("ab",a,b,null)))
        val simulated=single.simulated(a,b)!!
        assertTrue(simulated.options(a,b,5.0)!!.same)
        assertFalse(single.options(a,b,5.0)!!.hasRisk)
    }
    @Test fun fixedForReroute() {
        val frozen=graph.simulated(a,b)!!
        assertEquals(frozen.streets,graph.simulated(a,b)!!.streets)
        assertEquals(8,frozen.options(c,b,2.0)!!.short.score())
    }
}
