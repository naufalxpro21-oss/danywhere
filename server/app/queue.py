from __future__ import annotations

import json
import sqlite3
import threading
import time
from contextlib import closing
from dataclasses import dataclass
from pathlib import Path
from typing import Any


class JobProcessingError(RuntimeError):
    """Raised when attempting to delete a job that is currently processing."""


@dataclass(frozen=True)
class JobRecord:
    job_id: str
    status: str
    progress: int
    language: str | None
    segments: list[dict[str, Any]]
    error: str | None
    audio_path: str | None
    created_at: float
    updated_at: float
    finished_at: float | None

    def to_api_dict(self) -> dict[str, Any]:
        return {
            "status": self.status,
            "progress": self.progress,
            "language": self.language,
            "segments": self.segments,
            "error": self.error,
        }


class JobQueue:
    """Thread-safe SQLite single-worker job queue."""

    def __init__(self, db_path: Path) -> None:
        self.db_path = db_path
        self._lock = threading.Lock()
        self.db_path.parent.mkdir(parents=True, exist_ok=True)
        self._init_db()

    def _connect(self, *, immediate: bool = False) -> sqlite3.Connection:
        isolation = None if immediate else ""
        conn = sqlite3.connect(str(self.db_path), timeout=30.0, isolation_level=isolation)
        conn.row_factory = sqlite3.Row
        return conn

    def _init_db(self) -> None:
        with self._lock, closing(self._connect()) as conn:
            conn.execute("PRAGMA journal_mode=WAL")
            conn.execute(
                """
                CREATE TABLE IF NOT EXISTS jobs (
                    job_id TEXT PRIMARY KEY,
                    status TEXT NOT NULL,
                    progress INTEGER NOT NULL DEFAULT 0,
                    language TEXT,
                    segments_json TEXT NOT NULL DEFAULT '[]',
                    error TEXT,
                    audio_path TEXT,
                    created_at REAL NOT NULL,
                    updated_at REAL NOT NULL,
                    finished_at REAL
                )
                """
            )
            conn.execute(
                "CREATE INDEX IF NOT EXISTS idx_jobs_status_created ON jobs (status, created_at)"
            )
            conn.commit()

    def _row_to_record(self, row: sqlite3.Row) -> JobRecord:
        return JobRecord(
            job_id=row["job_id"],
            status=row["status"],
            progress=int(row["progress"]),
            language=row["language"],
            segments=json.loads(row["segments_json"] or "[]"),
            error=row["error"],
            audio_path=row["audio_path"],
            created_at=float(row["created_at"]),
            updated_at=float(row["updated_at"]),
            finished_at=float(row["finished_at"]) if row["finished_at"] is not None else None,
        )

    def enqueue(self, job_id: str, audio_path: str, now: float | None = None) -> JobRecord:
        ts = time.time() if now is None else now
        with self._lock, closing(self._connect()) as conn:
            conn.execute(
                """
                INSERT INTO jobs (job_id, status, progress, segments_json, audio_path, created_at, updated_at)
                VALUES (?, 'queued', 0, '[]', ?, ?, ?)
                """,
                (job_id, audio_path, ts, ts),
            )
            conn.commit()
            row = conn.execute("SELECT * FROM jobs WHERE job_id = ?", (job_id,)).fetchone()
            return self._row_to_record(row)

    def get(self, job_id: str) -> JobRecord | None:
        with self._lock, closing(self._connect()) as conn:
            row = conn.execute("SELECT * FROM jobs WHERE job_id = ?", (job_id,)).fetchone()
            return self._row_to_record(row) if row else None

    def active_audio_paths(self) -> set[str]:
        with self._lock, closing(self._connect()) as conn:
            rows = conn.execute(
                "SELECT audio_path FROM jobs WHERE audio_path IS NOT NULL AND audio_path != ''"
            ).fetchall()
            return {str(Path(r["audio_path"]).resolve()) for r in rows}

    def delete(self, job_id: str) -> JobRecord | None:
        with self._lock, closing(self._connect(immediate=True)) as conn:
            conn.execute("BEGIN IMMEDIATE")
            try:
                row = conn.execute("SELECT * FROM jobs WHERE job_id = ?", (job_id,)).fetchone()
                if not row:
                    conn.execute("ROLLBACK")
                    return None
                if row["status"] == "processing":
                    conn.execute("ROLLBACK")
                    raise JobProcessingError(f"Job {job_id} is currently processing")
                record = self._row_to_record(row)
                conn.execute("DELETE FROM jobs WHERE job_id = ?", (job_id,))
                conn.execute("COMMIT")
                return record
            except Exception:
                if conn.in_transaction:
                    conn.execute("ROLLBACK")
                raise

    def requeue_stale_processing(self, now: float | None = None) -> int:
        """Reset any job left in 'processing' after server crash/restart back to 'queued'."""
        ts = time.time() if now is None else now
        with self._lock, closing(self._connect()) as conn:
            cur = conn.execute(
                """
                UPDATE jobs
                SET status = 'queued', progress = 0, error = NULL, updated_at = ?
                WHERE status = 'processing'
                """,
                (ts,),
            )
            conn.commit()
            return int(cur.rowcount)

    def claim_next(self, now: float | None = None) -> JobRecord | None:
        """Atomically claim the oldest queued job if no job is currently processing."""
        ts = time.time() if now is None else now
        with self._lock, closing(self._connect(immediate=True)) as conn:
            conn.execute("BEGIN IMMEDIATE")
            try:
                active = conn.execute(
                    "SELECT 1 FROM jobs WHERE status = 'processing' LIMIT 1"
                ).fetchone()
                if active:
                    conn.execute("ROLLBACK")
                    return None
                row = conn.execute(
                    "SELECT * FROM jobs WHERE status = 'queued' ORDER BY created_at ASC LIMIT 1"
                ).fetchone()
                if not row:
                    conn.execute("ROLLBACK")
                    return None
                conn.execute(
                    """
                    UPDATE jobs
                    SET status = 'processing', progress = 5, updated_at = ?
                    WHERE job_id = ?
                    """,
                    (ts, row["job_id"]),
                )
                updated = conn.execute(
                    "SELECT * FROM jobs WHERE job_id = ?", (row["job_id"],)
                ).fetchone()
                conn.execute("COMMIT")
                return self._row_to_record(updated)
            except Exception:
                if conn.in_transaction:
                    conn.execute("ROLLBACK")
                raise

    def update_progress(self, job_id: str, progress: int, now: float | None = None) -> None:
        ts = time.time() if now is None else now
        clamped = max(0, min(100, int(progress)))
        with self._lock, closing(self._connect()) as conn:
            conn.execute(
                "UPDATE jobs SET progress = ?, updated_at = ? WHERE job_id = ?",
                (clamped, ts, job_id),
            )
            conn.commit()

    def clear_audio_path(self, job_id: str) -> None:
        with self._lock, closing(self._connect()) as conn:
            conn.execute(
                "UPDATE jobs SET audio_path = NULL WHERE job_id = ?",
                (job_id,),
            )
            conn.commit()

    def mark_done(
        self,
        job_id: str,
        language: str | None,
        segments: list[dict[str, Any]],
        now: float | None = None,
    ) -> None:
        ts = time.time() if now is None else now
        with self._lock, closing(self._connect()) as conn:
            conn.execute(
                """
                UPDATE jobs
                SET status = 'done',
                    progress = 100,
                    language = ?,
                    segments_json = ?,
                    error = NULL,
                    updated_at = ?,
                    finished_at = ?
                WHERE job_id = ?
                """,
                (language, json.dumps(segments, ensure_ascii=False), ts, ts, job_id),
            )
            conn.commit()

    def mark_error(self, job_id: str, error: str, now: float | None = None) -> None:
        ts = time.time() if now is None else now
        with self._lock, closing(self._connect()) as conn:
            conn.execute(
                """
                UPDATE jobs
                SET status = 'error',
                    error = ?,
                    updated_at = ?,
                    finished_at = ?
                WHERE job_id = ?
                """,
                (error, ts, ts, job_id),
            )
            conn.commit()

    def prune_expired(self, retention_seconds: int, now: float | None = None) -> list[str]:
        """Delete finished ('done' or 'error') jobs older than retention_seconds."""
        ts = time.time() if now is None else now
        cutoff = ts - retention_seconds
        with self._lock, closing(self._connect()) as conn:
            rows = conn.execute(
                """
                SELECT job_id FROM jobs
                WHERE status IN ('done', 'error')
                  AND finished_at IS NOT NULL
                  AND finished_at <= ?
                """,
                (cutoff,),
            ).fetchall()
            ids = [r["job_id"] for r in rows]
            if ids:
                placeholders = ",".join("?" for _ in ids)
                conn.execute(f"DELETE FROM jobs WHERE job_id IN ({placeholders})", ids)
                conn.commit()
            return ids
