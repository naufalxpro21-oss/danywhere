from __future__ import annotations

from pathlib import Path

from fastapi.testclient import TestClient

from server.app.config import ServerConfig
from server.app.main import create_app


def _make_config(tmp_path: Path, max_upload_bytes: int = 90 * 1024 * 1024) -> ServerConfig:
    return ServerConfig(
        api_key="test-secret-key",
        data_dir=tmp_path,
        db_path=tmp_path / "jobs.sqlite",
        uploads_dir=tmp_path / "uploads",
        model_cache_dir=tmp_path / "models",
        max_upload_bytes=max_upload_bytes,
    )


def test_health_is_public(tmp_path: Path) -> None:
    app = create_app(config=_make_config(tmp_path), start_worker=False)
    client = TestClient(app)
    resp = client.get("/v1/health")
    assert resp.status_code == 200
    assert resp.json()["status"] == "ok"


def test_jobs_require_valid_api_key(tmp_path: Path) -> None:
    app = create_app(config=_make_config(tmp_path), start_worker=False)
    client = TestClient(app)
    assert client.post("/v1/jobs", files={"file": ("a.opus", b"abc", "audio/ogg")}).status_code == 401
    assert (
        client.post(
            "/v1/jobs",
            headers={"X-API-Key": "wrong-key"},
            files={"file": ("a.opus", b"abc", "audio/ogg")},
        ).status_code
        == 401
    )
    assert client.get("/v1/jobs/nonexistent").status_code == 401
    assert client.delete("/v1/jobs/nonexistent").status_code == 401


def test_upload_lifecycle_and_delete(tmp_path: Path) -> None:
    app = create_app(config=_make_config(tmp_path), start_worker=False)
    client = TestClient(app)
    headers = {"X-API-Key": "test-secret-key"}

    resp = client.post(
        "/v1/jobs",
        headers=headers,
        files={"file": ("sample.opus", b"OggS-fake-audio", "audio/ogg")},
    )
    assert resp.status_code == 202
    job_id = resp.json()["job_id"]
    assert job_id

    get_resp = client.get(f"/v1/jobs/{job_id}", headers=headers)
    assert get_resp.status_code == 200
    assert get_resp.json() == {
        "status": "queued",
        "progress": 0,
        "language": None,
        "segments": [],
        "error": None,
    }

    del_resp = client.delete(f"/v1/jobs/{job_id}", headers=headers)
    assert del_resp.status_code == 200
    assert client.get(f"/v1/jobs/{job_id}", headers=headers).status_code == 404


def test_upload_over_limit_returns_413(tmp_path: Path) -> None:
    app = create_app(config=_make_config(tmp_path, max_upload_bytes=1024), start_worker=False)
    client = TestClient(app)
    headers = {"X-API-Key": "test-secret-key"}

    resp = client.post(
        "/v1/jobs",
        headers=headers,
        files={"file": ("big.opus", b"x" * 2048, "audio/ogg")},
    )
    assert resp.status_code == 413
    assert list((tmp_path / "uploads").iterdir()) == []


def test_upload_rejects_disallowed_extension(tmp_path: Path) -> None:
    app = create_app(config=_make_config(tmp_path), start_worker=False)
    client = TestClient(app)
    headers = {"X-API-Key": "test-secret-key"}

    resp = client.post(
        "/v1/jobs",
        headers=headers,
        files={"file": ("notes.txt", b"hello", "text/plain")},
    )
    assert resp.status_code == 400
    assert list((tmp_path / "uploads").iterdir()) == []


def test_delete_processing_job_returns_409(tmp_path: Path) -> None:
    app = create_app(config=_make_config(tmp_path), start_worker=False)
    client = TestClient(app)
    headers = {"X-API-Key": "test-secret-key"}

    up = client.post(
        "/v1/jobs",
        headers=headers,
        files={"file": ("sample.opus", b"OggS-fake-audio", "audio/ogg")},
    )
    assert up.status_code == 202
    job_id = up.json()["job_id"]
    claimed = app.state.queue.claim_next()
    assert claimed is not None and claimed.job_id == job_id

    del_resp = client.delete(f"/v1/jobs/{job_id}", headers=headers)
    assert del_resp.status_code == 409


def test_upload_cleans_file_when_enqueue_fails(tmp_path: Path, monkeypatch) -> None:
    app = create_app(config=_make_config(tmp_path), start_worker=False)
    client = TestClient(app)
    headers = {"X-API-Key": "test-secret-key"}

    def boom(*_args, **_kwargs):
        raise RuntimeError("db failure")

    monkeypatch.setattr(app.state.queue, "enqueue", boom)
    try:
        client.post(
            "/v1/jobs",
            headers=headers,
            files={"file": ("sample.opus", b"OggS-fake-audio", "audio/ogg")},
        )
    except RuntimeError:
        pass
    assert list((tmp_path / "uploads").iterdir()) == []
