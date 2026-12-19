import io
import zipfile
from datetime import datetime, timedelta, timezone

import pytest
from cryptography.hazmat.primitives.asymmetric.ed25519 import Ed25519PrivateKey

from fasonav_pipeline.package import PackageError, build_package, verify_package

ISSUED = datetime(2026, 12, 19, 8, 0, 0, tzinfo=timezone.utc)


@pytest.fixture
def key():
    return Ed25519PrivateKey.generate()


def make(key, payload=b"graph-data"):
    return build_package(
        payload,
        package_id="ouaga-bobo-001",
        region="BF-corridor-ouaga-bobo",
        issued_at=ISSUED,
        ttl=timedelta(hours=8),
        private_key=key,
    )


def rewrite(blob, name, data):
    src = zipfile.ZipFile(io.BytesIO(blob))
    out = io.BytesIO()
    with zipfile.ZipFile(out, "w") as zf:
        for n in src.namelist():
            zf.writestr(n, data if n == name else src.read(n))
    return out.getvalue()


def test_roundtrip(key):
    manifest, payload = verify_package(make(key), key.public_key())
    assert payload == b"graph-data"
    assert manifest.package_id == "ouaga-bobo-001"
    assert manifest.expires_at - manifest.issued_at == timedelta(hours=8)


def test_tampered_payload_rejected(key):
    with pytest.raises(PackageError, match="checksum"):
        verify_package(rewrite(make(key), "payload.bin", b"evil"), key.public_key())


def test_tampered_manifest_rejected(key):
    blob = make(key)
    manifest = zipfile.ZipFile(io.BytesIO(blob)).read("manifest.json")
    forged = manifest.replace(b"ouaga-bobo-001", b"ouaga-bobo-999")
    with pytest.raises(PackageError, match="signature"):
        verify_package(rewrite(blob, "manifest.json", forged), key.public_key())


def test_wrong_key_rejected(key):
    other = Ed25519PrivateKey.generate()
    with pytest.raises(PackageError, match="signature"):
        verify_package(make(key), other.public_key())


def test_garbage_rejected(key):
    with pytest.raises(PackageError, match="malformed"):
        verify_package(b"not a zip", key.public_key())


def test_naive_datetime_rejected(key):
    with pytest.raises(ValueError):
        build_package(
            b"x",
            package_id="p",
            region="r",
            issued_at=datetime(2026, 12, 19),
            ttl=timedelta(hours=8),
            private_key=key,
        )


def test_non_positive_ttl_rejected(key):
    with pytest.raises(ValueError):
        build_package(
            b"x",
            package_id="p",
            region="r",
            issued_at=ISSUED,
            ttl=timedelta(0),
            private_key=key,
        )
