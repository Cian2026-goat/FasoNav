package com.fasonav.app.routing

import java.util.PriorityQueue
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class RouteResult(
    val distanceM: Double,
    val durationS: Double,
    val nodes: IntArray,
    val osmNodes: LongArray,
    /** Route polyline as flat lat,lon pairs, ready to draw. */
    val geometry: DoubleArray,
)

class NearestNode(val node: Int, val distanceM: Double)

fun haversineM(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val r = 6_371_000.0
    val p1 = Math.toRadians(lat1)
    val p2 = Math.toRadians(lat2)
    val dp = p2 - p1
    val dl = Math.toRadians(lon2 - lon1)
    val a = sin(dp / 2) * sin(dp / 2) + cos(p1) * cos(p2) * sin(dl / 2) * sin(dl / 2)
    return 2 * r * asin(sqrt(a))
}

/** A* on travel time, same cost model and heuristic as the Python reference router. */
class Router(private val graph: RoadGraph) {

    fun nearestNode(lat: Double, lon: Double): NearestNode {
        require(graph.nodeCount > 0) { "graph has no nodes" }
        var best = -1
        var bestD = Double.POSITIVE_INFINITY
        for (i in 0 until graph.nodeCount) {
            val d = haversineM(lat, lon, graph.nodeLat[i], graph.nodeLon[i])
            if (d < bestD) {
                bestD = d
                best = i
            }
        }
        return NearestNode(best, bestD)
    }

    /** Returns null when [dst] cannot be reached from [src]. */
    fun route(src: Int, dst: Int): RouteResult? {
        if (src == dst) {
            return RouteResult(
                0.0, 0.0, intArrayOf(src), longArrayOf(graph.osmIds[src]),
                doubleArrayOf(graph.nodeLat[src], graph.nodeLon[src]),
            )
        }
        val n = graph.nodeCount
        val dLat = graph.nodeLat[dst]
        val dLon = graph.nodeLon[dst]
        val maxMs = MAX_SPEED_KPH / 3.6

        fun h(node: Int): Double =
            haversineM(graph.nodeLat[node], graph.nodeLon[node], dLat, dLon) / maxMs

        val best = DoubleArray(n) { Double.POSITIVE_INFINITY }
        val parentNode = IntArray(n) { -1 }
        val parentArc = IntArray(n) { -1 }
        val closed = BooleanArray(n)
        val heap = PriorityQueue<Entry>(1024, compareBy<Entry> { it.f }.thenBy { it.g }.thenBy { it.node })

        best[src] = 0.0
        heap.add(Entry(h(src), 0.0, src))
        while (heap.isNotEmpty()) {
            val top = heap.poll() ?: break
            val g = top.g
            val u = top.node
            if (closed[u]) continue
            if (u == dst) return build(src, dst, parentNode, parentArc, g)
            closed[u] = true
            for (k in graph.adjStart[u] until graph.adjStart[u + 1]) {
                val code = graph.adjCode[k]
                val edge = code shr 1
                val reversed = code and 1 == 1
                val v = if (reversed) graph.edgeU[edge] else graph.edgeV[edge]
                if (closed[v]) continue
                val ng = g + graph.edgeTimeS[edge]
                if (ng < best[v]) {
                    best[v] = ng
                    parentNode[v] = u
                    parentArc[v] = code
                    heap.add(Entry(ng + h(v), ng, v))
                }
            }
        }
        return null
    }

    private fun build(
        src: Int, dst: Int, parentNode: IntArray, parentArc: IntArray, duration: Double,
    ): RouteResult {
        val arcs = ArrayList<Int>()
        val path = ArrayList<Int>()
        var cur = dst
        while (cur != src) {
            arcs.add(parentArc[cur])
            path.add(cur)
            cur = parentNode[cur]
        }
        path.add(src)
        arcs.reverse()
        path.reverse()

        val geometry = ArrayList<Double>()
        geometry.add(graph.nodeLat[src])
        geometry.add(graph.nodeLon[src])
        var distance = 0.0
        for ((i, code) in arcs.withIndex()) {
            val edge = code shr 1
            val reversed = code and 1 == 1
            distance += graph.edgeLengthM[edge]
            val inner = graph.edgeGeometry[edge]
            val pairs = inner.size / 2
            for (p in 0 until pairs) {
                val q = if (reversed) pairs - 1 - p else p
                geometry.add(inner[2 * q])
                geometry.add(inner[2 * q + 1])
            }
            val v = path[i + 1]
            geometry.add(graph.nodeLat[v])
            geometry.add(graph.nodeLon[v])
        }
        val nodes = path.toIntArray()
        return RouteResult(
            distance, duration, nodes,
            LongArray(nodes.size) { graph.osmIds[nodes[it]] },
            geometry.toDoubleArray(),
        )
    }

    private data class Entry(val f: Double, val g: Double, val node: Int)

    private companion object {
        const val MAX_SPEED_KPH = 110.0
    }
}
