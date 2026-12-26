# Changelog

All notable changes to this project are documented here.
Format based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
versioning follows [Semantic Versioning](https://semver.org/).

## [Unreleased]

- Pipeline: OSM road graph builder (Overpass or Geofabrik .pbf), reference A* router, data-quality audit, `fasonav` command.
- ADR 0009: embedded router on a compact graph (replaces the GraphHopper option of ADR 0003).
- ADR 0010: hybrid mode, online by default, optional offline download. 

### Added
- Project documentation: requirements specification (FR), architecture, roadmap, honest limits.
- Architecture Decision Records 0001 to 0007.
- Python pipeline skeleton: freshness state machine and signed package format, with tests.
- GitHub setup: CI workflow, issue and pull request templates, bootstrap script.
