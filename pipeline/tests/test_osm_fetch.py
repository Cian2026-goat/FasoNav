import io

import pytest

from fasonav_pipeline import osm_fetch
from fasonav_pipeline.cli import main
from fasonav_pipeline.osm_fetch import fetch_osm, validate_osm_file
from tests.test_osm_graph import OSM


class FakeResponse(io.BytesIO):
    def __enter__(self):
        return self

    def __exit__(self, *exc):
        return False


def _patch(monkeypatch, answers):
    calls = iter(answers)
    monkeypatch.setattr(osm_fetch.urllib.request, "urlopen",
                        lambda req, timeout=0: FakeResponse(next(calls)))
    monkeypatch.setattr(osm_fetch.time, "sleep", lambda s: None)


def test_validate_rejects_remark(tmp_path):
    f = tmp_path / "a.osm"
    f.write_text('<osm><remark>runtime error: Query timed out</remark></osm>')
    with pytest.raises(ValueError, match="timed out"):
        validate_osm_file(f)


def test_validate_reports_html_error_page(tmp_path):
    f = tmp_path / "a.osm"
    f.write_text('<html><body><p><strong style="color:#FF0000">Error</strong>: '
                 'runtime error: open64: 2 No such file or directory </p></body></html>')
    with pytest.raises(ValueError, match="open64"):
        validate_osm_file(f)


def test_validate_rejects_empty_answer(tmp_path):
    f = tmp_path / "a.osm"
    f.write_text("<osm></osm>")
    with pytest.raises(ValueError, match="no road data"):
        validate_osm_file(f)


def test_validate_accepts_road_data(tmp_path):
    f = tmp_path / "a.osm"
    f.write_text(OSM)
    validate_osm_file(f)


def test_fetch_retries_next_endpoint_after_error_page(tmp_path, monkeypatch):
    _patch(monkeypatch, [b"<osm><remark>server busy</remark></osm>", OSM.encode()])
    out = tmp_path / "x.osm"
    size = fetch_osm((12.0, -2.0, 13.0, -1.0), out)
    assert size > 0 and out.exists()
    assert not (tmp_path / "x.osm.part").exists()


def test_fetch_fails_loudly_when_every_answer_is_bad(tmp_path, monkeypatch):
    _patch(monkeypatch, [b"<osm></osm>"] * 20)
    with pytest.raises(RuntimeError, match="no road data"):
        fetch_osm((12.0, -2.0, 13.0, -1.0), tmp_path / "x.osm")
    assert not (tmp_path / "x.osm").exists()


def test_build_graph_refuses_empty_file(tmp_path, capsys):
    osm = tmp_path / "empty.osm"
    osm.write_text("<osm></osm>")
    code = main(["build-graph", "--osm", str(osm), "--out", str(tmp_path / "g.gz")])
    assert code == 1
    assert not (tmp_path / "g.gz").exists()
    assert "No drivable roads" in capsys.readouterr().err
