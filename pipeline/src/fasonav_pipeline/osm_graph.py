"""OpenStreetMap -> compact road graph (see docs/adr/0009).

Pipeline step 1: turn an OSM XML extract into a small routing graph that the
Android client can load and search without any network.

- Only drivable `highway` ways are kept.
- Ways are split at junctions; every edge goes from junction to junction and
  carries its own geometry, length, speed and surface.
- A reference router (A*) lives here too. It validates the graph, produces
  benchmark baselines and mirrors what the Kotlin router must return.
"""

from __future__ import annotations

import gzip
import heapq
import json
import math
import xml.etree.ElementTree as ET
from collections import Counter
from dataclasses import dataclass
from pathlib import Path
from typing import IO

FORMAT_VERSION = 1

# Free-flow speeds (km/h) used when a way has no usable `maxspeed` tag.
DEFAULT_SPEED_KPH: dict[str, float] = {
    "motorway": 110, "motorway_link": 60,
    "trunk": 90, "trunk_link": 50,
    "primary": 60, "primary_link": 40,
    "secondary": 50, "secondary_link": 35,
    "tertiary": 40, "tertiary_link": 30,
    "unclassified": 35, "residential": 30,
    "living_street": 15, "service": 15,
    "track": 20, "road": 30,
}
DRIVABLE = frozenset(DEFAULT_SPEED_KPH)

UNPAVED_SURFACES = frozenset({
    "unpaved", "gravel", "fine_gravel", "dirt", "ground", "earth", "sand",
    "compacted", "mud", "grass", "laterite",
})
UNPAVED_SPEED_FACTOR = 0.7
MAX_SPEED_KPH = 110.0  # upper bound used by the A* heuristic
EARTH_RADIUS_M = 6_371_000.0

FLAG_ONEWAY = 1
FLAG_MAXSPEED_TAGGED = 2


def haversine_m(lat1: float, lon1: float, lat2: float, lon2: float) -> float:
    r = EARTH_RADIUS_M
    p1, p2 = math.radians(lat1), math.radians(lat2)
    dp = p2 - p1
    dl = math.radians(lon2 - lon1)
    a = math.sin(dp / 2) ** 2 + math.cos(p1) * math.cos(p2) * math.sin(dl / 2) ** 2
    return 2 * r * math.asin(math.sqrt(a))


def parse_maxspeed(value: str | None) -> float | None:
    """Parse an OSM maxspeed value to km/h; None when absent or not numeric."""
    if not value:
        return None
    s = value.strip().lower()
    factor = 1.0
    if s.endswith("mph"):
        s, factor = s[:-3], 1.609344
    elif s.endswith("km/h"):
        s = s[:-4]
    try:
        kph = float(s.strip()) * factor
    except ValueError:
        return None
    return kph if 5 <= kph <= 200 else None


@dataclass
class Way:
    way_id: int
    refs: list[int]
    tags: dict[str, str]


@dataclass
class Edge:
    u: int
    v: int
    length_m: float
    speed_kph: float
    highway: str
    surface: str | None
    flags: int
    geometry: list[tuple[float, float]]  # interior points only (u and v excluded)

    @property
    def oneway(self) -> bool:
        return bool(self.flags & FLAG_ONEWAY)

    @property
    def maxspeed_tagged(self) -> bool:
        return bool(self.flags & FLAG_MAXSPEED_TAGGED)

    @property
    def effective_speed_kph(self) -> float:
        unpaved = self.surface in UNPAVED_SURFACES or (
            self.highway == "track" and self.surface is None
        )
        return self.speed_kph * (UNPAVED_SPEED_FACTOR if unpaved else 1.0)

    @property
    def travel_time_s(self) -> float:
        return self.length_m / (self.effective_speed_kph / 3.6)


@dataclass
class RouteResult:
    distance_m: float
    duration_s: float
    node_path: list[int]
    osm_nodes: list[int]
    geometry: list[tuple[float, float]]


@dataclass
class SnapPoint:
    """A position projected onto the road network (on an edge, not only on a junction)."""

    edge: int
    segment: int  # index of the polyline segment the point lies on
    lat: float
    lon: float
    distance_m: float  # how far the requested position was from the road
    fraction: float  # 0 at the edge's first junction, 1 at its last


