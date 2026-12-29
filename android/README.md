# Android client

Kotlin + Jetpack Compose, MapLibre for the map, Google fused location (with fallback), and a
**fully offline router** (ADR 0009).

## What it does today
- Live position with source and age (ADR 0008), recenter button.
- Loads the road graph **that covers your position** among the `*.graph.json.gz` files in
  `app/src/main/assets` (built by the pipeline). Only each file's bounding box is read at startup.
  Outside every area, the app says so instead of guessing.
- **Tap the map to choose a destination**: A* route computed on the phone, drawn on the map,
  with distance, time and the on-device computation time. Works in airplane mode for the route
  itself; the base map tiles still need internet until offline tiles ship (next step).
- Honest limits: a start or destination more than 500 m from the road network is refused, and an
  unreachable pair says so.

## Routing code (`app/src/main/java/com/fasonav/app/routing`)
| File | Role |
|---|---|
| `MiniJson.kt` | dependency-free JSON reader (runs on Android and in plain JVM tests) |
| `RoadGraph.kt` | compact graph, CSR adjacency, travel times identical to the Python reference |
| `Router.kt` | A* on travel time, nearest junction |
| `GraphCatalog.kt` | picks the graph covering a position by reading only its bounding box |

## Tests
`RouterParityTest` (JVM, no emulator) checks that the Kotlin router returns the same junctions,
distance, duration and geometry as the Python reference router on all junction pairs of the pipeline
test network. Regenerate the fixtures after changing the cost model:
```bash
cd pipeline
python scripts/make_android_fixture.py ../android/app/src/test/resources
```
Run: `./gradlew testDebugUnitTest` (or the Run button on the test class in Android Studio).

## Build the graph assets
Always pass `--bbox`: it is stored in the file and used to choose the area.
```bash
fasonav build-graph --osm data/raw/burkina-faso.osm.pbf --bbox 12.340 -1.560 12.420 -1.470 \
  --out android/app/src/main/assets/ouaga.graph.json.gz
fasonav build-graph --osm data/raw/burkina-faso.osm.pbf --bbox 12.200 -0.470 12.290 -0.380 \
  --out android/app/src/main/assets/pouytenga.graph.json.gz
```
