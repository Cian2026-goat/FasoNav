"""Download a drivable-road OSM extract for a bounding box from Overpass.

Needs internet. The result is a plain OSM XML file that `fasonav build-graph` reads.
Be polite with public servers: use small boxes and do not loop over many requests.
"""

from __future__ import annotations

import os
import re
import time
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path

ENDPOINTS = (
    "https://overpass-api.de/api/interpreter",
    "https://overpass.kumi.systems/api/interpreter",
    "https://overpass.private.coffee/api/interpreter",
)
USER_AGENT = "FasoNav-pipeline/0.1 (+https://github.com/Cian2026-goat/FasoNav)"


def overpass_query(south: float, west: float, north: float, east: float) -> str:
    return (
        "[out:xml][timeout:180];\n"
        f'(way["highway"]({south},{west},{north},{east}););\n'
        "(._;>;);\n"
        "out body;\n"
    )


def validate_osm_file(path: Path) -> None:
    """Raise ValueError when an Overpass answer is an error page, not road data.

    Overpass can answer HTTP 200 with a tiny XML holding a <remark> (timeout, server busy)
    or with no elements at all. Large files are trusted without being read.
    """
    size = path.stat().st_size
    if size >= 1_000_000:
        return
    head = path.read_bytes()
    remark = re.search(rb"<remark>(.*?)</remark>", head, re.DOTALL)
    if remark:
        text = remark.group(1).decode("utf-8", "replace").strip()
        raise ValueError(f"Overpass error: {text}")
    html_error = re.search(rb"Error</strong>:\s*(.*?)</p>", head, re.DOTALL)
    if html_error:
        text = html_error.group(1).decode("utf-8", "replace").strip()
        raise ValueError(f"Overpass server error (not your fault, try again later): {text}")
    if b"<node" not in head or b"<way" not in head:
        snippet = head[:200].decode("utf-8", "replace").replace("\n", " ")
        raise ValueError(
            f"Overpass returned no road data ({size} bytes). Start of the answer: {snippet!r}"
        )


def fetch_osm(
    bbox: tuple[float, float, float, float],
    out_path: str | Path,
    endpoints: tuple[str, ...] = ENDPOINTS,
    retries: int = 2,
) -> int:
    """Fetch the extract to `out_path`; returns the size in bytes."""
    south, west, north, east = bbox
    if not (south < north and west < east):
        raise ValueError("bbox must be (south, west, north, east) with south < north, west < east")
    body = urllib.parse.urlencode({"data": overpass_query(*bbox)}).encode()
    out = Path(out_path)
    out.parent.mkdir(parents=True, exist_ok=True)
    part = out.with_name(out.name + ".part")
    last_error: Exception | None = None
    for attempt in range(retries + 1):
        for url in endpoints:
            req = urllib.request.Request(url, data=body, headers={"User-Agent": USER_AGENT})
            try:
                with urllib.request.urlopen(req, timeout=300) as resp, open(part, "wb") as fh:
                    while chunk := resp.read(1 << 20):
                        fh.write(chunk)
                validate_osm_file(part)
                os.replace(part, out)
                return out.stat().st_size
            except (urllib.error.URLError, TimeoutError, OSError, ValueError) as exc:
                last_error = exc
        time.sleep(5 * (attempt + 1))
    raise RuntimeError(
        f"Overpass download failed: {last_error}. "
        f"Last answer kept for inspection: {part if part.exists() else 'none'}"
    )
