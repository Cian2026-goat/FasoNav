import io

import pytest

from fasonav_pipeline.osm_graph import (
    FLAG_ONEWAY,
    Graph,
    audit,
    build_graph,
    parse_maxspeed,
    parse_osm_xml,
)

# Layout (lat, lon), spacing 0.001 deg ~ 110 m:
#
#   5(12.301,-1.499)
#        |
#  1 --- 2 --- 3 --- 4        residential, two-way          (12.300)
#        |             |
#        6             7      6-2 secondary ; 4->7->8 residential ONE-WAY
#        |             |
#        12 --------- 8       track, gravel (8-12-6)        (12.298)
#
#  9 : footway from 1 (must be ignored)      10-11 : disconnected island
OSM = """<?xml version='1.0' encoding='UTF-8'?>
<osm version="0.6">
 <node id="1" lat="12.300" lon="-1.500"/>
 <node id="2" lat="12.300" lon="-1.499"/>
 <node id="3" lat="12.300" lon="-1.498"/>
 <node id="4" lat="12.300" lon="-1.497"/>
 <node id="5" lat="12.301" lon="-1.499"/>
 <node id="6" lat="12.299" lon="-1.499"/>
 <node id="7" lat="12.299" lon="-1.497"/>
 <node id="8" lat="12.298" lon="-1.497"/>
 <node id="9" lat="12.3005" lon="-1.500"/>
 <node id="10" lat="12.310" lon="-1.490"/>
 <node id="11" lat="12.310" lon="-1.489"/>
 <node id="12" lat="12.298" lon="-1.499"/>
 <way id="100"><nd ref="1"/><nd ref="2"/><nd ref="3"/><nd ref="4"/>
   <tag k="highway" v="residential"/></way>
 <way id="101"><nd ref="5"/><nd ref="2"/><nd ref="6"/>
   <tag k="highway" v="secondary"/><tag k="maxspeed" v="50"/></way>
 <way id="102"><nd ref="4"/><nd ref="7"/><nd ref="8"/>
   <tag k="highway" v="residential"/><tag k="oneway" v="yes"/></way>
 <way id="103"><nd ref="1"/><nd ref="9"/><tag k="highway" v="footway"/></way>
 <way id="104"><nd ref="10"/><nd ref="11"/><tag k="highway" v="residential"/></way>
 <way id="105"><nd ref="8"/><nd ref="12"/><nd ref="6"/>
   <tag k="highway" v="track"/><tag k="surface" v="gravel"/></way>
</osm>
"""


@pytest.fixture(scope="module")
def graph() -> Graph:
    nodes, ways = parse_osm_xml(io.BytesIO(OSM.encode()))
    return build_graph(nodes, ways)


def idx(g: Graph, osm_id: int) -> int:
    return g.osm_ids.index(osm_id)


def test_footway_is_not_drivable():
    _nodes, ways = parse_osm_xml(io.BytesIO(OSM.encode()))
    assert 103 not in {w.way_id for w in ways}
    assert len(ways) == 5


def test_junction_compression(graph):
    # junctions: 1,2,4,5,6,8,10,11 ; interior nodes 3, 7, 12 are folded into geometry
    assert sorted(graph.osm_ids) == [1, 2, 4, 5, 6, 8, 10, 11]
    assert len(graph.edges) == 7
    e_2_4 = next(e for e in graph.edges if {graph.osm_ids[e.u], graph.osm_ids[e.v]} == {2, 4})
    assert len(e_2_4.geometry) == 1  # node 3
    assert 200 < e_2_4.length_m < 230


def test_oneway_flag_and_direction(graph):
    e = next(e for e in graph.edges if e.flags & FLAG_ONEWAY)
    assert (graph.osm_ids[e.u], graph.osm_ids[e.v]) == (4, 8)


def test_route_follows_oneway_forward(graph):
    r = graph.route(idx(graph, 1), idx(graph, 8))
    assert r is not None
    assert r.osm_nodes == [1, 2, 4, 8]
    assert r.geometry[0] == (12.300, -1.500)
    assert r.geometry[-1] == (12.298, -1.497)


def test_route_avoids_oneway_backwards(graph):
    r = graph.route(idx(graph, 8), idx(graph, 1))
    assert r is not None
    assert 4 not in r.osm_nodes
    assert r.osm_nodes == [8, 6, 2, 1]


def test_unreachable_returns_none(graph):
    assert graph.route(idx(graph, 1), idx(graph, 10)) is None


def test_same_node_route(graph):
    r = graph.route(idx(graph, 2), idx(graph, 2))
    assert r.distance_m == 0 and r.duration_s == 0


def test_unpaved_track_is_slower(graph):
    track = next(e for e in graph.edges if e.highway == "track")
    assert track.effective_speed_kph == pytest.approx(track.speed_kph * 0.7)