class Graph:
    def __init__(
        self,
        nodes: list[tuple[float, float]],
        osm_ids: list[int],
        edges: list[Edge],
        bbox: tuple[float, float, float, float] | None = None,
    ) -> None:
        self.nodes = nodes
        self.osm_ids = osm_ids
        self.edges = edges
        self.bbox = bbox
        self._adj: list[list[tuple[int, int, bool]]] | None = None

    # -- adjacency ---------------------------------------------------------
    @property
    def adjacency(self) -> list[list[tuple[int, int, bool]]]:
        """adj[u] = [(v, edge_index, reversed)]; one-way edges only go forward."""
        if self._adj is None:
            adj: list[list[tuple[int, int, bool]]] = [[] for _ in self.nodes]
            for i, e in enumerate(self.edges):
                adj[e.u].append((e.v, i, False))
                if not e.oneway:
                    adj[e.v].append((e.u, i, True))
            self._adj = adj
        return self._adj

    # -- queries -----------------------------------------------------------
    def nearest_node(self, lat: float, lon: float) -> int:
        best, best_d = -1, float("inf")
        for i, (la, lo) in enumerate(self.nodes):
            d = haversine_m(lat, lon, la, lo)
            if d < best_d:
                best, best_d = i, d
        if best < 0:
            raise ValueError("graph has no nodes")
        return best

    def route(self, src: int, dst: int) -> RouteResult | None:
        """A* on travel time. Returns None when dst is unreachable from src."""
        if src == dst:
            lat, lon = self.nodes[src]
            return RouteResult(0.0, 0.0, [src], [self.osm_ids[src]], [(lat, lon)])
        dlat, dlon = self.nodes[dst]
        max_ms = MAX_SPEED_KPH / 3.6

        def h(n: int) -> float:
            la, lo = self.nodes[n]
            return haversine_m(la, lo, dlat, dlon) / max_ms

        best = {src: 0.0}
        parent: dict[int, tuple[int, int, bool]] = {}
        heap = [(h(src), 0.0, src)]
        closed: set[int] = set()
        while heap:
            _, g, u = heapq.heappop(heap)
            if u in closed:
                continue
            if u == dst:
                return self._build_route(src, dst, parent, g)
            closed.add(u)
            for v, ei, rev in self.adjacency[u]:
                if v in closed:
                    continue
                ng = g + self.edges[ei].travel_time_s
                if ng < best.get(v, float("inf")):
                    best[v] = ng
                    parent[v] = (u, ei, rev)
                    heapq.heappush(heap, (ng + h(v), ng, v))
        return None

    # -- snapping and point-to-point routing ----------------------------------
    def _edge_points(self, ei: int) -> list[tuple[float, float]]:
        e = self.edges[ei]
        return [self.nodes[e.u], *e.geometry, self.nodes[e.v]]

    def snap(self, lat: float, lon: float) -> SnapPoint | None:
        """Nearest point on any road (planar approximation around the query point)."""
        k = EARTH_RADIUS_M * math.pi / 180.0
        cos_lat = math.cos(math.radians(lat))
        best: tuple[float, int, int, float] | None = None
        for ei in range(len(self.edges)):
            pts = self._edge_points(ei)
            for i in range(len(pts) - 1):
                alat, alon = pts[i]
                blat, blon = pts[i + 1]
                ax = (alon - lon) * cos_lat * k
                ay = (alat - lat) * k
                bx = (blon - lon) * cos_lat * k
                by = (blat - lat) * k
                dx, dy = bx - ax, by - ay
                dd = dx * dx + dy * dy
                t = 0.0 if dd == 0.0 else min(1.0, max(0.0, -(ax * dx + ay * dy) / dd))
                cx, cy = ax + t * dx, ay + t * dy
                d2 = cx * cx + cy * cy
                if best is None or d2 < best[0]:
                    best = (d2, ei, i, t)
        if best is None:
            return None
        d2, ei, seg, t = best
        pts = self._edge_points(ei)
        lens = [haversine_m(*pts[i], *pts[i + 1]) for i in range(len(pts) - 1)]
        total = sum(lens)
        along = sum(lens[:seg]) + t * lens[seg]
        alat, alon = pts[seg]
        blat, blon = pts[seg + 1]
        return SnapPoint(
            ei, seg, alat + t * (blat - alat), alon + t * (blon - alon),
            math.sqrt(d2), along / total if total > 0 else 0.0,
        )

    def route_points(self, src: SnapPoint, dst: SnapPoint) -> RouteResult | None:
        """Route between two snapped points, splitting their edges where they lie."""
        e1, e2 = self.edges[src.edge], self.edges[dst.edge]
        t1, t2 = e1.travel_time_s, e2.travel_time_s
        pts1, pts2 = self._edge_points(src.edge), self._edge_points(dst.edge)
        p_src, p_dst = (src.lat, src.lon), (dst.lat, dst.lon)

        # Both points on the same edge: moving along it directly may be the best option.
        direct: tuple[float, float, list[tuple[float, float]]] | None = None
        if src.edge == dst.edge:
            if dst.fraction >= src.fraction:
                geom = [p_src, *pts1[src.segment + 1 : dst.segment + 1], p_dst]
                direct = ((dst.fraction - src.fraction) * t1,
                          (dst.fraction - src.fraction) * e1.length_m, geom)
            elif not e1.oneway:
                geom = [p_src, *reversed(pts1[dst.segment + 1 : src.segment + 1]), p_dst]
                direct = ((src.fraction - dst.fraction) * t1,
                          (src.fraction - dst.fraction) * e1.length_m, geom)

        # Where we can leave the source edge: node -> (cost, length, geometry up to that node)
        starts: dict[int, tuple[float, float, list[tuple[float, float]]]] = {}

        def offer(table: dict, node: int, cost: float, length: float, geom: list) -> None:
            if node not in table or cost < table[node][0]:
                table[node] = (cost, length, geom)

        offer(starts, e1.v, (1 - src.fraction) * t1, (1 - src.fraction) * e1.length_m,
              [p_src, *pts1[src.segment + 1 :]])
        if not e1.oneway:
            offer(starts, e1.u, src.fraction * t1, src.fraction * e1.length_m,
                  [p_src, *reversed(pts1[: src.segment + 1])])

        # Where we can join the destination edge: node -> (cost, length, geometry node -> point)
        ends: dict[int, tuple[float, float, list[tuple[float, float]]]] = {}
        offer(ends, e2.u, dst.fraction * t2, dst.fraction * e2.length_m,
              [*pts2[: dst.segment + 1], p_dst])
        if not e2.oneway:
            offer(ends, e2.v, (1 - dst.fraction) * t2, (1 - dst.fraction) * e2.length_m,
                  [*reversed(pts2[dst.segment + 1 :]), p_dst])

        max_ms = MAX_SPEED_KPH / 3.6

        def h(n: int) -> float:
            la, lo = self.nodes[n]
            return haversine_m(la, lo, dst.lat, dst.lon) / max_ms

        best = {n: c[0] for n, c in starts.items()}
        parent: dict[int, tuple[int, int, bool]] = {}
        heap = [(c[0] + h(n), c[0], n) for n, c in starts.items()]
        heapq.heapify(heap)
        closed: set[int] = set()
        best_total = float("inf")
        best_end = -1
        while heap:
            f, g, u = heapq.heappop(heap)
            if u in closed:
                continue
            if f >= best_total:
                break
            closed.add(u)
            if u in ends and g + ends[u][0] < best_total:
                best_total, best_end = g + ends[u][0], u
            for v, ei, rev in self.adjacency[u]:
                if v in closed:
                    continue
                ng = g + self.edges[ei].travel_time_s
                if ng < best.get(v, float("inf")):
                    best[v] = ng
                    parent[v] = (u, ei, rev)
                    heapq.heappush(heap, (ng + h(v), ng, v))

        if direct is not None and (best_end < 0 or direct[0] <= best_total):
            return RouteResult(direct[1], direct[0], [], [], direct[2])
        if best_end < 0:
            return None

        steps: list[tuple[int, int, bool]] = []
        n = best_end
        while n in parent:
            u, ei, rev = parent[n]
            steps.append((n, ei, rev))
            n = u
        steps.reverse()
        root = n
        _, start_len, start_geom = starts[root]
        _, end_len, end_geom = ends[best_end]
        geometry = list(start_geom)
        path = [root]
        dist = start_len
        for v, ei, rev in steps:
            e = self.edges[ei]
            dist += e.length_m
            geometry.extend(reversed(e.geometry) if rev else e.geometry)
            geometry.append(self.nodes[v])
            path.append(v)
        geometry.extend(end_geom[1:])
        dist += end_len
        return RouteResult(dist, best_total, path, [self.osm_ids[x] for x in path], geometry)

    def _build_route(
        self, src: int, dst: int, parent: dict[int, tuple[int, int, bool]], duration: float
    ) -> RouteResult:
        steps: list[tuple[int, int, bool]] = []
        n = dst
        while n != src:
            u, ei, rev = parent[n]
            steps.append((n, ei, rev))
            n = u
        steps.reverse()
        path = [src]
        geometry = [self.nodes[src]]
        dist = 0.0
        for v, ei, rev in steps:
            e = self.edges[ei]
            dist += e.length_m
            inner = list(reversed(e.geometry)) if rev else e.geometry
            geometry.extend(inner)
            geometry.append(self.nodes[v])
            path.append(v)
        return RouteResult(dist, duration, path, [self.osm_ids[n] for n in path], geometry)

    # -- serialisation -----------------------------------------------------
    def to_dict(self) -> dict:
        classes = sorted({e.highway for e in self.edges})
        surfaces = sorted({e.surface for e in self.edges if e.surface})
        ci = {c: i for i, c in enumerate(classes)}
        si = {s: i for i, s in enumerate(surfaces)}
        edges = []
        for e in self.edges:
            flat = [round(x, 6) for p in e.geometry for x in p]
            edges.append([
                e.u, e.v, round(e.length_m, 1), round(e.speed_kph, 1),
                ci[e.highway], e.flags, si[e.surface] if e.surface else -1, flat,
            ])
        return {
            "format_version": FORMAT_VERSION,
            "bbox": list(self.bbox) if self.bbox else None,
            "classes": classes,
            "surfaces": surfaces,
            "nodes": [[round(a, 6), round(b, 6)] for a, b in self.nodes],
            "osm_ids": self.osm_ids,
            "edges": edges,
        }

    @classmethod
    def from_dict(cls, data: dict) -> Graph:
        if data.get("format_version") != FORMAT_VERSION:
            raise ValueError(f"unsupported graph format {data.get('format_version')}")
        classes, surfaces = data["classes"], data["surfaces"]
        edges = []
        for u, v, length, speed, c, flags, s, flat in data["edges"]:
            geom = [(flat[i], flat[i + 1]) for i in range(0, len(flat), 2)]
            edges.append(Edge(u, v, length, speed, classes[c], surfaces[s] if s >= 0 else None,
                              flags, geom))
        bbox = tuple(data["bbox"]) if data.get("bbox") else None
        return cls([tuple(n) for n in data["nodes"]], data["osm_ids"], edges, bbox)

    def save(self, path: str | Path) -> int:
        """Write a gzipped JSON graph; returns the file size in bytes."""
        p = Path(path)
        p.parent.mkdir(parents=True, exist_ok=True)
        raw = json.dumps(self.to_dict(), separators=(",", ":")).encode()
        p.write_bytes(gzip.compress(raw, mtime=0))
        return p.stat().st_size

    @classmethod
    def load(cls, path: str | Path) -> Graph:
        return cls.from_dict(json.loads(gzip.decompress(Path(path).read_bytes())))


