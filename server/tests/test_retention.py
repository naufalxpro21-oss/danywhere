from __future__ import annotations

from pathlib import Path

import numpy as np

from server.app.config import ServerConfig
from server.app.queue import JobQueue
from server.app.worker import TranscriptionWorker


def test_audio_deleted_on_error_and_results_pruned_after_24h(tmp_path: Path) -> None:
    cfg = ServerConfig(
        api_key="k",
        data_dir=tmp_path,
        db_path=tmp_path / "jobs.sqlite",
        uploads_dir=tmp_path / "uploads",
        model_cache_dir=tmp_path / "models",
        retention_seconds=24 * 3600,
    )
    cfg.ensure_dirs()
    q = JobQueue(cfg.db_path)

    bad_audio = cfg.uploads_dir / "bad.opus"
    bad_audio.write_bytes(b"bad-audio")
    q.enqueue("j-err", str(bad_audio), now=1000.0)

    def failing_decode(_path: Path, _ffmpeg: str) -> np.ndarray:
        raise RuntimeError("corrupt audio")

    worker = TranscriptionWorker(cfg, q, decode_fn=failing_decode, mem_reader=lambda: 800)
    job = q.claim_next(now=1001.0)
    assert job is not None
    worker.process_job(job)

    assert not bad_audio.exists()
    rec = q.get("j-err")
    assert rec is not None and rec.status == "error"

    # Insert an expired done job and a fresh done job.
    q.enqueue("j-old", "/tmp/old.opus", now=100.0)
    q.mark_done("j-old", language="id", segments=[], now=100.0)

    q.enqueue("j-new", "/tmp/new.opus", now=90000.0)
    q.mark_done("j-new", language="id", segments=[], now=90000.0)

    pruned = q.prune_expired(retention_seconds=86400, now=90000.0)
    assert "j-old" in pruned
    assert q.get("j-old") is None
    assert q.get("j-new") is not None
