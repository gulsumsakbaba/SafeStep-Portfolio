package com.safestep.routes

import java.time.LocalTime
import org.junit.Assert.*
import org.junit.Test

class JourneyTest {
    val points=(0..4).map { Point(39.9+it*.001,41.24) }
    val path=Path(points,points.zipWithNext().mapIndexed { i,(a,b) ->
        Street("edge$i",a,b,listOf(.1,.35,.70,null)[i])
    })
    @Test fun splitByLength() {
        val sums=path.breakdown()
        assertEquals(path.meters,sums.values.sum(),.001)
        Band.entries.forEach { assertEquals(111.2,sums.getValue(it),.1) }
        val uneven=Path(listOf(points[0],points[1],points[4]),listOf(path.streets[0],Street("long",points[1],points[4],null)))
        assertEquals(.75,uneven.breakdown().getValue(Band.UNKNOWN)/uneven.meters,.001)
    }
    @Test fun coldWeather() {
        assertEquals(4f,sensitivity(0f,true))
        assertEquals(5f,sensitivity(5f,true))
        assertEquals(1f,sensitivity(1f,false))
        assertTrue(path.minutes(WalkProfile.STANDARD.pace(true))>path.minutes(75))
    }
    @Test fun lesson()=assertEquals(LocalTime.of(9,43),departure(LocalTime.of(10,0),12,5))
    @Test fun midnight()=assertEquals(LocalTime.of(23,47),departure(LocalTime.of(0,10),23,0))
    @Test fun warnOnlyAhead() {
        assertNull(path.ahead(points[0],4f))
        val near=Point(39.9016,41.24)
        assertEquals(44,path.ahead(near,4f)!!.distance)
        assertNull(path.ahead(near,50f))
        assertNull(path.ahead(points.last(),3f))
        assertEquals(0,path.ahead(points[2],3f)!!.distance)
    }
    @Test fun sameZone() {
        val icy=path.copy(streets=path.streets.map {it.copy(risk=.9)})
        assertEquals(icy.ahead(points[0],5f)!!.zone,icy.ahead(points[2],5f)!!.zone)
    }
    @Test fun noFalseArrival() {
        val w=WalkSession(0,false)
        assertFalse(w.update(points.last(),5f,path))
        assertFalse(w.update(points[0],40f,path))
        assertEquals(0.0,w.meters,0.0)
    }
    @Test fun finishOnce() {
        val w=WalkSession(0,true)
        assertFalse(w.update(Point(39.9036,41.24),5f,path))
        assertTrue(w.update(points.last(),5f,path))
        assertFalse(w.update(points.last(),5f,path))
    }
    @Test fun categories() {
        assertTrue(campusGroups.size>=8)
        assertTrue(campusGroups.values.all { it.isNotEmpty() })
    }
    @Test fun mapLink()=assertEquals("https://www.google.com/maps/search/?api=1&query=39.9,41.24",mapsLink(points[0]))
}
