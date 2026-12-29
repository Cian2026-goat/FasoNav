package com.fasonav.app.routing

import java.io.InputStream
import kotlin.math.cos

/** Area covered by a graph (south, west, north, east), in degrees. */
class GraphBounds(val south: Double, val west: Double, val north: Double, val east: Double) {

    fun contains(lat: Double, lon: Double): Boolean =
        lat in south..north && lon in west..east

    /** 0 when inside, otherwise the approximate distance in metres to the box. */
    fun distanceM(lat: Double, lon: Double): Double {
        val nearLat = lat.coerceIn(south, north)
        val nearLon = lon.coerceIn(west, east)
        return haversineM(lat, lon, nearLat, nearLon)
    }

    val areaDeg2: Double get() = (north - south) * (east - west) * cos(Math.toRadians((north + south) / 2))
}

/**
 * Chooses which offline graph to load for a position, reading only each file's header
 * (the bounding box sits at the start of the JSON), never the whole graph.
 */
object GraphCatalog {
    private val BBOX = Regex(
        "\"bbox\":\\[\\s*([-0-9.eE+]+)\\s*,\\s*([-0-9.eE+]+)\\s*,\\s*([-0-9.eE+]+)\\s*,\\s*([-0-9.eE+]+)\\s*]"
    )
    private const val HEADER_BYTES = 2048

    /** Reads the bounding box of a gzipped or plain graph; null when it has none. */
    fun peekBounds(input: InputStream): GraphBounds? {
        val stream = openMaybeGzip(input)
        val buffer = ByteArray(HEADER_BYTES)
        var read = 0
        while (read < HEADER_BYTES) {
            val n = stream.read(buffer, read, HEADER_BYTES - read)
            if (n < 0) break
            read += n
        }
        val head = String(buffer, 0, read, Charsets.UTF_8)
        val m = BBOX.find(head) ?: return null
        val v = m.groupValues.drop(1).map { it.toDouble() }
        return GraphBounds(v[0], v[1], v[2], v[3])
    }

    /**
     * The graph covering the position (smallest one if several), or the nearest within [maxDistM].
     * Returns null when no graph is close enough: the app must say so instead of guessing.
     */
    fun <T> pick(entries: List<Pair<T, GraphBounds>>, lat: Double, lon: Double, maxDistM: Double = 2000.0): T? {
        val inside = entries.filter { it.second.contains(lat, lon) }
        if (inside.isNotEmpty()) return inside.minBy { it.second.areaDeg2 }.first
        val near = entries.minByOrNull { it.second.distanceM(lat, lon) } ?: return null
        return if (near.second.distanceM(lat, lon) <= maxDistM) near.first else null
    }
}