# ---------------------------------------------------------------------------
# OSM parsing and graph building
# ---------------------------------------------------------------------------

def parse_osm_xml(source: str | Path | IO[bytes]) -> tuple[dict[int, tuple[float, float]], list[Way]]:
    """Stream-parse an OSM XML file; returns (node coordinates, drivable ways)."""
    nodes: dict[int, tuple[float, float]] = {}
    ways: list[Way] = []
    for _, elem in ET.iterparse(source, events=("end",)):
        if elem.tag == "node":
            nodes[int(elem.get("id"))] = (float(elem.get("lat")), float(elem.get("lon")))
            elem.clear()
        elif elem.tag == "way":
            tags = {t.get("k"): t.get("v") for t in elem.findall("tag")}
            if tags.get("highway") in DRIVABLE:
                refs = [int(nd.get("ref")) for nd in elem.findall("nd")]
                ways.append(Way(int(elem.get("id")), refs, tags))
            elem.clear()
    return nodes, ways


def _is_accessible(tags: dict[str, str]) -> bool:
    if tags.get("area") == "yes":
        return False
    if tags.get("motor_vehicle") in ("no", "private"):
        return False
    if tags.get("access") in ("no", "private"):
        return tags.get("motor_vehicle") in ("yes", "designated", "permissive")
    return True


