# Danywhere Transcription Server

Native Python 3.12 FastAPI service running `faster-whisper` (`small`, CPU `int8`, `cpu_threads=4`, `vad_filter=True`).

## Environment Variables

| Variable | Default | Notes |
|---|---|---|
| `DANYWHERE_API_KEY` | *(required)* | Requests without matching `X-API-Key` return `401` |
| `DANYWHERE_DATA_DIR` | `./data` | SQLite queue, temporary uploads, model cache |
| `DANYWHERE_MODEL_CACHE` | `<data>/models` | Persistent Hugging Face model cache |
| `DANYWHERE_WHISPER_MODEL` | `small` | Do not swap without owner approval |
| `DANYWHERE_CPU_THREADS` | `4` | CPU threads for CTranslate2 |
| `DANYWHERE_MAX_UPLOAD_BYTES` | `94371840` | 90 MB limit (`413` above limit) |
| `DANYWHERE_RETENTION_SECONDS` | `86400` | 24-hour retention for finished results |
| `DANYWHERE_WORKER_MEM_LIMIT_MB` | `1536` | Process memory limit target |
| `DANYWHERE_MIN_MEM_AVAILABLE_MB` | `100` | Abort threshold when sustained for 5s |
| `HF_HUB_DISABLE_XET` | `1` | Set automatically at startup |

## Run (example)

```bash
export DANYWHERE_API_KEY="replace-with-random-secret"
export HF_HUB_DISABLE_XET=1
python3.12 -m uvicorn server.app.main:app --host 127.0.0.1 --port 8790
```

## Run Tests

```bash
pytest server/tests -v
```
