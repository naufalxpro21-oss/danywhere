from __future__ import annotations

import hmac
import logging
import os
import uuid
from contextlib import asynccontextmanager
from pathlib import Path
from typing import Any

from fastapi import Depends, FastAPI, File, Header, HTTPException, UploadFile, status

from .config import ServerConfig
from .queue import JobProcessingError, JobQueue
from .worker import TranscriptionWorker, safe_unlink

logger = logging.getLogger("danywhere.api")

ALLOWED_AUDIO_EXTENSIONS = {".opus", ".ogg", ".mp3", ".wav", ".m4a", ".flac", ".webm"}


def _default_start_worker() -> bool:
    raw = os.environ.get("DANYWHERE_START_WORKER", "true").strip().lower()
    return raw not in {"0", "false", "no", "off"}


def create_app(
    config: ServerConfig | None = None,
    worker_factory: Any = None,
    start_worker: bool = True,
) -> FastAPI:
    cfg = config or ServerConfig.from_env()
    cfg.ensure_dirs()
    queue = JobQueue(cfg.db_path)
    worker = (
        worker_factory(cfg, queue)
        if worker_factory is not None
        else TranscriptionWorker(cfg, queue)
    )

    @asynccontextmanager
    async def lifespan(_app: FastAPI):
        if start_worker:
            worker.start()
        try:
            yield
        finally:
            if start_worker:
                worker.stop()

    app = FastAPI(title="Danywhere Transcription Server", version="0.1.0", lifespan=lifespan)
    app.state.config = cfg
    app.state.queue = queue
    app.state.worker = worker

    def require_api_key(x_api_key: str | None = Header(default=None, alias="X-API-Key")) -> None:
        if not cfg.api_key or not x_api_key or not hmac.compare_digest(x_api_key, cfg.api_key):
            raise HTTPException(
                status_code=status.HTTP_401_UNAUTHORIZED,
                detail="Invalid or missing X-API-Key",
            )

    @app.get("/v1/health")
    def health() -> dict[str, Any]:
        return {
            "status": "ok",
            "model": cfg.model_name,
            "worker_memory_limit_mb": cfg.worker_memory_limit_mb,
        }

    @app.post("/v1/jobs", status_code=status.HTTP_202_ACCEPTED, dependencies=[Depends(require_api_key)])
    def create_job(file: UploadFile = File(...)) -> dict[str, str]:
        job_id = uuid.uuid4().hex
        raw_suffix = Path(file.filename or "audio.opus").suffix.lower()
        suffix = raw_suffix if raw_suffix else ".opus"
        if suffix not in ALLOWED_AUDIO_EXTENSIONS:
            file.file.close()
            raise HTTPException(
                status_code=status.HTTP_400_BAD_REQUEST,
                detail="Unsupported audio file extension",
            )
        dest = cfg.uploads_dir / f"{job_id}{suffix}"
        total = 0
        enqueued = False
        try:
            with dest.open("wb") as out:
                while True:
                    chunk = file.file.read(1024 * 1024)
                    if not chunk:
                        break
                    total += len(chunk)
                    if total > cfg.max_upload_bytes:
                        raise HTTPException(
                            status_code=status.HTTP_413_REQUEST_ENTITY_TOO_LARGE,
                            detail="Upload exceeds 90 MB limit",
                        )
                    out.write(chunk)

            if total == 0:
                raise HTTPException(
                    status_code=status.HTTP_400_BAD_REQUEST,
                    detail="Uploaded audio file is empty",
                )

            queue.enqueue(job_id=job_id, audio_path=str(dest))
            enqueued = True
        finally:
            file.file.close()
            if not enqueued:
                dest.unlink(missing_ok=True)

        logger.info("job_enqueued job_id=%s bytes=%d", job_id, total)
        return {"job_id": job_id}

    @app.get("/v1/jobs/{job_id}", dependencies=[Depends(require_api_key)])
    def get_job(job_id: str) -> dict[str, Any]:
        queue.prune_expired(cfg.retention_seconds)
        record = queue.get(job_id)
        if not record:
            raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Job not found")
        return record.to_api_dict()

    @app.delete("/v1/jobs/{job_id}", dependencies=[Depends(require_api_key)])
    def delete_job(job_id: str) -> dict[str, str]:
        try:
            deleted = queue.delete(job_id)
        except JobProcessingError:
            raise HTTPException(
                status_code=status.HTTP_409_CONFLICT,
                detail="Job is currently processing",
            )
        if not deleted:
            raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Job not found")
        safe_unlink(deleted.audio_path)
        logger.info("job_deleted job_id=%s", job_id)
        return {"status": "deleted"}

    return app


app = create_app(start_worker=_default_start_worker())