def test_nearest_node(graph):
    assert graph.osm_ids[graph.nearest_node(12.3001, -1.4991)] == 2


def test_audit(graph):
    stats = audit(graph)
    assert stats["nodes"] == 8 and stats["edges"] == 7
    assert stats["components"] == 2  # main network + island 10-11
    assert stats["largest_component_node_share"] == 75.0  # 6 of 8 connected nodes
    assert stats["by_class"]["residential"]["edges"] == 4
    assert stats["pct_km_oneway"] > 0
    assert stats["pct_km_with_maxspeed_tag"] > 0


def test_save_load_roundtrip(graph, tmp_path):
    path = tmp_path / "g.graph.json.gz"
    graph.save(path)
    g2 = Graph.load(path)
    assert g2.osm_ids == graph.osm_ids
    r1 = graph.route(idx(graph, 1), idx(graph, 8))
    r2 = g2.route(idx(g2, 1), idx(g2, 8))
    assert r2.osm_nodes == r1.osm_nodes
    assert r2.distance_m == pytest.approx(r1.distance_m, abs=1.0)
    assert r2.geometry == [(round(a, 6), round(b, 6)) for a, b in r1.geometry]


def test_graph_file_is_deterministic(graph, tmp_path):
    a, b = tmp_path / "a.gz", tmp_path / "b.gz"
    graph.save(a)
    graph.save(b)
    assert a.read_bytes() == b.read_bytes()


@pytest.mark.parametrize(
    "value,expected",
    [("50", 50.0), ("50 km/h", 50.0), ("30 mph", pytest.approx(48.28, abs=0.01)),
     ("walk", None), (None, None), ("0", None), ("500", None)],
)
def test_parse_maxspeed(value, expected):
    assert parse_maxspeed(value) == expected


# ---------------------------------------------------------------------------
# Snapping to the road and point-to-point routing
# ---------------------------------------------------------------------------

def test_snap_projects_onto_the_road(graph):
    # 0.0004 deg north of the middle of edge 2-4 (lat 12.300, lon -1.499 .. -1.497)
    p = graph.snap(12.3004, -1.4985)
    assert p is not None
    assert {graph.osm_ids[graph.edges[p.edge].u], graph.osm_ids[graph.edges[p.edge].v]} == {2, 4}
    assert p.lat == pytest.approx(12.300, abs=1e-9)
    assert p.lon == pytest.approx(-1.4985, abs=1e-6)
    assert 40 < p.distance_m < 50  # 0.0004 deg ~ 44 m
    assert 0.0 < p.fraction < 1.0


def test_snap_at_a_junction_matches_the_node_route(graph):
    a = graph.snap(12.300, -1.500)       # node 1
    b = graph.snap(12.298, -1.497)       # node 8
    via_points = graph.route_points(a, b)
    via_nodes = graph.route(idx(graph, 1), idx(graph, 8))
    assert via_points.duration_s == pytest.approx(via_nodes.duration_s, abs=1e-6)
    assert via_points.distance_m == pytest.approx(via_nodes.distance_m, abs=0.2)


def test_route_between_points_in_the_middle_of_edges(graph):
    a = graph.snap(12.3002, -1.4995)     # on edge 1-2
    b = graph.snap(12.2995, -1.4970)     # on the one-way 4->8 edge
    r = graph.route_points(a, b)
    assert r is not None
    assert r.osm_nodes == [2, 4]
    assert r.geometry[0] == (a.lat, a.lon)
    assert r.geometry[-1] == (b.lat, b.lon)
    # shorter than the same trip measured between the two junctions only
    full = graph.route(idx(graph, 1), idx(graph, 8))
    assert r.distance_m < full.distance_m


def test_same_edge_direct_route(graph):
    a = graph.snap(12.3000, -1.4988)     # both points lie on edge 2-4
    b = graph.snap(12.3000, -1.4978)
    assert a.edge == b.edge
    r = graph.route_points(a, b)
    assert r.node_path == []
    assert 100 < r.distance_m < 130      # ~0.001 deg of longitude at 12.3 N is ~109 m


def test_one_way_edge_cannot_be_driven_backwards_between_points(graph):
    a = graph.snap(12.2985, -1.4970)     # lower on the one-way 4->8 edge
    b = graph.snap(12.2995, -1.4970)     # higher on the same edge
    r = graph.route_points(a, b)
    # Going directly against the one-way is forbidden: the route must go around (track + secondary)
    assert r is not None
    assert r.node_path != []
    assert r.duration_s > 60


def test_route_points_unreachable_island(graph):
    a = graph.snap(12.3000, -1.4995)
    b = graph.snap(12.3100, -1.4895)     # island 10-11
    assert graph.route_points(a, b) is None
