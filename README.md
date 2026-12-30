# Danywhere

Personal Android app (sideload, `arm64-v8a`) to download video/audio directly on device and transcribe audio using a self-hosted `faster-whisper` server.

## Architecture

- **Android App (`app/`):** Kotlin, Jetpack Compose, Coroutines, Room, DataStore, OkHttp, Coil, `youtubedl-android` (`library` + `ffmpeg`), Haze blur. All extraction and media downloads happen locally on the device.
- **Transcription Server (`server/`):** Python 3.12, FastAPI, `faster-whisper` (`small`, CPU `int8`), SQLite single-worker queue, ffmpeg PCM decoding. Receives Opus audio only and returns timestamped transcript segments.
- **CI (`.github/workflows/ci.yml`):** Automated `pytest`, Android lint, unit tests, debug APK, and secret-guarded signed release APK builds.

## License

Licensed under **GNU General Public License v3.0** (`LICENSE`), matching `youtubedl-android`.

## Security Notes

- Never commit `private/`, keystores (`*.jks`, `*.keystore`), `.env`, cookies, server URLs, audio files, or transcripts.
- Server API key is stored encrypted using Android Keystore on the device and provided via environment variable on the server.
- Pull requests from forks never receive signing secrets.
