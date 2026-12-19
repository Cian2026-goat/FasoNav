"""Signed road package container (see docs/adr/0006).

Container = ZIP file with three entries:
  - manifest.json : metadata, including the SHA-256 of the payload
  - payload.bin   : routing data (opaque here)
  - signature.sig : Ed25519 signature over the exact manifest bytes

Verification order: signature on manifest, then payload checksum, then validity dates.
"""

from __future__ import annotations

import hashlib
import io
import json
import zipfile
from dataclasses import dataclass
from datetime import datetime, timedelta, timezone

from cryptography.exceptions import InvalidSignature
from cryptography.hazmat.primitives.asymmetric.ed25519 import (
    Ed25519PrivateKey,
    Ed25519PublicKey,
)

FORMAT_VERSION = 1


class PackageError(Exception):
    """Raised when a package is malformed, tampered with or invalid."""


@dataclass(frozen=True)
class Manifest:
    package_id: str
    region: str
    issued_at: datetime
    expires_at: datetime
    payload_sha256: str
    payload_size: int
    format_version: int = FORMAT_VERSION


def _iso(dt: datetime) -> str:
    return dt.astimezone(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")


def _parse(value: str) -> datetime:
    return datetime.strptime(value, "%Y-%m-%dT%H:%M:%SZ").replace(tzinfo=timezone.utc)


def build_package(
    payload: bytes,
    *,
    package_id: str,
    region: str,
    issued_at: datetime,
    ttl: timedelta,
    private_key: Ed25519PrivateKey,
) -> bytes:
    """Build a signed package. `issued_at` must be timezone-aware."""
    if issued_at.tzinfo is None:
        raise ValueError("issued_at must be timezone-aware")
    if ttl <= timedelta(0):
        raise ValueError("ttl must be positive")

    manifest = {
        "format_version": FORMAT_VERSION,
        "package_id": package_id,
        "region": region,
        "issued_at": _iso(issued_at),
        "expires_at": _iso(issued_at + ttl),
        "payload_sha256": hashlib.sha256(payload).hexdigest(),
        "payload_size": len(payload),
    }
    manifest_bytes = json.dumps(manifest, sort_keys=True, separators=(",", ":")).encode()
    signature = private_key.sign(manifest_bytes)

    buf = io.BytesIO()
    with zipfile.ZipFile(buf, "w", zipfile.ZIP_DEFLATED) as zf:
        zf.writestr("manifest.json", manifest_bytes)
        zf.writestr("payload.bin", payload)
        zf.writestr("signature.sig", signature)
    return buf.getvalue()


def verify_package(blob: bytes, public_key: Ed25519PublicKey) -> tuple[Manifest, bytes]:
    """Verify a package and return (manifest, payload). Raises PackageError otherwise."""
    try:
        with zipfile.ZipFile(io.BytesIO(blob)) as zf:
            manifest_bytes = zf.read("manifest.json")
            payload = zf.read("payload.bin")
            signature = zf.read("signature.sig")
    except (zipfile.BadZipFile, KeyError) as exc:
        raise PackageError(f"malformed package: {exc}") from exc

    try:
        public_key.verify(signature, manifest_bytes)
    except InvalidSignature as exc:
        raise PackageError("invalid signature") from exc

    try:
        data = json.loads(manifest_bytes)
        manifest = Manifest(
            package_id=data["package_id"],
            region=data["region"],
            issued_at=_parse(data["issued_at"]),
            expires_at=_parse(data["expires_at"]),
            payload_sha256=data["payload_sha256"],
            payload_size=data["payload_size"],
            format_version=data["format_version"],
        )
    except (KeyError, ValueError, json.JSONDecodeError) as exc:
        raise PackageError(f"invalid manifest: {exc}") from exc

    if manifest.format_version != FORMAT_VERSION:
        raise PackageError(f"unsupported format version {manifest.format_version}")
    if hashlib.sha256(payload).hexdigest() != manifest.payload_sha256:
        raise PackageError("payload checksum mismatch")
    if len(payload) != manifest.payload_size:
        raise PackageError("payload size mismatch")
    if manifest.expires_at <= manifest.issued_at:
        raise PackageError("expires_at must be after issued_at")
    return manifest, payload
