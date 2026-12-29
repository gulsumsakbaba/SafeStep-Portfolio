package com.safestep.routes

import org.junit.Assert.*
import org.junit.Test

class NetworkTest {
    val g = demo()
    fun route(s: Double) = g.route(demoStart,demoEnd,s)!!
    @Test fun shortest() = assertEquals("a",route(0.0).streets.first().id)
    @Test fun balanced() = assertEquals("c",route(1.0).streets.first().id)
    @Test fun careful() = assertEquals("e",route(5.0).streets.first().id)
    @Test fun reverse() = assertEquals(route(1.0).points.reversed(),g.route(demoEnd,demoStart,1.0)!!.points)
    @Test fun same() = assertEquals(0.0,g.route(demoStart,demoStart,0.0)!!.meters,0.0)
    @Test fun farAway() = assertNull(g.nearest(Point(0.0,0.0)))
    @Test fun noBridgeConnection() {
        val p=demoStart.copy(osmId=2)
        val q=demoEnd.copy(osmId=3)
        assertNull(Network(g.streets+Street("x",p,q,null)).route(demoStart,q,1.0))
    }
    @Test fun connectedMatch() {
        val x=demoStart.copy(lat=demoStart.lat+0.0001)
        val y=demoEnd.copy(lat=demoEnd.lat+0.0001)
        val net=Network(listOf(Street("1",demoStart,demoStart.copy(lat=39.92),null),Street("2",x,y,null)))
        assertEquals(x to y,net.match(demoStart,demoEnd))
        assertNull(net.match(demoStart,Point(0.0,0.0)))
    }
    @Test fun unknown() {
        val street=Street("x",demoStart,demoEnd,null)
        assertEquals(street.meters,Network(listOf(street)).route(demoStart,demoEnd,1.0)!!.exposure,0.0)
    }
    @Test(expected=IllegalArgumentException::class) fun range() { Street("x",demoStart,demoEnd,1.1) }
}

val demoStart = Point(39.9208,32.8520)
val demoEnd = Point(39.9208,32.8570)
fun demo(): Network {
    val m = Point(39.9208,32.8545)
    val n = Point(39.9222,32.8545)
    val s = Point(39.9186,32.8545)
    return Network(listOf(
        Street("a",demoStart,m,0.95), Street("b",m,demoEnd,0.75),
        Street("c",demoStart,n,0.25), Street("d",n,demoEnd,0.20),
        Street("e",demoStart,s,0.04), Street("f",s,demoEnd,0.03)
    ))
}


