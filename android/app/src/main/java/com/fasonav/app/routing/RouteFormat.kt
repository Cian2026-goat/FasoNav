package com.fasonav.app.routing

import java.util.Locale

/** Human-readable distances and durations (never "0 min" for a short trip). */
object RouteFormat {

    fun duration(seconds: Double): String {
        val total = Math.round(seconds.coerceAtLeast(0.0))
        if (total < 60) return "$total s"
        val minutes = (total + 30) / 60
        return if (minutes < 60) {
            "$minutes min"
        } else {
            "${minutes / 60} h ${"%02d".format(Locale.US, minutes % 60)} min"
        }
    }

    fun distance(meters: Double): String {
        val m = meters.coerceAtLeast(0.0)
        return if (m < 1000) "${Math.round(m)} m" else "%.2f km".format(Locale.US, m / 1000)
    }
}
