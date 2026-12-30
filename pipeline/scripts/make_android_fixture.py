"""Generate the Kotlin parity-test fixtures from the Python reference router.

Run from the `pipeline` folder:
    python scripts/make_android_fixture.py ../android/app/src/test/resources

Writes `mini.graph.json.gz` (the synthetic test network) and `mini.expected.json`
(every ordered pair of junctions with the route the Python router computes).
The Kotlin router must reproduce these routes exactly.
"""

from __future__ import annotations

import io
import json
import random
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))  # lets us import `tests`

from fasonav_pipeline.osm_graph import Graph, build_graph, parse_osm_xml
from tests.test_osm_graph import OSM


def snap_dict(sp) -> dict:
    return {"edge": sp.edge, "segment": sp.segment, "lat": sp.lat, "lon": sp.lon,
            "distance_m": sp.distance_m, "fraction": sp.fraction}


def point_cases(g: Graph) -> list[dict]:
    """Routes between arbitrary coordinates (snapped onto the road), seeded and reproducible."""
    rng = random.Random(42)

    def rand_point() -> tuple[float, float]:
        return (round(12.2975 + rng.random() * 0.0045, 6), round(-1.5010 + rng.random() * 0.0060, 6))

    pairs = [(rand_point(), rand_point()) for _ in range(120)]
    pairs += [  # hand-picked: same edge forward/backward, one-way edge, unreachable island
        ((12.3000, -1.4988), (12.3000, -1.4978)),
        ((12.3000, -1.4978), (12.3000, -1.4988)),
        ((12.2985, -1.4970), (12.2995, -1.4970)),
        ((12.2995, -1.4970), (12.2985, -1.4970)),
        ((12.3000, -1.4995), (12.3100, -1.4895)),
    ]
    cases = []
    for a, b in pairs:
        sa, sb = g.snap(*a), g.snap(*b)
        r = g.route_points(sa, sb)
        case = {"from": list(a), "to": list(b), "snap_from": snap_dict(sa),
                "snap_to": snap_dict(sb), "reachable": r is not None}
        if r is not None:
            case.update(distance_m=r.distance_m, duration_s=r.duration_s,
                        geometry=[round(x, 6) for p in r.geometry for x in p])
        cases.append(case)
    return cases


def main(out_dir: str) -> None:
    out = Path(out_dir)
    out.mkdir(parents=True, exist_ok=True)

    nodes, ways = parse_osm_xml(io.BytesIO(OSM.encode()))
    graph_path = out / "mini.graph.json.gz"
    build_graph(nodes, ways).save(graph_path)

    g = Graph.load(graph_path)  # expected values come from the file the app will read
    cases = []
    for a in range(len(g.nodes)):
        for b in range(len(g.nodes)):
            if a == b:
                continue
            r = g.route(a, b)
            case = {"from": g.osm_ids[a], "to": g.osm_ids[b], "reachable": r is not None}
            if r is not None:
                case.update(
                    distance_m=r.distance_m,
                    duration_s=r.duration_s,
                    osm_nodes=r.osm_nodes,
                    geometry=[round(x, 6) for p in r.geometry for x in p],
                )
            cases.append(case)

    nearest = []
    for lat, lon in [(12.3001, -1.4991), (12.2985, -1.4975), (12.3100, -1.4895)]:
        i = g.nearest_node(lat, lon)
        nearest.append({"lat": lat, "lon": lon, "osm_id": g.osm_ids[i]})

    (out / "mini.points.expected.json").write_text(
        json.dumps({"cases": point_cases(g)}, indent=1), encoding="utf-8"
    )
    (out / "mini.expected.json").write_text(
        json.dumps({"cases": cases, "nearest": nearest}, indent=1), encoding="utf-8"
    )
    print(f"{len(cases)} route cases written to {out}")


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else "../android/app/src/test/resources")
