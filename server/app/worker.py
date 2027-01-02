from __future__ import annotations

import logging
import os
import subprocess
import threading
import time
from pathlib import Path
from typing import Any, Callable

import numpy as np

from .config import ServerConfig
from .queue import JobQueue, JobRecord

logger = logging.getLogger("danywhere.worker")


def read_mem_available_mb(meminfo_path: Path = Path("/proc/meminfo")) -> int | None:
    """Return Linux MemAvailable in MB, or None on platforms without /proc/meminfo."""
    try:
        for line in meminfo_path.read_text(encoding="utf-8").splitlines():
            if line.startswith("MemAvailable:"):
                parts = line.split()
                if len(parts) >= 2:
                    kb = int(parts[1])
                    return kb // 1024
    except (OSError, ValueError):
        return None
    return None


DEFAULT_FFMPEG_TIMEOUT_SECONDS = 120.0
DEFAULT_MAX_PCM_BYTES = 256 * 1024 * 1024  # ~68 min of 16kHz mono float32
DEFAULT_ORPHAN_MAX_AGE_SECONDS = 3600.0


def decode_audio_ffmpeg(
    audio_path: Path,
    ffmpeg_bin: str = "ffmpeg",
    *,
    timeout_seconds: float = DEFAULT_FFMPEG_TIMEOUT_SECONDS,
    max_pcm_bytes: int = DEFAULT_MAX_PCM_BYTES,
) -> np.ndarray:
    """Decode input audio to 16 kHz mono PCM float32 via ffmpeg subprocess.

    Avoids PyAV 19 incompatibility with faster-whisper 1.2.1.
    Enforces protocol allowlist, timeout, and maximum output byte size.
    """
    cmd = [
        ffmpeg_bin,
        "-nostdin",
        "-protocol_whitelist",
        "file",
        "-i",
        str(audio_path),
        "-f",
        "f32le",
        "-ac",
        "1",
        "-ar",
        "16000",
        "-",
    ]
    proc = subprocess.Popen(
        cmd,
        stdin=subprocess.DEVNULL,
        stdout=subprocess.PIPE,
        stderr=subprocess.PIPE,
    )
    stderr_chunks: list[bytes] = []
    stderr_total = 0

    def _drain_stderr() -> None:
        nonlocal stderr_total
        assert proc.stderr is not None
        while True:
            chunk = proc.stderr.read(4096)
            if not chunk:
                break
            if stderr_total < 8192:
                stderr_chunks.append(chunk)
                stderr_total += len(chunk)

    stderr_thread = threading.Thread(target=_drain_stderr, daemon=True)
    stderr_thread.start()

    pcm_buf = bytearray()
    timed_out = False
    deadline = time.monotonic() + timeout_seconds

    def _watchdog() -> None:
        nonlocal timed_out
        while proc.poll() is None:
            remaining = deadline - time.monotonic()
            if remaining <= 0:
                timed_out = True
                try:
                    proc.kill()
                except OSError:
                    pass
                return
            time.sleep(min(0.2, remaining))

    watchdog = threading.Thread(target=_watchdog, daemon=True)
    watchdog.start()

    try:
        assert proc.stdout is not None
        while True:
            chunk = proc.stdout.read(65536)
            if not chunk:
                break
            if len(pcm_buf) + len(chunk) > max_pcm_bytes:
                proc.kill()
                raise RuntimeError("Decoded audio exceeded maximum allowed RAM limit")
            pcm_buf.extend(chunk)
        rc = proc.wait(timeout=max(1.0, deadline - time.monotonic()))
    except subprocess.TimeoutExpired:
        timed_out = True
        proc.kill()
        proc.wait()
        raise RuntimeError(f"ffmpeg decode timed out after {timeout_seconds}s")
    finally:
        if proc.poll() is None:
            try:
                proc.kill()
                proc.wait(timeout=2.0)
            except (OSError, subprocess.TimeoutExpired):
                pass
        if proc.stdout is not None:
            proc.stdout.close()
        stderr_thread.join(timeout=2.0)
        if proc.stderr is not None:
            proc.stderr.close()

    if timed_out:
        raise RuntimeError(f"ffmpeg decode timed out after {timeout_seconds}s")
    if rc != 0:
        err_tail = b"".join(stderr_chunks).decode("utf-8", errors="replace")[-400:]
        raise RuntimeError(f"ffmpeg decode failed (rc={rc}): {err_tail}")
    if not pcm_buf:
        raise RuntimeError("ffmpeg produced empty audio output")
    return np.frombuffer(pcm_buf, dtype=np.float32)


