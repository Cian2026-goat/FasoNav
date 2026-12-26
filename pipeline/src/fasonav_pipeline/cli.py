"""Command-line entry point: `fasonav <command>`.

fetch-osm    download an OSM extract for a bounding box from Overpass (needs internet)
fetch-geofabrik  download the whole Burkina Faso .pbf (plan B)
build-graph  OSM XML or .pbf -> compact routing graph (.graph.json.gz)
audit        data-quality report (Markdown)
route        reference route between two coordinates, optional GeoJSON output
keygen       create an Ed25519 signing key pair (private key stays local)
package      sign a graph into an expiring .fnpkg package
"""

from __future__ import annotations

import argparse
import json
import os
import sys
from datetime import datetime, timedelta, timezone
from pathlib import Path

from cryptography.hazmat.primitives import serialization
from cryptography.hazmat.primitives.asymmetric.ed25519 import Ed25519PrivateKey

from .osm_fetch import fetch_osm
from .osm_graph import Graph, audit, audit_markdown, build_graph_from_osm
from .osm_pbf import GEOFABRIK_BURKINA, download_file
from .package import build_package


def _cmd_fetch(a: argparse.Namespace) -> int:
    size = fetch_osm(tuple(a.bbox), a.out)
    print(f"OSM extract saved: {a.out} ({size / 1e6:.1f} MB)")
    return 0


def _cmd_geofabrik(a: argparse.Namespace) -> int:
    size = download_file(a.url, a.out)
    print(f"Country extract saved: {a.out} ({size / 1e6:.1f} MB)")
    return 0


def _cmd_build(a: argparse.Namespace) -> int:
    bbox = tuple(a.bbox) if a.bbox else None
    graph = build_graph_from_osm(a.osm, bbox)
    if not graph.nodes:
        print(f"No drivable roads found in {a.osm}: the file is empty or is not an OSM road "
              "extract. Re-run fetch-osm (or open the file to see the server's answer).",
              file=sys.stderr)
        return 1
    out = a.out or f"data/graphs/{Path(a.osm).stem}.graph.json.gz"
    size = graph.save(out)
    print(f"Graph saved: {out} ({size / 1e6:.2f} MB) - "
          f"{len(graph.nodes)} nodes, {len(graph.edges)} edges")
    return 0


def _cmd_audit(a: argparse.Namespace) -> int:
    stats = audit(Graph.load(a.graph))
    report = audit_markdown(stats, a.name or Path(a.graph).name)
    if a.out:
        Path(a.out).parent.mkdir(parents=True, exist_ok=True)
        Path(a.out).write_text(report, encoding="utf-8")
        print(f"Audit report saved: {a.out}")
    else:
        print(report)
    return 0


def _cmd_route(a: argparse.Namespace) -> int:
    g = Graph.load(a.graph)
    src, dst = g.nearest_node(*a.origin), g.nearest_node(*a.dest)
    result = g.route(src, dst)
    if result is None:
        print("No route found: the two points are not connected in this graph.", file=sys.stderr)
        return 1
    print(f"Distance: {result.distance_m / 1000:.2f} km")
    print(f"Duration: {result.duration_s / 60:.1f} min")
    print(f"Junctions on the path: {len(result.node_path)}")
    if a.geojson:
        feature = {
            "type": "Feature",
            "properties": {"distance_m": result.distance_m, "duration_s": result.duration_s},
            "geometry": {"type": "LineString",
                         "coordinates": [[lon, lat] for lat, lon in result.geometry]},
        }
        Path(a.geojson).write_text(json.dumps(feature), encoding="utf-8")
        print(f"GeoJSON saved: {a.geojson} (open it on https://geojson.io)")
    return 0


