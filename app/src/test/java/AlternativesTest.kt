package com.safestep.routes

import org.junit.Assert.*
import org.junit.Test

class AlternativesTest {
    private val a=Point(39.9,41.24)
    private val b=Point(39.91,41.24)
    private val c=Point(39.905,41.245)
    private val g=Network(listOf(Street("ab",a,b,.95),Street("ac",a,c,.1),Street("cb",c,b,.1)))
    @Test fun rejectsLongDetours() {
        val r=g.options(a,b,4.0)!!
        assertTrue(r.same)
        assertTrue(r.explanation.contains("sınır"))
    }
    @Test fun scenariosIsolated() {
        val scores=Scenario.entries.map { mode ->
            val graph=g.simulated(a,b,mode)!!
            assertEquals(mode==Scenario.REPORT,graph.streets.any { it.reported })
            graph.streets.first().risk
        }
        assertTrue(scores.distinct().size>=5)
        assertFalse(g.streets.first().reported)
        assertEquals(.95,g.streets.first().risk!!,.001)
    }
    @Test fun noInventedRoute() {
        val r=Network(g.streets.take(1)).options(a,b,4.0)!!
        assertTrue(r.same)
        assertTrue(r.explanation.contains("bulunamadı"))
    }
}
