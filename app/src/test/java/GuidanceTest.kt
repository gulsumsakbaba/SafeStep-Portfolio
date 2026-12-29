package com.safestep.routes

import org.junit.Assert.*
import org.junit.Test

class GuidanceTest {
    private val a=Point(39.9,41.24)
    private val b=Point(39.901,41.24)
    private val c=Point(39.902,41.24)
    private val path=Path(listOf(a,b,c),listOf(Street("ab",a,b,.1),Street("bc",b,c,.9)))

    @Test fun distantWarningVisibleButSilent() {
        val state=path.guidance(a,6f)
        assertEquals(112,state.next!!.distance)
        assertNull(state.alert)
        assertTrue(state.hint.contains("50 m"))
    }
    @Test fun weakFix() {
        assertTrue(path.guidance(b,26f).hint.contains("GPS"))
        assertNull(path.ahead(b,26f))
        assertNotNull(path.ahead(b,25f))
    }
    @Test fun awayFromPath() {
        val info=path.guidance(b.copy(lon=41.2404),5f)
        assertTrue(info.hint.contains("30 m"))
        assertNull(info.alert)
    }
    @Test fun unknownIsNotSafe() {
        val unknown=path.copy(streets=path.streets.map { it.copy(risk=null) })
        assertTrue(unknown.guidance(a,3f).hint.contains("eksik"))
    }
}
