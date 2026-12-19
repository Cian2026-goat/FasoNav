#!/usr/bin/env bash
# Creates labels, milestones and initial issues with the GitHub CLI.
# Prerequisites: `gh auth login`, run from inside the cloned repository.
set -euo pipefail

command -v gh >/dev/null || { echo "Install GitHub CLI: https://cli.github.com"; exit 1; }

echo "Creating labels..."
mklabel() { gh label create "$1" --color "$2" --description "$3" --force >/dev/null; }
mklabel "android"  "3DDC84" "Android client"
mklabel "pipeline" "3776AB" "Python pipeline"
mklabel "docs"     "0075CA" "Documentation"
mklabel "adr"      "5319E7" "Architecture decision"
mklabel "voice"    "FBCA04" "Voice guidance"
mklabel "reports"  "D93F0B" "Incident reports"
mklabel "benchmark" "0E8A16" "Benchmark and evaluation"

echo "Creating milestones..."
mkms() { gh api repos/:owner/:repo/milestones -f title="$1" -f description="$2" >/dev/null || true; }
mkms "J1 - App and map"          "Android app with GPS and map"
mkms "J2 - Data and routing"     "OSM sector, audit, offline routing"
mkms "J3 - Packages and freshness" "Signed packages and freshness states in the client"
mkms "J4 - Voice and reports"    "Voice guidance and offline reports"
mkms "J5 - Polish and release"   "Design, benchmark, demo, README"

echo "Creating issues..."
mkissue() { gh issue create --title "$1" --body "$2" --label "$3" --milestone "$4" >/dev/null; }

mkissue "Initialise the Android project (Kotlin + Compose)" "See ADR 0005." "android" "J1 - App and map"
mkissue "Show live GPS position" "Foreground location, permission handling (EF-10 groundwork)." "android" "J1 - App and map"
mkissue "Integrate MapLibre with position tracking" "Offline vector tiles later." "android" "J1 - App and map"

mkissue "Extract an OSM sector of Ouagadougou" "Script in pipeline/. Large files must not be committed." "pipeline" "J2 - Data and routing"
mkissue "Audit road graph quality" "Missing roads, one-ways, surfaces. Keep before/after captures." "pipeline,docs" "J2 - Data and routing"
mkissue "Embed GraphHopper and compute an offline route" "See ADR 0003. Measure memory and time (EN-01)." "android" "J2 - Data and routing"

mkissue "Load and verify a signed package in the client" "Ed25519 + SHA-256, see ADR 0006 and pipeline/package.py." "android" "J3 - Packages and freshness"
mkissue "Display freshness state and banner" "Three states, see ADR 0001 (EF-11 to EF-13)." "android" "J3 - Packages and freshness"
mkissue "Freshness tests incl. modified system clock" "CA-02, CA-06." "android,pipeline" "J3 - Packages and freshness"

mkissue "Deterministic manoeuvre announcements" "See ADR 0004 (EF-14)." "voice" "J4 - Voice and reports"
mkissue "Embedded French text-to-speech" "EF-15, no network." "voice,android" "J4 - Voice and reports"
mkissue "Offline report form and local queue" "ADR 0007 (EF-18, EF-19). Sync simulated by file export." "reports,android" "J4 - Voice and reports"

mkissue "Polish UI: driving mode and day/night themes" "EN-09: readable in sunlight, large touch targets." "android" "J5 - Polish and release"
mkissue "Run the urban benchmark and write the report" "Protocol in docs/benchmark." "benchmark,docs" "J5 - Polish and release"
mkissue "Record the 90-second demo and update README key numbers" "" "docs" "J5 - Polish and release"

echo "Done."
