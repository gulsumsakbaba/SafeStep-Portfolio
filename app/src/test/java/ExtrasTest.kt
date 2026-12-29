package com.safestep.routes

import org.junit.Assert.*
import org.junit.Test

class ExtrasTest {
    val a=Point(39.9,41.24)
    val b=Point(39.901,41.24)
    val c=Point(39.9005,41.241)
    val net=Network(listOf(Street("ab",a,b,.1),Street("cb",c,b,.2)))
    val path=net.route(a,b,0.0)!!
    @Test fun turkish()=assertEquals("Mühendislik Fakültesi",searchPlaces(campus,"muhendislik fak").single().first)
    @Test fun dotted()=assertEquals("Öğrenci İşleri",searchPlaces(campus,"OGRENCI ISLERI").single().first)
    @Test fun emptyResult()=assertTrue(searchPlaces(campus,"XYZ123").isEmpty())
    @Test fun university()=assertEquals(8,searchPlaces(campus,"ataturk universitesi").size)
    @Test fun history() {
        var list=emptyList<Place>()
        (campus+places).forEach { list=rememberPlace(list,it) }
        assertEquals(10,list.size)
        val p=list.last()
        list=rememberPlace(list,p)
        assertEquals(p,list.first())
        assertEquals(10,list.distinct().size)
    }
    @Test fun twoFixes() {
        val guard=DeviationGuard()
        assertFalse(guard.check(path,c,4f,1000))
        assertTrue(guard.check(path,c,5f,4000))
        assertEquals(listOf(c,b),net.options(c,b,2.0)!!.balanced.points)
        assertFalse(guard.check(path,c,4f,7000))
        assertFalse(guard.check(path,c,4f,10000))
    }
    @Test fun jitter() {
        val guard=DeviationGuard()
        assertFalse(guard.check(path,c,5f,0))
        assertFalse(guard.check(path,c,30f,1000))
        assertFalse(guard.check(path,c,5f,2000))
        assertFalse(guard.check(path,a,4f,4000))
        assertFalse(guard.check(path,c,5f,6000))
    }
    @Test fun disconnected()=assertNull(net.options(Point(39.905,41.24),b,0.0))
}
