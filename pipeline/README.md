# FasoNav pipeline

Python tooling that turns OpenStreetMap data into **routing graphs** and **signed, expiring road
packages**, and that defines the **data-freshness state machine** shared (by specification) with the
Android client.

## Modules
- `osm_graph`: OSM XML -> compact graph (junction-to-junction edges with geometry, speed, surface),
  reference A* router, data-quality audit (ADR 0009).
- `osm_fetch`: Overpass download of a bounding box (needs internet).
- `osm_pbf`: reads a Geofabrik `.pbf` country extract and downloads it (plan B, extra `pbf`).
- `freshness`: freshness states and trusted age clock (ADR 0001).
- `package`: signed package container, Ed25519 + SHA-256 (ADR 0006).
- `cli`: the `fasonav` command.

## Setup
```bash
python -m venv .venv
.venv\Scripts\activate          # Windows (Linux/macOS: source .venv/bin/activate)
pip install -e ".[dev,pbf]"
pytest
```

## Typical workflow (from the repository root)
```bash
# 1. download a sector (south west north east), needs internet
fasonav fetch-osm --bbox 12.340 -1.560 12.420 -1.470 --out data/raw/ouaga.osm

# 1b. plan B when Overpass is down: whole-country file from Geofabrik (needs: pip install osmium)
fasonav fetch-geofabrik
# then use --osm data/raw/burkina-faso.osm.pbf --bbox 12.340 -1.560 12.420 -1.470 in step 2

# 2. build the routing graph
fasonav build-graph --osm data/raw/ouaga.osm --out data/graphs/ouaga.graph.json.gz

# 3. data-quality audit (report for the portfolio)
fasonav audit --graph data/graphs/ouaga.graph.json.gz --name "Ouagadougou" --out docs/audit/ouaga.md

# 4. reference route, optional GeoJSON to view on https://geojson.io
fasonav route --graph data/graphs/ouaga.graph.json.gz --from 12.37872 -1.50405 --to 12.3714 -1.5197 --geojson route.geojson

# 5. sign a package (keys stay local, never committed)
fasonav keygen
fasonav package --graph data/graphs/ouaga.graph.json.gz --key signing/private.pem --region BF-ouaga --ttl-hours 8 --out data/packages/ouaga.fnpkg
```

Large files (`data/raw`, `data/graphs`, `data/packages`) and `signing/` are git-ignored.
