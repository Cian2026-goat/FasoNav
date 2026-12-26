"""Read a Geofabrik-style .osm.pbf extract (needs the optional `osmium` package).

Plan B when the public Overpass servers are unavailable: download the whole
country once from Geofabrik, then keep only the drivable roads that touch the
bounding box. Ways crossing the box border are kept whole, so no road is cut.
"""

from __future__ import annotations

import urllib.request
from pathlib import Path

from .osm_graph import DRIVABLE, Way

GEOFABRIK_BURKINA = "https://download.geofabrik.de/africa/burkina-faso-latest.osm.pbf"
USER_AGENT = "FasoNav-pipeline/0.2 (+https://github.com/Cian2026-goat/FasoNav)"


def read_pbf(
    path: str | Path, bbox: tuple[float, float, float, float] | None = None
) -> tuple[dict[int, tuple[float, float]], list[Way]]:
    """Return (node coordinates, drivable ways) from a PBF file, optionally cut to a bbox."""
    try:
        import osmium
    except ImportError as exc:  # pragma: no cover - depends on the environment
        raise RuntimeError(
            "Reading .pbf files needs the 'osmium' package: pip install osmium"
        ) from exc

    nodes: dict[int, tuple[float, float]] = {}
    ways: list[Way] = []

    def inside(lat: float, lon: float) -> bool:
        if bbox is None:
            return True
        south, west, north, east = bbox
        return south <= lat <= north and west <= lon <= east

    class Handler(osmium.SimpleHandler):
        def way(self, w):
            highway = w.tags.get("highway")
            if highway not in DRIVABLE:
                return
            refs: list[int] = []
            pts: list[tuple[float, float]] = []
            for n in w.nodes:
                if n.location.valid():
                    refs.append(n.ref)
                    pts.append((n.location.lat, n.location.lon))
            if len(refs) < 2 or not any(inside(la, lo) for la, lo in pts):
                return
            for ref, pt in zip(refs, pts, strict=True):
                nodes[ref] = pt
            ways.append(Way(w.id, refs, {t.k: t.v for t in w.tags}))

    Handler().apply_file(str(path), locations=True)
    return nodes, ways


def download_file(url: str, out_path: str | Path, progress_mb: int = 10) -> int:
    """Stream a large file to disk (used for the Geofabrik country extract)."""
    out = Path(out_path)
    out.parent.mkdir(parents=True, exist_ok=True)
    part = out.with_name(out.name + ".part")
    req = urllib.request.Request(url, headers={"User-Agent": USER_AGENT})
    done = 0
    next_report = progress_mb << 20
    with urllib.request.urlopen(req, timeout=120) as resp, open(part, "wb") as fh:
        total = int(resp.headers.get("Content-Length") or 0)
        while chunk := resp.read(1 << 20):
            fh.write(chunk)
            done += len(chunk)
            if done >= next_report:
                label = f"{done / 1e6:.0f}/{total / 1e6:.0f} MB" if total else f"{done / 1e6:.0f} MB"
                print(f"  downloaded {label}", flush=True)
                next_report += progress_mb << 20
    if done < 1_000_000:
        head = part.read_bytes()[:200]
        raise RuntimeError(f"Download too small ({done} bytes), start of answer: {head!r}")
    part.replace(out)
    return done
