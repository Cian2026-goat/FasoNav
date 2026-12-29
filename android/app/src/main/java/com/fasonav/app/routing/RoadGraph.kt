package com.fasonav.app.routing

import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader

/**
 * Compact road graph produced by the Python pipeline (see docs/adr/0009).
 *
 * Nodes are junctions. Each edge goes from junction to junction, keeps its own
 * interior geometry and carries a travel time computed exactly like the Python
 * reference router, so both implementations return the same routes.
 */
class RoadGraph(
    val nodeLat: DoubleArray,
    val nodeLon: DoubleArray,
    val osmIds: LongArray,
    val edgeU: IntArray,
    val edgeV: IntArray,
    val edgeLengthM: DoubleArray,
    /** Interior points of each edge as flat lat,lon pairs (endpoints excluded). */
    val edgeGeometry: Array<DoubleArray>,
    /** Travel time of each edge in seconds (unpaved roads already penalised). */
    val edgeTimeS: DoubleArray,
    val edgeOneway: BooleanArray,
    /** south, west, north, east of the area the graph was cut to; null when unknown. */
    val bbox: DoubleArray? = null,
) {
    val nodeCount: Int get() = nodeLat.size
    val edgeCount: Int get() = edgeU.size

    /** CSR adjacency: arcs of node n are adjCode[adjStart[n] until adjStart[n + 1]]. */
    val adjStart: IntArray
    /** arc code = edgeIndex * 2 + (1 if the edge is travelled backwards). */
    val adjCode: IntArray

    init {
        val degree = IntArray(nodeCount + 1)
        for (e in 0 until edgeCount) {
            degree[edgeU[e]]++
            if (!edgeOneway[e]) degree[edgeV[e]]++
        }
        adjStart = IntArray(nodeCount + 1)
        for (n in 0 until nodeCount) adjStart[n + 1] = adjStart[n] + degree[n]
        val fill = adjStart.copyOf(nodeCount)
        adjCode = IntArray(adjStart[nodeCount])
        for (e in 0 until edgeCount) {
            adjCode[fill[edgeU[e]]++] = e * 2
            if (!edgeOneway[e]) adjCode[fill[edgeV[e]]++] = e * 2 + 1
        }
    }

    companion object {
        const val FORMAT_VERSION = 1
        private const val FLAG_ONEWAY = 1
        private const val UNPAVED_SPEED_FACTOR = 0.7

        // Must stay identical to UNPAVED_SURFACES in pipeline/src/fasonav_pipeline/osm_graph.py
        private val UNPAVED_SURFACES = setOf(
            "unpaved", "gravel", "fine_gravel", "dirt", "ground", "earth", "sand",
            "compacted", "mud", "grass", "laterite",
        )

        /** Reads a gzipped or plain JSON graph (detected automatically). */
        fun load(input: InputStream): RoadGraph {
            BufferedReader(InputStreamReader(openMaybeGzip(input), Charsets.UTF_8), 1 shl 16).use { reader ->
                @Suppress("UNCHECKED_CAST")
                return fromJson(MiniJson.parse(reader) as Map<String, Any?>)
            }
        }

        @Suppress("UNCHECKED_CAST")
        fun fromJson(root: Map<String, Any?>): RoadGraph {
            val version = (root["format_version"] as Double).toInt()
            require(version == FORMAT_VERSION) { "Unsupported graph format $version" }

            val classes = (root["classes"] as List<String>)
            val surfaces = (root["surfaces"] as List<String>)

            val nodes = root["nodes"] as List<List<Double>>
            val n = nodes.size
            val lat = DoubleArray(n) { nodes[it][0] }
            val lon = DoubleArray(n) { nodes[it][1] }
            val osm = (root["osm_ids"] as List<Double>).let { ids ->
                LongArray(ids.size) { ids[it].toLong() }
            }

            val edges = root["edges"] as List<List<Any?>>
            val m = edges.size
            val eu = IntArray(m)
            val ev = IntArray(m)
            val len = DoubleArray(m)
            val time = DoubleArray(m)
            val oneway = BooleanArray(m)
            val geo = Array(m) { DoubleArray(0) }
            for (i in 0 until m) {
                val e = edges[i]
                eu[i] = (e[0] as Double).toInt()
                ev[i] = (e[1] as Double).toInt()
                len[i] = e[2] as Double
                val speed = e[3] as Double
                val highway = classes[(e[4] as Double).toInt()]
                val flags = (e[5] as Double).toInt()
                val surface = (e[6] as Double).toInt().let { if (it >= 0) surfaces[it] else null }
                oneway[i] = flags and FLAG_ONEWAY != 0
                val unpaved = surface in UNPAVED_SURFACES || (highway == "track" && surface == null)
                val effective = speed * (if (unpaved) UNPAVED_SPEED_FACTOR else 1.0)
                time[i] = len[i] / (effective / 3.6)
                val flat = e[7] as List<Double>
                geo[i] = DoubleArray(flat.size) { flat[it] }
            }
            val box = (root["bbox"] as List<Double>?)?.let { b -> DoubleArray(b.size) { b[it] } }
            return RoadGraph(lat, lon, osm, eu, ev, len, geo, time, oneway, box)
        }
    }
}
