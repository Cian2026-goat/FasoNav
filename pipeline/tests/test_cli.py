import json

from cryptography.hazmat.primitives import serialization

from fasonav_pipeline.cli import main
from fasonav_pipeline.package import verify_package
from tests.test_osm_graph import OSM  # type: ignore[import-not-found]


def test_cli_end_to_end(tmp_path, capsys):
    osm = tmp_path / "mini.osm"
    osm.write_text(OSM, encoding="utf-8")
    graph = tmp_path / "mini.graph.json.gz"

    assert main(["build-graph", "--osm", str(osm), "--out", str(graph)]) == 0
    assert graph.exists()

    report = tmp_path / "audit.md"
    assert main(["audit", "--graph", str(graph), "--name", "mini", "--out", str(report)]) == 0
    assert "Audit qualité OSM : mini" in report.read_text(encoding="utf-8")

    geo = tmp_path / "route.geojson"
    code = main(["route", "--graph", str(graph), "--from", "12.300", "-1.500",
                 "--to", "12.298", "-1.497", "--geojson", str(geo)])
    assert code == 0
    feature = json.loads(geo.read_text())
    assert feature["geometry"]["type"] == "LineString"

    keys = tmp_path / "keys"
    assert main(["keygen", "--out-dir", str(keys)]) == 0
    assert main(["keygen", "--out-dir", str(keys)]) == 1  # refuses to overwrite

    pkg = tmp_path / "mini.fnpkg"
    assert main(["package", "--graph", str(graph), "--key", str(keys / "private.pem"),
                 "--region", "TEST", "--ttl-hours", "8", "--out", str(pkg)]) == 0

    public = serialization.load_pem_public_key((keys / "public.pem").read_bytes())
    manifest, payload = verify_package(pkg.read_bytes(), public)
    assert manifest.region == "TEST"
    assert payload == graph.read_bytes()


def test_route_between_disconnected_points_fails(tmp_path):
    osm = tmp_path / "mini.osm"
    osm.write_text(OSM, encoding="utf-8")
    graph = tmp_path / "g.gz"
    main(["build-graph", "--osm", str(osm), "--out", str(graph)])
    assert main(["route", "--graph", str(graph), "--from", "12.300", "-1.500",
                 "--to", "12.310", "-1.490"]) == 1