def _cmd_keygen(a: argparse.Namespace) -> int:
    out = Path(a.out_dir)
    out.mkdir(parents=True, exist_ok=True)
    private_path, public_path = out / "private.pem", out / "public.pem"
    if private_path.exists() and not a.force:
        print(f"{private_path} already exists (use --force to overwrite).", file=sys.stderr)
        return 1
    key = Ed25519PrivateKey.generate()
    private_path.write_bytes(key.private_bytes(
        serialization.Encoding.PEM, serialization.PrivateFormat.PKCS8,
        serialization.NoEncryption()))
    public_path.write_bytes(key.public_key().public_bytes(
        serialization.Encoding.PEM, serialization.PublicFormat.SubjectPublicKeyInfo))
    try:
        os.chmod(private_path, 0o600)
    except OSError:
        pass
    print(f"Keys written to {out}. NEVER commit private.pem (the `signing/` folder is git-ignored).")
    return 0


def _cmd_package(a: argparse.Namespace) -> int:
    key = serialization.load_pem_private_key(Path(a.key).read_bytes(), password=None)
    if not isinstance(key, Ed25519PrivateKey):
        print("The key must be an Ed25519 private key.", file=sys.stderr)
        return 1
    payload = Path(a.graph).read_bytes()
    issued = datetime.now(timezone.utc)
    package_id = a.package_id or f"{a.region}-{issued:%Y%m%d%H%M}"
    blob = build_package(payload, package_id=package_id, region=a.region, issued_at=issued,
                         ttl=timedelta(hours=a.ttl_hours), private_key=key)
    out = Path(a.out)
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_bytes(blob)
    print(f"Package saved: {out} ({len(blob) / 1e6:.2f} MB), id={package_id}, "
          f"expires in {a.ttl_hours} h")
    return 0


def main(argv: list[str] | None = None) -> int:
    p = argparse.ArgumentParser(prog="fasonav", description=__doc__,
                                formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = p.add_subparsers(dest="cmd", required=True)

    s = sub.add_parser("fetch-osm", help="download an OSM extract (Overpass)")
    s.add_argument("--bbox", nargs=4, type=float, required=True,
                   metavar=("SOUTH", "WEST", "NORTH", "EAST"))
    s.add_argument("--out", required=True)
    s.set_defaults(func=_cmd_fetch)

    s = sub.add_parser("fetch-geofabrik",
                       help="download the Burkina Faso .pbf (plan B, no Overpass needed)")
    s.add_argument("--out", default="data/raw/burkina-faso.osm.pbf")
    s.add_argument("--url", default=GEOFABRIK_BURKINA)
    s.set_defaults(func=_cmd_geofabrik)

    s = sub.add_parser("build-graph", help="OSM XML or .pbf -> routing graph")
    s.add_argument("--osm", required=True, help=".osm (XML) or .pbf file")
    s.add_argument("--out")
    s.add_argument("--bbox", nargs=4, type=float, metavar=("SOUTH", "WEST", "NORTH", "EAST"))
    s.set_defaults(func=_cmd_build)

    s = sub.add_parser("audit", help="data-quality report")
    s.add_argument("--graph", required=True)
    s.add_argument("--name")
    s.add_argument("--out")
    s.set_defaults(func=_cmd_audit)

    s = sub.add_parser("route", help="reference route between two points")
    s.add_argument("--graph", required=True)
    s.add_argument("--from", dest="origin", nargs=2, type=float, required=True,
                   metavar=("LAT", "LON"))
    s.add_argument("--to", dest="dest", nargs=2, type=float, required=True,
                   metavar=("LAT", "LON"))
    s.add_argument("--geojson")
    s.set_defaults(func=_cmd_route)

    s = sub.add_parser("keygen", help="create an Ed25519 key pair")
    s.add_argument("--out-dir", default="signing")
    s.add_argument("--force", action="store_true")
    s.set_defaults(func=_cmd_keygen)

    s = sub.add_parser("package", help="sign a graph into a .fnpkg package")
    s.add_argument("--graph", required=True)
    s.add_argument("--key", required=True)
    s.add_argument("--region", required=True)
    s.add_argument("--package-id")
    s.add_argument("--ttl-hours", type=float, default=8.0)
    s.add_argument("--out", required=True)
    s.set_defaults(func=_cmd_package)

    args = p.parse_args(argv)
    return args.func(args)


if __name__ == "__main__":
    raise SystemExit(main())
