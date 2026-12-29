package com.safestep.routes

import org.junit.Assert.*
import org.junit.Test

class WalkTest {
    val a=Point(39.905,41.27)
    val b=Point(39.906,41.27)
    val path=Path(listOf(a,b),listOf(Street("walk",a,b,null)))
    @Test fun halfway() = assertEquals("Kalan 55 m · 1 dk",path.progress(Point(39.9055,41.27),3f))
    @Test fun arrival() = assertEquals("Hedefe yaklaştın",path.progress(b,5f))
    @Test fun outside() = assertEquals("Rota dışındasın",path.progress(Point(39.91,41.27),5f))
    @Test fun uncertain() = assertEquals("GPS doğruluğu düşük",path.progress(a,75f))
}
