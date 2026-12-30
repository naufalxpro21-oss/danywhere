from __future__ import annotations

from pathlib import Path

from server.app.queue import JobQueue


def test_single_worker_queue_and_requeue_on_restart(tmp_path: Path) -> None:
    q = JobQueue(tmp_path / "jobs.sqlite")
    q.enqueue("j1", "/tmp/a.opus", now=10.0)
    q.enqueue("j2", "/tmp/b.opus", now=20.0)

    first = q.claim_next(now=25.0)
    assert first is not None and first.job_id == "j1"
    assert first.status == "processing"

    # Second claim must return None while j1 is processing.
    assert q.claim_next(now=26.0) is None

    # Simulate restart: processing job returns to queued.
    requeued = q.requeue_stale_processing(now=30.0)
    assert requeued == 1

    again = q.claim_next(now=31.0)
    assert again is not None and again.job_id == "j1"
    assert again.status == "processing"
    assert again.progress == 5

    q.mark_done("j1", language="id", segments=[{"start": 0.0, "end": 1.2, "text": "halo"}], now=40.0)
    second = q.claim_next(now=41.0)
    assert second is not None and second.job_id == "j2"
