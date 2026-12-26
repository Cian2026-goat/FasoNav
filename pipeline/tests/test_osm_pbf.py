import io

import pytest

osmium = pytest.importorskip("osmium")

from fasonav_pipeline.cli import main
from fasonav_pipeline.osm_graph import build_graph_from_osm, parse_osm_xml
from tests.test_osm_graph import OSM


def write_pbf(path):
    """Convert the synthetic XML test network into a real .pbf file."""
    import osmium.osm.mutable as mut

    nodes, ways = parse_osm_xml(io.BytesIO(OSM.encode()))
    with osmium.SimpleWriter(str(path)) as w:
        for nid, (lat, lon) in sorted(nodes.items()):
            w.add_node(mut.Node(id=nid, location=(lon, lat)))
        for way in ways:
            w.add_way(mut.Way(id=way.way_id, nodes=way.refs, tags=way.tags))


def test_pbf_graph_matches_xml_graph(tmp_path):
    pbf = tmp_path / "mini.osm.pbf"
    write_pbf(pbf)
    xml = tmp_path / "mini.osm"
    xml.write_text(OSM, encoding="utf-8")
    g_pbf = build_graph_from_osm(pbf)
    g_xml = build_graph_from_osm(xml)
    assert sorted(g_pbf.osm_ids) == sorted(g_xml.osm_ids)
    assert len(g_pbf.edges) == len(g_xml.edges) == 7


def test_pbf_bbox_keeps_only_roads_touching_the_box(tmp_path):
    pbf = tmp_path / "mini.osm.pbf"
    write_pbf(pbf)
    # box around the main network only: the island (nodes 10-11, lat 12.31) is excluded
    g = build_graph_from_osm(pbf, bbox=(12.297, -1.501, 12.302, -1.496))
    assert 10 not in g.osm_ids and 11 not in g.osm_ids
    assert len(g.edges) == 6


def test_cli_builds_from_pbf(tmp_path):
    pbf = tmp_path / "mini.osm.pbf"
    write_pbf(pbf)
    out = tmp_path / "g.gz"
    assert main(["build-graph", "--osm", str(pbf), "--out", str(out)]) == 0
    assert out.exists()