def safe_unlink(path_str: str | None) -> None:
    if not path_str:
        return
    try:
        Path(path_str).unlink(missing_ok=True)
    except OSError:
        logger.warning("failed_to_remove_audio_file")


def sweep_orphan_uploads(
    uploads_dir: Path,
    active_paths: set[str],
    max_age_seconds: float = DEFAULT_ORPHAN_MAX_AGE_SECONDS,
    now: float | None = None,
) -> int:
    """Remove stale files in uploads_dir not referenced by any job row."""
    if not uploads_dir.exists():
        return 0
    ts = time.time() if now is None else now
    removed = 0
    for entry in uploads_dir.iterdir():
        if not entry.is_file():
            continue
        try:
            resolved = str(entry.resolve())
            if resolved in active_paths:
                continue
            age = ts - entry.stat().st_mtime
            if age >= max_age_seconds:
                entry.unlink(missing_ok=True)
                removed += 1
        except OSError:
            logger.warning("failed_to_sweep_orphan_upload")
    return removed


class LowMemoryGuard:
    """Triggers abort if MemAvailable stays below threshold continuously for grace_seconds."""

    def __init__(
        self,
        min_mem_available_mb: int,
        grace_seconds: float,
        reader: Callable[[], int | None] = read_mem_available_mb,
        clock: Callable[[], float] = time.monotonic,
    ) -> None:
        self.min_mem_available_mb = min_mem_available_mb
        self.grace_seconds = grace_seconds
        self.reader = reader
        self.clock = clock
        self._low_since: float | None = None

    def check(self) -> bool:
        """Return True if memory guard tripped (must abort)."""
        avail = self.reader()
        if avail is None:
            self._low_since = None
            return False
        if avail < self.min_mem_available_mb:
            now = self.clock()
            if self._low_since is None:
                self._low_since = now
            elif (now - self._low_since) >= self.grace_seconds:
                return True
        else:
            self._low_since = None
        return False


class WhisperEngine:
    """Lazy-loading faster-whisper CPU int8 engine."""

    def __init__(self, config: ServerConfig) -> None:
        self.config = config
        self._model = None

    def _load(self):
        if self._model is not None:
            return self._model
        os.environ.setdefault("HF_HUB_DISABLE_XET", "1")
        from faster_whisper import WhisperModel  # type: ignore[import-not-found]

        self.config.model_cache_dir.mkdir(parents=True, exist_ok=True)
        self._model = WhisperModel(
            self.config.model_name,
            device="cpu",
            compute_type="int8",
            cpu_threads=self.config.cpu_threads,
            download_root=str(self.config.model_cache_dir),
        )
        return self._model

    def transcribe(
        self,
        audio_pcm: np.ndarray,
        on_progress: Callable[[int], None] | None = None,
        should_abort: Callable[[], bool] | None = None,
    ) -> tuple[str | None, list[dict[str, Any]]]:
        model = self._load()
        duration = float(len(audio_pcm)) / 16000.0 if len(audio_pcm) else 1.0
        segments_iter, info = model.transcribe(
            audio_pcm,
            vad_filter=True,
            language=None,
        )
        out: list[dict[str, Any]] = []
        for seg in segments_iter:
            if should_abort and should_abort():
                raise MemoryError("Aborted: MemAvailable below threshold for 5 seconds")
            out.append(
                {
                    "start": round(float(seg.start), 2),
                    "end": round(float(seg.end), 2),
                    "text": seg.text.strip(),
                }
            )
            if on_progress and duration > 0:
                pct = min(98, max(10, int((float(seg.end) / duration) * 90) + 8))
                on_progress(pct)
        language = getattr(info, "language", None)
        return language, out


