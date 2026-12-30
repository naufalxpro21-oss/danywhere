# Danywhere — Development Plan

**Tanggal:** 2026-12-30
**Sumber kebenaran:** `docs/PRD.md`, `docs/feature_list.json`, `docs/design/danywhere_design_system.md`, `docs/reference/hls-grab.py`
**Target repo:** GitHub public `danywhere` (folder `private/` dilarang ikut; author `Computindo <computindo@users.noreply.github.com>`)

---

## 1. Peta Ide & Arsitektur Sistem

```text
[HP Android — arm64-v8a, minSdk 31, targetSdk 35]
  ├── ui/         Compose + Material Icons + typography tokens
  │               Glass (Haze blur): HANYA bottom navbar, kartu input Home, bottom sheet
  │               FlatPanel (#12131E semi-transparan, NO blur): list item, chips, riwayat
  │               Aurora: statis (tanpa animasi kontinu)
  ├── download/   youtubedl-android (library + ffmpeg, fork junkfood02, useLegacyPackaging=true)
  │               MediaStore -> Download/Danywhere (folder dapat diganti)
  │               ForegroundService (dataSync) + penanganan timeout Android 15 (onTimeout)
  │               platform/ (isolated Threads extractor hasil spike REQ-015 + carousel REQ-016)
  ├── sniffer/    WebView shouldInterceptRequest + ServiceWorkerController
  │               Deduplikasi stream (.m3u8/.mp4) + capture UA/Referer/Cookie
  │               CurlParser (port hls-grab.py; buang Accept-Encoding)
  ├── transcribe/ Kompres audio lokal -> Opus mono 16 kHz ~32 kbps (ffmpeg)
  │               Upload + polling foreground service + backoff + simpan job_id
  │               Export Salin / TXT / SRT
  └── data/       Room (jobs, riwayat file & transkrip, antrean persisten)
                  DataStore (setelan non-rahasia; default server URL kosong)
                  Android Keystore (enkripsi API key server)
                  CookieManager -> Netscape temp file (difilter domain, auto-delete pasca pakai)
        │
        │  HTTPS ONLY (X-API-Key) — HANYA audio Opus <= 90 MB & JSON transkrip
        │  Video/sosmed/cookies TIDAK PERNAH lewat server
        ▼
[Server Transkrip — Native Python 3.12 (tanpa Docker)]
  ├── FastAPI     POST /v1/jobs (202 {job_id}), GET /v1/jobs/{id}, DELETE /v1/jobs/{id}, GET /v1/health
  │               Auth X-API-Key dari env (401 jika salah/kosong), batas upload 90 MB (413)
  ├── SQLite      Antrean 1 job sekaligus; job 'processing' otomatis di-requeue setelah restart
  ├── Worker      faster-whisper (model 'small', device=cpu, compute_type=int8, cpu_threads=4,
  │               vad_filter=True, bahasa otomatis)
  │               Decode audio via ffmpeg -> PCM float32 16 kHz mono (hindari PyAV 19 bug)
  │               HF_HUB_DISABLE_XET=1; cache model permanen
  │               Hard limit memori 1536 MB; abort jika MemAvailable < 100 MB selama 5 detik
  ├── Retensi     Hapus audio segera setelah selesai; hapus hasil setelah 24 jam;
  │               isi transkrip DILARANG masuk log
  └── Deploy      Bind localhost sesuai konfigurasi private; akses luar via HTTPS tunnel
```

---

## 2. Urutan Kerja & Gate Antar Tahap

