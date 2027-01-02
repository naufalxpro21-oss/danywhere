from __future__ import annotations

import logging
from pathlib import Path

import numpy as np

from server.app.config import ServerConfig
from server.app.queue import JobQueue
from server.app.worker import (
    LowMemoryGuard,
    TranscriptionWorker,
    decode_audio_ffmpeg,
    read_mem_available_mb,
    sweep_orphan_uploads,
)


def _cfg(tmp_path: Path) -> ServerConfig:
    cfg = ServerConfig(
        api_key="k",
        data_dir=tmp_path,
        db_path=tmp_path / "jobs.sqlite",
        uploads_dir=tmp_path / "uploads",
        model_cache_dir=tmp_path / "models",
    )
    cfg.ensure_dirs()
    return cfg


def test_read_mem_available_mb(tmp_path: Path) -> None:
    meminfo = tmp_path / "meminfo"
    meminfo.write_text("MemTotal:        8000000 kB\nMemAvailable:     819200 kB\n", encoding="utf-8")
    assert read_mem_available_mb(meminfo) == 800


def test_low_memory_guard_requires_5s_sustained() -> None:
    now = {"t": 0.0}
    avail = {"mb": 90}
    guard = LowMemoryGuard(
        min_mem_available_mb=100,
        grace_seconds=5.0,
        reader=lambda: avail["mb"],
        clock=lambda: now["t"],
    )
    assert guard.check() is False
    now["t"] = 4.9
    assert guard.check() is False
    now["t"] = 5.0
    assert guard.check() is True

    avail["mb"] = 150
    assert guard.check() is False


def test_worker_processes_job_and_deletes_audio_without_logging_text(tmp_path: Path, caplog) -> None:
    cfg = _cfg(tmp_path)
    q = JobQueue(cfg.db_path)
    audio_file = cfg.uploads_dir / "j1.opus"
    audio_file.write_bytes(b"fake-opus")
    q.enqueue("j1", str(audio_file))

    def fake_decode(_path: Path, _ffmpeg: str) -> np.ndarray:
        return np.zeros(16000, dtype=np.float32)

    def fake_transcribe(_pcm: np.ndarray, on_progress=None, should_abort=None):
        assert should_abort is not None and should_abort() is False
        if on_progress:
            on_progress(55)
        return "id", [{"start": 0.0, "end": 1.0, "text": "rahasia-transkrip-tidak-boleh-log"}]

    worker = TranscriptionWorker(
        cfg,
        q,
        decode_fn=fake_decode,
        transcribe_fn=fake_transcribe,
        mem_reader=lambda: 800,
    )

    caplog.set_level(logging.INFO)
    job = q.claim_next()
    assert job is not None
    worker.process_job(job)

    rec = q.get("j1")
    assert rec is not None
    assert rec.status == "done"
    assert rec.progress == 100
    assert rec.language == "id"
    assert rec.segments == [{"start": 0.0, "end": 1.0, "text": "rahasia-transkrip-tidak-boleh-log"}]
    assert rec.audio_path is None
    assert not audio_file.exists()
    assert "rahasia-transkrip-tidak-boleh-log" not in caplog.text


def test_decode_audio_ffmpeg_passes_protocol_whitelist_and_enforces_cap(tmp_path: Path, monkeypatch) -> None:
    import io
    import pytest
    from server.app import worker as worker_mod

    seen_cmd: list[str] = []

    class FakeProc:
        def __init__(self, cmd, **_kwargs):
            seen_cmd.extend(cmd)
            self.stdout = io.BytesIO(b"\x00" * 1024)
            self.stderr = io.BytesIO(b"")
            self.returncode = 0
            self.killed = False

        def poll(self):
            return 0 if self.killed else 0

        def kill(self):
            self.killed = True

        def wait(self, timeout=None):
            return 0

    monkeypatch.setattr(worker_mod.subprocess, "Popen", FakeProc)
    with pytest.raises(RuntimeError, match="RAM limit"):
        decode_audio_ffmpeg(tmp_path / "a.opus", max_pcm_bytes=256)
    assert "-protocol_whitelist" in seen_cmd
    idx = seen_cmd.index("-protocol_whitelist")
    assert seen_cmd[idx + 1] == "file"
    assert idx < seen_cmd.index("-i")


def test_sweep_orphan_uploads_removes_only_stale_unreferenced_files(tmp_path: Path) -> None:
    import os

    uploads = tmp_path / "uploads"
    uploads.mkdir()
    active = uploads / "active.opus"
    orphan_old = uploads / "orphan_old.opus"
    orphan_new = uploads / "orphan_new.opus"
    active.write_bytes(b"1")
    orphan_old.write_bytes(b"2")
    orphan_new.write_bytes(b"3")

    now = 10_000.0
    os.utime(active, (now - 7200, now - 7200))
    os.utime(orphan_old, (now - 7200, now - 7200))
    os.utime(orphan_new, (now - 10, now - 10))

    removed = sweep_orphan_uploads(
        uploads,
        active_paths={str(active.resolve())},
        max_age_seconds=3600.0,
        now=now,
    )
    assert removed == 1
    assert active.exists()
    assert not orphan_old.exists()
    assert orphan_new.exists()
