from __future__ import annotations

import os
from dataclasses import dataclass
from pathlib import Path

MAX_UPLOAD_BYTES_DEFAULT = 90 * 1024 * 1024  # 90 MB
RETENTION_SECONDS_DEFAULT = 24 * 3600  # 24 hours
WORKER_MEMORY_LIMIT_MB_DEFAULT = 1536
MIN_MEM_AVAILABLE_MB_DEFAULT = 100
LOW_MEM_GRACE_SECONDS_DEFAULT = 5.0


@dataclass(frozen=True)
class ServerConfig:
    api_key: str
    data_dir: Path
    db_path: Path
    uploads_dir: Path
    model_cache_dir: Path
    model_name: str = "small"
    cpu_threads: int = 4
    max_upload_bytes: int = MAX_UPLOAD_BYTES_DEFAULT
    retention_seconds: int = RETENTION_SECONDS_DEFAULT
    worker_memory_limit_mb: int = WORKER_MEMORY_LIMIT_MB_DEFAULT
    min_mem_available_mb: int = MIN_MEM_AVAILABLE_MB_DEFAULT
    low_mem_grace_seconds: float = LOW_MEM_GRACE_SECONDS_DEFAULT
    ffmpeg_bin: str = "ffmpeg"

    @classmethod
    def from_env(cls, data_dir_override: Path | None = None) -> "ServerConfig":
        os.environ.setdefault("HF_HUB_DISABLE_XET", "1")
        data_dir = data_dir_override or Path(
            os.environ.get("DANYWHERE_DATA_DIR", "./data")
        )
        return cls(
            api_key=os.environ.get("DANYWHERE_API_KEY", ""),
            data_dir=data_dir,
            db_path=data_dir / "jobs.sqlite",
            uploads_dir=data_dir / "uploads",
            model_cache_dir=Path(
                os.environ.get("DANYWHERE_MODEL_CACHE", str(data_dir / "models"))
            ),
            model_name=os.environ.get("DANYWHERE_WHISPER_MODEL", "small"),
            cpu_threads=int(os.environ.get("DANYWHERE_CPU_THREADS", "4")),
            max_upload_bytes=int(
                os.environ.get("DANYWHERE_MAX_UPLOAD_BYTES", str(MAX_UPLOAD_BYTES_DEFAULT))
            ),
            retention_seconds=int(
                os.environ.get("DANYWHERE_RETENTION_SECONDS", str(RETENTION_SECONDS_DEFAULT))
            ),
            worker_memory_limit_mb=int(
                os.environ.get(
                    "DANYWHERE_WORKER_MEM_LIMIT_MB", str(WORKER_MEMORY_LIMIT_MB_DEFAULT)
                )
            ),
            min_mem_available_mb=int(
                os.environ.get(
                    "DANYWHERE_MIN_MEM_AVAILABLE_MB", str(MIN_MEM_AVAILABLE_MB_DEFAULT)
                )
            ),
            low_mem_grace_seconds=float(
                os.environ.get(
                    "DANYWHERE_LOW_MEM_GRACE_SECONDS", str(LOW_MEM_GRACE_SECONDS_DEFAULT)
                )
            ),
            ffmpeg_bin=os.environ.get("DANYWHERE_FFMPEG", "ffmpeg"),
        )

    def ensure_dirs(self) -> None:
        self.data_dir.mkdir(parents=True, exist_ok=True)
        self.uploads_dir.mkdir(parents=True, exist_ok=True)
        self.model_cache_dir.mkdir(parents=True, exist_ok=True)
