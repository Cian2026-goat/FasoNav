package com.fasonav.app.routing

import org.junit.Assert.assertEquals
import org.junit.Test

class RouteFormatTest {

    @Test
    fun shortTripsShowSecondsInsteadOfZeroMinutes() {
        assertEquals("0 s", RouteFormat.duration(0.2))
        assertEquals("45 s", RouteFormat.duration(45.0))
        assertEquals("1 min", RouteFormat.duration(59.6))
    }

    @Test
    fun minutesAndHours() {
        assertEquals("8 min", RouteFormat.duration(8 * 60.0 + 10))
        assertEquals("1 h 00 min", RouteFormat.duration(3599.9))
        assertEquals("1 h 05 min", RouteFormat.duration(65 * 60.0))
        assertEquals("2 h 30 min", RouteFormat.duration(150 * 60.0))
    }

    @Test
    fun distances() {
        assertEquals("63 m", RouteFormat.distance(62.8))
        assertEquals("3.75 km", RouteFormat.distance(3750.0))
        assertEquals("0 m", RouteFormat.distance(-5.0))
    }
}