| Tahap | Isi | Paralel | Exit Criteria |
|---|---|---|---|
| **0. Repo & CI Skeleton** | Init git, `.gitignore` ketat (`private/` diblokir), `LICENSE` GPL-3.0, GitHub Actions CI, `README.md` | Utama | 0 file `private/` di git tree; workflow CI terdaftar |
| **1. Slice 1 (Fondasi)** | `REQ-001`, `REQ-032`, `REQ-002`, `REQ-003`, `REQ-004` (3 SVG → **HOLD pilih pemilik**), `REQ-005` | Tunggal | CI `:app:assembleDebug :app:lintDebug :app:testDebugUnitTest` hijau; pemilik pilih logo |
| **2. Slice 2 + Slice 5** | App: `REQ-006..012` (`app/`) \| Server: `REQ-022..027` (`server/`) | Paralel (worktree) | Unit test Android + `pytest` hijau; deploy server + uji audio Indonesia ~5 mnt |
| **3. Slice 3 + Slice 4** | Share/Login/Platform: `REQ-013..017` \| Browser/Sniffer: `REQ-018..021` (spike dulu) | Paralel (worktree) | `CookieExportTest`, `StreamDetectorTest`, `CurlParserTest` hijau; tes manual HP |
| **4. Slice 6 (Transkrip di App)** | `REQ-028..031` + aktifkan tombol Transkrip di share sheet | Tunggal | `ServerSettingsTest`, `TranscriptionClientTest`, `SubtitleExporterTest` hijau; E2E |

---

## 3. Pembagian Worktree & Kepemilikan File

Shared files (`settings.gradle.kts`, `build.gradle.kts`, `app/build.gradle.kts`, `gradle/libs.versions.toml`, `AndroidManifest.xml`, navigasi utama, `docs/feature_list.json`, `.github/workflows/*`) hanya diubah di branch integrasi.

- Slice 1: scaffold Gradle, `ui/theme/`, `ui/components/`, `ui/home/`, `data/`, `docs/logo/`.
- Slice 2: `download/`, `ui/download/`, `ui/history/`, `ui/settings/`.
- Slice 3: `ui/share/`, `ui/login/`, `ui/onboarding/`, `download/platform/`.
- Slice 4: `ui/browser/`, `sniffer/`.
- Slice 5: `server/`.
- Slice 6: `transcribe/`, `ui/transcribe/`.

---

## 4. Rencana Spike

- **Spike A — Threads (`REQ-015`, SHOULD):** extractor terisolasi di `download/platform/threads/`; uji 2–3 URL publik; gagal wajib menghasilkan pesan jelas.
- **Spike B — Foto & Carousel (`REQ-016`, SHOULD):** uji Instagram carousel & TikTok photo slide per platform; output list `MediaItem` untuk grid 3 kolom + "Pilih semua".
- **Spike C — WebView Sniffer (`REQ-019`, `REQ-021`, MUST):** `shouldInterceptRequest` + `ServiceWorkerController`; filter `.m3u8`/`.mp4`, buang segmen `.ts`/`.m4s`/`.key`; tangkap UA/Referer/Cookie; angka pill == jumlah baris daftar.

---

## 5. Risiko & Mitigasi

- **OOM Server (`REQ-024`):** benchmark RAM nyata model `small int8` + audio 5 menit di server target; jika OOM konsisten, berhenti dan diskusikan (jangan ganti model sendiri).
- **Kebocoran data ke repo public:** audit `git ls-files` & `git grep` sebelum push; default server URL kosong; cookies/transkrip dilarang masuk log.
- **Release signing & PR fork (`REQ-032`):** job `android-release` hanya jalan pada `push` ke `main` / tag `v*`, tidak pada `pull_request`.
- **R8 + `youtubedl-android`:** `useLegacyPackaging = true`, ABI `arm64-v8a`, ProGuard keep rules.
- **Android 15 FGS timeout:** tangani `onTimeout` dan simpan status ke Room agar bisa dilanjutkan.
- **PyAV 19 + `faster-whisper 1.2.1`:** decode audio via `ffmpeg` subprocess ke PCM `float32` 16 kHz mono.

---

## 6. Rollback

- Tahap 0–1: revert commit / branch lokal.
- Server (Slice 5): hentikan proses server dan hapus entri watchdog tanpa menyentuh service lain.
- APK: gunakan keystore release tetap agar update/reinstall kompatibel.
