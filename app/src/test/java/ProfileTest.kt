package com.safestep.routes

import org.junit.Test
import org.junit.Assert.*

class ProfileTest {
    private val a=Point(39.9,41.24)
    private val b=Point(39.901,41.24)
    private val c=Point(39.9005,41.241)
    private val direct=Street("ab",a,b,.9)
    private fun options(score:Double?)=Options(
        Path(listOf(a,b),listOf(direct)),
        Path(listOf(a,c,b),listOf(Street("ac",a,c,score),Street("cb",c,b,.1)))
    )
    @Test fun skipMissingRisk()=assertNull(options(null).comparison(75))
    @Test fun skipSamePath() {
        val path=options(.1).short
        assertNull(Options(path,path).comparison(75))
    }
    @Test fun comparePointsAndTime() {
        val text=options(.1).comparison(75)!!
        assertTrue(text.contains("80 puan daha düşük"))
        assertTrue(text.contains("1 dk daha uzun"))
    }
    @Test fun profileChangesTimeAndProgress() {
        val path=options(.1).short
        for(profile in WalkProfile.entries) {
            assertTrue(profile.sensitivity in 0..5)
            assertTrue(path.progress(a,5f,profile.speed).contains("${path.minutes(profile.speed)} dk"))
        }
        assertEquals(2,path.minutes(WalkProfile.STUDENT.speed))
        assertEquals(3,path.minutes(WalkProfile.LIMITED.speed))
    }
    @Test fun profileChangesRoute() {
        val g=Network(listOf(direct,Street("ac",a,c,.1),Street("cb",c,b,.1)))
        assertTrue(g.options(a,b,WalkProfile.STUDENT.sensitivity.toDouble())!!.same)
        assertFalse(g.options(a,b,WalkProfile.SENIOR.sensitivity.toDouble())!!.same)
    }
}