class TranscriptionWorker:
    """Single-threaded background worker processing one job at a time."""

    def __init__(
        self,
        config: ServerConfig,
        queue: JobQueue,
        decode_fn: Callable[[Path, str], np.ndarray] = decode_audio_ffmpeg,
        transcribe_fn: Callable[..., tuple[str | None, list[dict[str, Any]]]] | None = None,
        mem_reader: Callable[[], int | None] = read_mem_available_mb,
        poll_interval: float = 0.5,
    ) -> None:
        self.config = config
        self.queue = queue
        self.decode_fn = decode_fn
        self._engine = WhisperEngine(config)
        self.transcribe_fn = transcribe_fn or self._engine.transcribe
        self.mem_reader = mem_reader
        self.poll_interval = poll_interval
        self._stop_event = threading.Event()
        self._thread: threading.Thread | None = None

    def start(self) -> None:
        self.queue.requeue_stale_processing()
        self.queue.prune_expired(self.config.retention_seconds)
        sweep_orphan_uploads(self.config.uploads_dir, self.queue.active_audio_paths())
        if self._thread and self._thread.is_alive():
            return
        self._stop_event.clear()
        self._thread = threading.Thread(target=self._run_loop, name="danywhere-worker", daemon=True)
        self._thread.start()

    def stop(self, timeout: float = 5.0) -> None:
        self._stop_event.set()
        if self._thread:
            self._thread.join(timeout=timeout)

    def _run_loop(self) -> None:
        last_prune = time.monotonic()
        while not self._stop_event.is_set():
            now_mono = time.monotonic()
            if now_mono - last_prune >= 60.0:
                self.queue.prune_expired(self.config.retention_seconds)
                sweep_orphan_uploads(self.config.uploads_dir, self.queue.active_audio_paths())
                last_prune = now_mono

            job = self.queue.claim_next()
            if job is None:
                self._stop_event.wait(self.poll_interval)
                continue
            self.process_job(job)

    def process_job(self, job: JobRecord) -> None:
        audio_path = job.audio_path
        guard = LowMemoryGuard(
            min_mem_available_mb=self.config.min_mem_available_mb,
            grace_seconds=self.config.low_mem_grace_seconds,
            reader=self.mem_reader,
        )
        # Log job metadata ONLY — never log transcript text!
        logger.info("job_started job_id=%s", job.job_id)
        try:
            if not audio_path or not Path(audio_path).exists():
                raise FileNotFoundError("Uploaded audio file is missing")
            if guard.check():
                raise MemoryError("Low system memory before transcription")

            self.queue.update_progress(job.job_id, 10)
            audio_pcm = self.decode_fn(Path(audio_path), self.config.ffmpeg_bin)

            language, segments = self.transcribe_fn(
                audio_pcm,
                on_progress=lambda p: self.queue.update_progress(job.job_id, p),
                should_abort=guard.check,
            )
            self.queue.mark_done(job.job_id, language=language, segments=segments)
            logger.info(
                "job_done job_id=%s language=%s segment_count=%d",
                job.job_id,
                language,
                len(segments),
            )
        except Exception as exc:
            err_msg = str(exc) or exc.__class__.__name__
            self.queue.mark_error(job.job_id, error=err_msg[:300])
            logger.warning("job_failed job_id=%s error_type=%s", job.job_id, exc.__class__.__name__)
        finally:
            safe_unlink(audio_path)
            self.queue.clear_audio_path(job.job_id)