def _oneway_direction(tags: dict[str, str]) -> int:
    """+1 forward only, -1 reverse only, 0 bidirectional."""
    v = tags.get("oneway")
    if v in ("yes", "true", "1"):
        return 1
    if v == "-1":
        return -1
    if v in ("no", "false", "0"):
        return 0
    if tags.get("junction") == "roundabout" or tags.get("highway") in ("motorway", "motorway_link"):
        return 1
    return 0


def build_graph(
    nodes: dict[int, tuple[float, float]],
    ways: list[Way],
    bbox: tuple[float, float, float, float] | None = None,
) -> Graph:
    usable: list[tuple[Way, list[int]]] = []
    for w in ways:
        if not _is_accessible(w.tags):
            continue
        refs = [r for r in w.refs if r in nodes]
        if len(refs) >= 2:
            usable.append((w, refs))

    usage: Counter[int] = Counter()
    for _, refs in usable:
        usage.update(refs)
    junctions = {n for n, c in usage.items() if c >= 2}
    for _, refs in usable:
        junctions.add(refs[0])
        junctions.add(refs[-1])

    index: dict[int, int] = {}
    osm_ids: list[int] = []
    coords: list[tuple[float, float]] = []

    def idx(osm_id: int) -> int:
        if osm_id not in index:
            index[osm_id] = len(osm_ids)
            osm_ids.append(osm_id)
            coords.append(nodes[osm_id])
        return index[osm_id]

    edges: list[Edge] = []
    for way, refs in usable:
        tags = way.tags
        highway = tags["highway"]
        tagged = parse_maxspeed(tags.get("maxspeed"))
        speed = tagged if tagged is not None else DEFAULT_SPEED_KPH[highway]
        surface = tags.get("surface")
        direction = _oneway_direction(tags)
        base_flags = FLAG_MAXSPEED_TAGGED if tagged is not None else 0

        seg = [refs[0]]
        for r in refs[1:]:
            seg.append(r)
            if r not in junctions:
                continue
            pts = [nodes[x] for x in seg]
            length = sum(haversine_m(*pts[i], *pts[i + 1]) for i in range(len(pts) - 1))
            a, b = seg[0], seg[-1]
            inner = pts[1:-1]
            flags = base_flags
            if direction == 1:
                edges.append(Edge(idx(a), idx(b), length, speed, highway, surface,
                                  flags | FLAG_ONEWAY, inner))
            elif direction == -1:
                edges.append(Edge(idx(b), idx(a), length, speed, highway, surface,
                                  flags | FLAG_ONEWAY, list(reversed(inner))))
            else:
                edges.append(Edge(idx(a), idx(b), length, speed, highway, surface, flags, inner))
            seg = [r]
    return Graph(coords, osm_ids, edges, bbox)


