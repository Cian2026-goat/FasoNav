# FasoNav

[![CI](https://github.com/Cian2026-goat/fasonav/actions/workflows/ci.yml/badge.svg)](https://github.com/Cian2026-goat/fasonav/actions/workflows/ci.yml)
![status](https://img.shields.io/badge/status-early%20development-orange)
![license](https://img.shields.io/badge/license-Apache%202.0-blue)

**An offline-first navigation system that knows when it no longer knows.**
Born in Burkina Faso, where connectivity is unstable and road conditions change fast. Designed for any region where connectivity cannot be taken for granted.
> 🇫🇷 Version française : [docs/README.fr.md](docs/README.fr.md)

---

## The problem

Online maps stop working when the network drops. Classic offline maps keep working,
but they never tell the driver **how trustworthy their data still is**. In a context of
seasonal floods, roadworks, markets and detours, that silence is a safety issue.

## The idea

Every road package carries an issue date and an expiry. The app derives a **freshness state**,
always visible, and **degrades gracefully** instead of cutting off:

| State | Package age | What the app promises |
|---|---|---|
| `PROFILE_ASSISTED` | ≤ 8 h | Routing with embedded historical/time-of-day profiles. Never claims real-time traffic. |
| `TOPOLOGY_ONLY` | > 8 h | Congestion-avoidance claims switched off. Geometry only, with an explicit banner. |
| `STALE_WARNING` | > 7 days | Strong prompt to update. Routing still available. |

Thresholds are documented hypotheses, to be validated by field benchmarks
([ADR 0001](docs/adr/0001-fraicheur-bornee-degradation-gracieuse.md)).

## Key features (MVP target)

- Offline routing on a **buffered corridor** (route + lateral margin + alternative nodes)
- **Signed road packages** (Ed25519 + SHA-256), verified before loading
- **Trusted age clock**: immune to a changed system date, conservative after a reboot
- **Deterministic voice guidance**, fully offline (French first)
- **Offline incident reports**, store-and-forward, anonymised, aggregated server-side

## Vision

- **Phase 1 – Burkina Faso:** real-world test bed (Ouagadougou, then the Ouagadougou ↔ Bobo-Dioulasso corridor).
- **Phase 2 – West Africa and beyond:** regional corridors, heterogeneous road profiles (paved, laterite, rainy season).
- **Phase 3 – Worldwide:** multi-region architecture, adaptive freshness policies, interoperability with open map engines.

## Key numbers

_Filled in as benchmarks are run. See [docs/benchmark](docs/benchmark/README.md)._

| Metric | Result |
| Metric | Result |
|---|---|
| Road graph, Ouagadougou sector (about 10 x 9 km) | 12,085 junctions, 18,511 edges, 1,664 km |
| Graph size (gzipped JSON) | 0.39 MB |
| Connectivity | 99.6 % of road length in one connected component |
| Local route computation time | _TBD (to measure on device)_ |
| Recalculation after a detour | _TBD_ |
| Works with zero network | _TBD (route computation tested, map tiles still online)_ |
| Local route computation time | 4 to 38 ms (Pixel 6 Pro, debug build, 0.06 to 5.67 km, 1,614-junction graph) |
| Works with zero network | Route computation: yes (tested in airplane mode). Map tiles: cached only |

## Screenshots

| Permission | Offline: GPS works, no map | Live position (Day 1) |
|---|---|---|
| <img src="docs/screenshots/day1/01-permission-dialog.jpg" width="220"> | <img src="docs/screenshots/day1/02-offline-gps-without-map.jpg" width="220"> | <img src="docs/screenshots/day1/06-final-fused-location.jpg" width="220"> |

More in [docs/screenshots](docs/screenshots/README.md).

## Architecture

```
 OpenStreetMap ──► Pipeline (Python) ──► Signed package (.fnpkg)
                      │                        │ download when online
                      ▼                        ▼
                 Server (sync API)  ◄──►  Android client (Kotlin + Compose)
                      ▲                    • local routing engine
                      │ store-and-forward  • freshness state machine
                      └──── reports ◄───── • offline voice + report queue
```

More details: [docs/architecture.md](docs/architecture.md).

## Repository layout

```
android/    Kotlin + Compose client (in progress)
pipeline/   Python: signed packages, freshness logic (tested)
server/     Sync API (planned)
data/       Small samples only; large files are downloaded by script
docs/       Requirements (FR), architecture, ADRs, roadmap, limits, benchmark protocol
scripts/    Project bootstrap helpers
```

## Quick start (pipeline)

```bash
git clone https://github.com/Cian2026-goat/fasonav.git
cd fasonav/pipeline
python -m venv .venv && source .venv/bin/activate
pip install -e ".[dev]"
pytest
```

The Android client is under construction (see the [roadmap](docs/roadmap.md)).

## Documentation

- [Requirements specification (FR)](docs/cahier-des-charges.md)
- [Architecture](docs/architecture.md)
- [Architecture Decision Records](docs/adr/README.md)
- [Roadmap and milestones](docs/roadmap.md)
- [Honest limits](docs/limits.md)
- [Benchmark protocol](docs/benchmark/README.md)

## Limits, stated upfront

No real-time traffic source exists offline; OpenStreetMap coverage in Burkina Faso is uneven;
GPS accuracy degrades in dense areas; community reports are biased and need a cold start.
Full list: [docs/limits.md](docs/limits.md).

## Contributing

See [CONTRIBUTING.md](CONTRIBUTING.md). Conventional Commits, one ADR per structural decision.

## License

Apache License 2.0, see [LICENSE](LICENSE) and [NOTICE](NOTICE). Map data © OpenStreetMap contributors (ODbL)
