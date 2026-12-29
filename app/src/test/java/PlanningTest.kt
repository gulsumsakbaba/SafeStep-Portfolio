package com.safestep.routes

import org.junit.Assert.*
import org.junit.Test

class PlanningTest {
    private val graph=demo()
    private fun risk(vararg rows: Reading)=graph.withReadings(rows.toList(),100).streets.first().risk
    @Test fun latestValid() = assertEquals(.2,risk(Reading("a",.2,90,120),Reading("a",.9,80,120))!!,.0001)
    @Test fun expired() = assertNull(risk(Reading("a",.1,50,100)))
    @Test fun future() = assertNull(risk(Reading("a",.1,101,150)))
    @Test fun invalid() = assertNull(risk(Reading("a",Double.NaN,10,110)))
    @Test fun differentSegment() = assertNull(risk(Reading("b",.1,10,110)))
    @Test fun samePoint() = assertNull(graph.options(demoStart,demoStart,2.0))
    @Test fun noScores() {
        val options=graph.withReadings(emptyList(),100).options(demoStart,demoEnd,4.0)!!
        assertFalse(options.hasRisk)
        assertTrue(options.same)
    }
    @Test fun personalized() {
        val options=graph.options(demoStart,demoEnd,4.0)!!
        assertTrue(options.balanced.meters>options.short.meters)
        assertTrue(options.balanced.exposure<options.short.exposure)
    }
}