def build_graph_from_osm(
    path: str | Path, bbox: tuple[float, float, float, float] | None = None
) -> Graph:
    """Build a graph from OSM XML (.osm) or a Geofabrik extract (.pbf, needs `osmium`)."""
    if str(path).lower().endswith(".pbf"):
        from .osm_pbf import read_pbf

        nodes, ways = read_pbf(path, bbox)
    else:
        nodes, ways = parse_osm_xml(str(path))
    return build_graph(nodes, ways, bbox)


# ---------------------------------------------------------------------------
# Data-quality audit
# ---------------------------------------------------------------------------

def audit(graph: Graph) -> dict:
    """Summary statistics used for the OSM quality audit (docs/audit)."""
    n = len(graph.nodes)
    parent = list(range(n))

    def find(x: int) -> int:
        while parent[x] != x:
            parent[x] = parent[parent[x]]
            x = parent[x]
        return x

    degree = [0] * n
    for e in graph.edges:
        degree[e.u] += 1
        degree[e.v] += 1
        parent[find(e.u)] = find(e.v)

    total_km = sum(e.length_m for e in graph.edges) / 1000
    by_class: dict[str, dict[str, float]] = {}
    surf_km = speed_km = oneway_km = 0.0
    unpaved_km = 0.0
    for e in graph.edges:
        km = e.length_m / 1000
        c = by_class.setdefault(e.highway, {"edges": 0, "km": 0.0})
        c["edges"] += 1
        c["km"] += km
        if e.surface:
            surf_km += km
            if e.surface in UNPAVED_SURFACES:
                unpaved_km += km
        if e.maxspeed_tagged:
            speed_km += km
        if e.oneway:
            oneway_km += km

    comp_nodes: Counter[int] = Counter(find(i) for i in range(n) if degree[i] > 0)
    comp_km: Counter[int] = Counter()
    for e in graph.edges:
        comp_km[find(e.u)] += e.length_m / 1000
    largest_nodes = max(comp_nodes.values(), default=0)
    largest_km = max(comp_km.values(), default=0.0)
    connected_nodes = sum(comp_nodes.values())

    def pct(x: float) -> float:
        return round(100 * x / total_km, 1) if total_km else 0.0

    return {
        "nodes": n,
        "edges": len(graph.edges),
        "total_km": round(total_km, 1),
        "by_class": {k: {"edges": int(v["edges"]), "km": round(v["km"], 1)}
                     for k, v in sorted(by_class.items(), key=lambda kv: -kv[1]["km"])},
        "pct_km_with_surface_tag": pct(surf_km),
        "pct_km_unpaved_explicit": pct(unpaved_km),
        "pct_km_with_maxspeed_tag": pct(speed_km),
        "pct_km_oneway": pct(oneway_km),
        "components": len(comp_nodes),
        "largest_component_node_share": round(100 * largest_nodes / connected_nodes, 1)
        if connected_nodes else 0.0,
        "largest_component_km_share": round(100 * largest_km / total_km, 1) if total_km else 0.0,
        "dead_end_nodes": sum(1 for d in degree if d == 1),
    }


