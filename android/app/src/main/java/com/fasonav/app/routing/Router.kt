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

/** A position projected onto a road (on an edge, not only on a junction). */
class SnapPoint(
    val edge: Int,
    /** Index of the polyline segment the point lies on. */
    val segment: Int,
    val lat: Double,
    val lon: Double,
    /** How far the requested position was from the road, in metres. */
    val distanceM: Double,
    /** 0 at the edge's first junction, 1 at its last. */
    val fraction: Double,
)

private const val EARTH_RADIUS_M = 6_371_000.0

fun haversineM(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val r = EARTH_RADIUS_M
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

    // ---- snapping and point-to-point routing (mirrors Graph.snap / Graph.route_points) ----

    /** Nearest point on any road (planar approximation around the query point). */
    fun snap(lat: Double, lon: Double): SnapPoint? {
        if (graph.edgeCount == 0) return null
        val k = EARTH_RADIUS_M * Math.PI / 180.0
        val cosLat = cos(Math.toRadians(lat))
        var bestD2 = Double.POSITIVE_INFINITY
        var bestEdge = -1
        var bestSeg = 0
        var bestT = 0.0
        for (e in 0 until graph.edgeCount) {
            val geo = graph.edgeGeometry[e]
            val n = geo.size / 2
            var aLat = graph.nodeLat[graph.edgeU[e]]
            var aLon = graph.nodeLon[graph.edgeU[e]]
            for (i in 0..n) {
                val bLat: Double
                val bLon: Double
                if (i < n) {
                    bLat = geo[2 * i]
                    bLon = geo[2 * i + 1]
                } else {
                    bLat = graph.nodeLat[graph.edgeV[e]]
                    bLon = graph.nodeLon[graph.edgeV[e]]
                }
                val ax = (aLon - lon) * cosLat * k
                val ay = (aLat - lat) * k
                val bx = (bLon - lon) * cosLat * k
                val by = (bLat - lat) * k
                val dx = bx - ax
                val dy = by - ay
                val dd = dx * dx + dy * dy
                val t = if (dd == 0.0) 0.0 else (-(ax * dx + ay * dy) / dd).coerceIn(0.0, 1.0)
                val cx = ax + t * dx
                val cy = ay + t * dy
                val d2 = cx * cx + cy * cy
                if (d2 < bestD2) {
                    bestD2 = d2
                    bestEdge = e
                    bestSeg = i
                    bestT = t
                }
                aLat = bLat
                aLon = bLon
            }
        }
        val pts = edgePoints(bestEdge)
        val segments = pts.size / 2 - 1
        val lens = DoubleArray(segments) {
            haversineM(pts[2 * it], pts[2 * it + 1], pts[2 * it + 2], pts[2 * it + 3])
        }
        var total = 0.0
        for (l in lens) total += l
        var along = 0.0
        for (i in 0 until bestSeg) along += lens[i]
        along += bestT * lens[bestSeg]
        val aLat = pts[2 * bestSeg]
        val aLon = pts[2 * bestSeg + 1]
        val bLat = pts[2 * bestSeg + 2]
        val bLon = pts[2 * bestSeg + 3]
        return SnapPoint(
            bestEdge, bestSeg,
            aLat + bestT * (bLat - aLat), aLon + bestT * (bLon - aLon),
            sqrt(bestD2), if (total > 0) along / total else 0.0,
        )
    }

    /** Route between two snapped points, splitting their edges where they lie. */
    fun routeBetween(src: SnapPoint, dst: SnapPoint): RouteResult? {
        val e1 = src.edge
        val e2 = dst.edge
        val t1 = graph.edgeTimeS[e1]
        val t2 = graph.edgeTimeS[e2]
        val len1 = graph.edgeLengthM[e1]
        val len2 = graph.edgeLengthM[e2]
        val pts1 = edgePoints(e1)
        val pts2 = edgePoints(e2)
        val m1 = pts1.size / 2
        val m2 = pts2.size / 2

        // Same edge: moving along it directly may be the best option.
        var directCost = Double.NaN
        var directLen = 0.0
        var directGeom: DoubleArray? = null
        if (e1 == e2) {
            if (dst.fraction >= src.fraction) {
                directCost = (dst.fraction - src.fraction) * t1
                directLen = (dst.fraction - src.fraction) * len1
                directGeom = polyline(src.lat, src.lon, pts1, src.segment + 1, dst.segment, false, dst.lat, dst.lon)
            } else if (!graph.edgeOneway[e1]) {
                directCost = (src.fraction - dst.fraction) * t1
                directLen = (src.fraction - dst.fraction) * len1
                directGeom = polyline(src.lat, src.lon, pts1, src.segment, dst.segment + 1, true, dst.lat, dst.lon)
            }
        }

        // Where the route can leave the source edge, and where it can join the destination edge.
        val starts = LinkedHashMap<Int, Option>()
        offer(starts, Option(
            graph.edgeV[e1], (1 - src.fraction) * t1, (1 - src.fraction) * len1,
            polyline(src.lat, src.lon, pts1, src.segment + 1, m1 - 1, false, null, null),
        ))
        if (!graph.edgeOneway[e1]) {
            offer(starts, Option(
                graph.edgeU[e1], src.fraction * t1, src.fraction * len1,
                polyline(src.lat, src.lon, pts1, src.segment, 0, true, null, null),
            ))
        }
        val ends = LinkedHashMap<Int, Option>()
        offer(ends, Option(
            graph.edgeU[e2], dst.fraction * t2, dst.fraction * len2,
            polyline(null, null, pts2, 0, dst.segment, false, dst.lat, dst.lon),
        ))
        if (!graph.edgeOneway[e2]) {
            offer(ends, Option(
                graph.edgeV[e2], (1 - dst.fraction) * t2, (1 - dst.fraction) * len2,
                polyline(null, null, pts2, m2 - 1, dst.segment + 1, true, dst.lat, dst.lon),
            ))
        }

        val n = graph.nodeCount
        val maxMs = MAX_SPEED_KPH / 3.6
        fun h(node: Int): Double =
            haversineM(graph.nodeLat[node], graph.nodeLon[node], dst.lat, dst.lon) / maxMs

        val best = DoubleArray(n) { Double.POSITIVE_INFINITY }
        val parentNode = IntArray(n) { -1 }
        val parentArc = IntArray(n) { -1 }
        val closed = BooleanArray(n)
        val heap = PriorityQueue<Entry>(1024, compareBy<Entry> { it.f }.thenBy { it.g }.thenBy { it.node })
        for ((node, o) in starts) {
            best[node] = o.cost
            heap.add(Entry(o.cost + h(node), o.cost, node))
        }
        var bestTotal = Double.POSITIVE_INFINITY
        var bestEnd = -1
        while (heap.isNotEmpty()) {
            val top = heap.poll() ?: break
            if (closed[top.node]) continue
            if (top.f >= bestTotal) break
            val u = top.node
            closed[u] = true
            val end = ends[u]
            if (end != null && top.g + end.cost < bestTotal) {
                bestTotal = top.g + end.cost
                bestEnd = u
            }
            for (a in graph.adjStart[u] until graph.adjStart[u + 1]) {
                val code = graph.adjCode[a]
                val edge = code shr 1
                val reversed = code and 1 == 1
                val v = if (reversed) graph.edgeU[edge] else graph.edgeV[edge]
                if (closed[v]) continue
                val ng = top.g + graph.edgeTimeS[edge]
                if (ng < best[v]) {
                    best[v] = ng
                    parentNode[v] = u
                    parentArc[v] = code
                    heap.add(Entry(ng + h(v), ng, v))
                }
            }
        }

        if (directGeom != null && (bestEnd < 0 || directCost <= bestTotal)) {
            return RouteResult(directLen, directCost, IntArray(0), LongArray(0), directGeom)
        }
        if (bestEnd < 0) return null

        val arcs = ArrayList<Int>()
        val path = ArrayList<Int>()
        var cur = bestEnd
        while (parentNode[cur] != -1) {
            arcs.add(parentArc[cur])
            path.add(cur)
            cur = parentNode[cur]
        }
        path.add(cur)
        arcs.reverse()
        path.reverse()
        val startOpt = starts.getValue(cur)
        val endOpt = ends.getValue(bestEnd)

        val geometry = ArrayList<Double>()
        for (x in startOpt.geometry) geometry.add(x)
        var distance = startOpt.length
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
        for (i in 2 until endOpt.geometry.size) geometry.add(endOpt.geometry[i])
        distance += endOpt.length
        val nodes = path.toIntArray()
        return RouteResult(
            distance, bestTotal, nodes,
            LongArray(nodes.size) { graph.osmIds[nodes[it]] },
            geometry.toDoubleArray(),
        )
    }

    private class Option(val node: Int, val cost: Double, val length: Double, val geometry: DoubleArray)

    private fun offer(table: MutableMap<Int, Option>, o: Option) {
        val cur = table[o.node]
        if (cur == null || o.cost < cur.cost) table[o.node] = o
    }

    /** All points of an edge as flat lat,lon pairs: first junction, interior points, last junction. */
    private fun edgePoints(e: Int): DoubleArray {
        val g = graph.edgeGeometry[e]
        val out = DoubleArray(g.size + 4)
        out[0] = graph.nodeLat[graph.edgeU[e]]
        out[1] = graph.nodeLon[graph.edgeU[e]]
        System.arraycopy(g, 0, out, 2, g.size)
        out[out.size - 2] = graph.nodeLat[graph.edgeV[e]]
        out[out.size - 1] = graph.nodeLon[graph.edgeV[e]]
        return out
    }

    /**
     * Builds [first point?] + points[from..to] (inclusive, walking backwards when [backwards]) + [last point?].
     * The range is empty when walking forwards with from > to, or backwards with from < to.
     */
    private fun polyline(
        firstLat: Double?, firstLon: Double?, pts: DoubleArray,
        from: Int, to: Int, backwards: Boolean, lastLat: Double?, lastLon: Double?,
    ): DoubleArray {
        val out = ArrayList<Double>()
        if (firstLat != null && firstLon != null) {
            out.add(firstLat)
            out.add(firstLon)
        }
        if (backwards) {
            var i = from
            while (i >= to) {
                out.add(pts[2 * i])
                out.add(pts[2 * i + 1])
                i--
            }
        } else {
            for (i in from..to) {
                out.add(pts[2 * i])
                out.add(pts[2 * i + 1])
            }
        }
        if (lastLat != null && lastLon != null) {
            out.add(lastLat)
            out.add(lastLon)
        }
        return out.toDoubleArray()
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
