# FasoNav pipeline

Python tooling that turns OpenStreetMap data into **signed, expiring road packages**
and that defines the **data-freshness state machine** shared (by specification)
with the Android client.

## Modules
- `fasonav_pipeline.freshness`: freshness states (`PROFILE_ASSISTED`, `TOPOLOGY_ONLY`,
  `STALE_WARNING`) and a trusted age clock that does not depend on the system wall clock (ADR 0001).
- `fasonav_pipeline.package`: package container (manifest + payload + Ed25519 signature)
  with checksum and signature verification (ADR 0006).

## Develop
```bash
python -m venv .venv && source .venv/bin/activate
pip install -e ".[dev]"
ruff check .
pytest
```

## Planned
- OSM extraction and corridor cutting with buffer (ADR 0002)
- Routing-graph export for the Android engine (ADR 0003)