def audit_markdown(stats: dict, name: str) -> str:
    lines = [
        f"# Audit qualité OSM : {name}",
        "",
        "Rapport généré par `fasonav audit`. Les pourcentages sont calculés sur la longueur de route.",
        "",
        "| Indicateur | Valeur |",
        "|---|---|",
        f"| Nœuds (jonctions) | {stats['nodes']} |",
        f"| Tronçons | {stats['edges']} |",
        f"| Longueur totale | {stats['total_km']} km |",
        f"| Longueur avec tag `surface` | {stats['pct_km_with_surface_tag']} % |",
        f"| Longueur explicitement non revêtue | {stats['pct_km_unpaved_explicit']} % |",
        f"| Longueur avec tag `maxspeed` | {stats['pct_km_with_maxspeed_tag']} % |",
        f"| Longueur à sens unique | {stats['pct_km_oneway']} % |",
        f"| Composantes connexes | {stats['components']} |",
        f"| Plus grande composante (nœuds) | {stats['largest_component_node_share']} % |",
        f"| Plus grande composante (longueur) | {stats['largest_component_km_share']} % |",
        f"| Culs-de-sac (degré 1) | {stats['dead_end_nodes']} |",
        "",
        "## Répartition par classe de route",
        "",
        "| Classe | Tronçons | Longueur (km) |",
        "|---|---|---|",
    ]
    for cls_name, v in stats["by_class"].items():
        lines.append(f"| {cls_name} | {v['edges']} | {v['km']} |")
    lines += [
        "",
        "## Lecture",
        "",
        "- Une plus grande composante bien inférieure à 100 % signale des routes déconnectées",
        "  (données manquantes) : l'itinéraire peut échouer entre deux points pourtant reliés.",
        "- Un faible taux de `surface` ou `maxspeed` limite la précision des temps de trajet.",
        "- À compléter avec les corrections apportées dans OpenStreetMap (avant/après).",
        "",
    ]
    return "\n".join(lines)
