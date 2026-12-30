# PRD: Danywhere

## Executive Summary
**Project:** Danywhere, app Android pribadi (sideload, bukan Play Store).
**Purpose:** download video/audio dari sosmed dan web langsung ke HP, serta transkrip audio jadi teks lewat server Whisper milik sendiri.
**Success Criteria:** link dari TikTok, YouTube, Instagram, X, Facebook, Pinterest bisa di-download; proses tetap jalan saat app di background; transkrip bahasa Indonesia disetujui pemilik.
**Non-Goals:** iOS, multi-user, akun/registrasi, iklan, bypass DRM, ringkasan AI, model `large-v3-turbo`.

## Aturan Pengembangan
1. Kerjakan **satu slice per tahap**, berurutan. Jangan menambah fitur di luar slice.
2. Sebelum coding, tulis rencana file singkat.
3. `passes: true` di `docs/feature_list.json` hanya setelah verifikasi requirement itu lolos. Yang bertanda `manual` butuh konfirmasi pemilik.
4. Jangan melemahkan atau melewati test.
5. Sebelum merge, review `git diff` terhadap PRD ini.
6. Cek versi stabil terbaru tiap dependency dari sumber resmi, lalu pin. Jangan menebak versi.

## Repo dan Build
- **Repo GitHub public** (`danywhere`). Semua build APK lewat **GitHub Actions**.
- Repo public: **dilarang commit** folder `private/`, keystore, API key, URL server, cookies, audio, atau transkrip. Default URL server di app kosong.
- Lisensi repo mengikuti kewajiban `youtubedl-android` (GPL-3.0).
- Verifikasi Gradle/pytest dijalankan di CI; `passes: true` hanya kalau run CI hijau. Cek manual dilakukan pemilik dengan APK dari CI.
- **Plan dulu:** susun `docs/PLAN.md` (urutan, risiko, spike) sebelum coding.

### Pembagian Tahap
| Tahap | Paralel | Kepemilikan file |
|---|---|---|
| 1 | Slice 1 sendiri | seluruh fondasi |
| 2 | Slice 2 dan Slice 5 | `app/` vs `server/` |
| 3 | Slice 3 dan Slice 4 | `ui/share`, `ui/login`, `download/platform` vs `ui/browser`, `sniffer/` |
| 4 | Slice 6 | `transcribe/` |

## Arsitektur
- **App:** semua ekstraksi dan download terjadi di HP. File tidak lewat server.
- **Server:** hanya menerima audio dan mengembalikan teks. Tidak pernah mengakses sosmed.
- **Stack app:** Kotlin, Jetpack Compose, Coroutines, Room, DataStore, OkHttp, Coil, `youtubedl-android` (library + ffmpeg, fork `io.github.junkfood02`), library blur untuk glass (mis. Haze). minSdk 31, targetSdk stabil terbaru, ABI `arm64-v8a` saja, R8 aktif.
- **Lisensi:** cek lisensi `youtubedl-android` sebelum APK dibagikan ke orang lain.
- **Stack server:** Python 3.12, FastAPI, faster-whisper, SQLite. Native (tanpa Docker).
- **Struktur:** `app/` (`ui/`, `download/`, `sniffer/`, `transcribe/`, `data/`), `server/`, `docs/`.

## Desain (acuan: `docs/design/`)
- Ikuti `screen.png` tiap folder dan token di `danywhere_design_system.md`. `code.html` hanya acuan visual: **bangun ulang di Compose**, jangan dibungkus WebView.
- Folder `components/` yang disebut design system tidak ada. Abaikan.
- Glass + blur hanya di navbar, kartu input, bottom sheet. List pakai panel semi-transparan tanpa blur. Aurora statis.
- Semua teks UI bahasa Indonesia santai.
- Data di mockup (akun, judul, domain, URL server) cuma contoh. Jangan di-hardcode.
- Notifikasi pakai komponen standar Android, bukan meniru glass di mockup.
- Teks panjang di-ellipsis. Estimasi ukuran file disembunyikan kalau tidak tersedia.

---

# Slice 1: Fondasi
**Exclusions:** download, browser, transkrip.

**[REQ-001] Project dan build** (MUST)
- [ ] Project Compose sesuai stack; APK debug arm64 bisa di-install
Test: `./gradlew :app:assembleDebug :app:lintDebug`

**[REQ-032] CI GitHub Actions** (MUST)
- [ ] Workflow lint, unit test, `pytest`, dan build APK arm64 di tiap push/PR; APK jadi artifact; tag `v*` membuat Release
- [ ] APK release ditandatangani keystore tetap dari GitHub Secrets (supaya update bisa menimpa versi lama); pemilik diberi tahu cara menyimpannya
- [ ] PR dari fork tidak mendapat akses secret
Test: `manual: run hijau dan APK bisa di-install di HP`

**[REQ-002] Theme dan komponen glass** (MUST)
- [ ] Warna, font, radius dari design system; komponen GlassCard, GlassNavBar, GlassSheet, FlatPanel
- [ ] Scroll list tetap mulus di HP target
Test: `manual: bandingkan dengan screen.png di HP`

**[REQ-003] Navigasi dan Home statis** (MUST)
- [ ] 4 tab: Home, Browser, Riwayat, Setelan; Home sesuai mockup
Test: `manual: bandingkan dengan design/home_aurora_redesign`

**[REQ-004] Logo** (MUST)
- [ ] Buat 3 konsep SVG: aurora gradient + liquid glass di latar gelap, unsur huruf "D" dan panah download, terbaca di 48dp
- [ ] Berhenti dan tunggu pemilik memilih 1
- [ ] Turunkan jadi adaptive icon (foreground, background, monochrome) dan splash
Test: `manual: pemilik memilih konsep`

**[REQ-005] Penyimpanan data** (MUST)
- [ ] Room untuk job dan riwayat; DataStore untuk setelan
Test: `./gradlew :app:testDebugUnitTest --tests "*RepositoryTest"`

# Slice 2: Download Inti
**Exclusions:** share intent, login, carousel, Threads, browser.

**[REQ-006] Engine yt-dlp** (MUST)
- [ ] Init library + ffmpeg (`useLegacyPackaging = true`); ambil metadata dari URL
- [ ] YouTube dicoba tanpa login
Test: `manual: 1 link publik per platform (TikTok, YouTube, IG, X, FB, Pinterest), catat hasilnya`

**[REQ-007] Parsing link** (MUST)
- [ ] Ambil URL dari teks campuran; deteksi platform
Test: `./gradlew :app:testDebugUnitTest --tests "*LinkParserTest"`

**[REQ-008] Sheet Opsi Download** (MUST)
- [ ] 1080p/720p/480p/MP3 sesuai format yang benar-benar ada
Test: `./gradlew :app:testDebugUnitTest --tests "*FormatSelectorTest"`

**[REQ-009] Simpan ke HP** (MUST)
- [ ] Via MediaStore ke `Download/Danywhere`; folder bisa diganti; muncul di galeri
Test: `manual: file bisa dibuka dari galeri`

**[REQ-010] Background download** (MUST)
- [ ] Foreground service `dataSync`, notifikasi progres + Batal; selesai: Buka + Bagikan
- [ ] Jalan terus saat pindah app dan layar mati; tangani timeout service Android 15
- [ ] Antrean tersimpan; job terputus bisa dilanjut atau diulang
Test: `manual: download file besar, pindah app, matikan layar 5 menit`

**[REQ-011] Riwayat File dan progres Home** (MUST)
- [ ] Cari, status selesai/proses/gagal, Coba lagi, batal, empty state
Test: `./gradlew :app:testDebugUnitTest --tests "*HistoryViewModelTest"`

**[REQ-012] Update yt-dlp** (MUST)
- [ ] Tombol di Setelan menampilkan versi dan hasil update; gagal update tidak merusak versi lama
Test: `manual: jalankan update lalu download lagi`

# Slice 3: Share, Login, Platform Khusus
**Exclusions:** sniffer video, transkrip.

**[REQ-013] Share ke Danywhere** (MUST)
- [ ] `ACTION_SEND text/plain` membuka share sheet ringkas. Tombol Transkrip nonaktif sampai Slice 6
Test: `manual: share dari TikTok, YouTube, Instagram`

**[REQ-014] Login dan cookies** (MUST)
- [ ] Error butuh login membuka WebView di dalam app (IG, FB, Threads), hanya saat dibutuhkan
- [ ] CookieManager diubah ke format Netscape, difilter per domain, file sementara dihapus setelah dipakai
- [ ] Cookies tidak pernah dikirim ke server Danywhere atau ditulis ke log; Logout menghapusnya
Test: `./gradlew :app:testDebugUnitTest --tests "*CookieExportTest"`

**[REQ-015] Threads** (SHOULD)
- [ ] yt-dlp tidak punya extractor Threads: buat extractor sendiri yang terisolasi; lakukan spike dulu
- [ ] Gagal menghasilkan pesan jelas, bukan crash
Test: `manual: 1 post video Threads`

**[REQ-016] Foto dan carousel** (SHOULD)
- [ ] Spike per platform dulu (yt-dlp fokus video); grid pilih foto dan "Pilih semua"
Test: `manual: 1 carousel Instagram dan 1 slide TikTok`

**[REQ-017] Onboarding background** (MUST)
- [ ] Izin notifikasi; status baterai dicek otomatis; Autostart dan kunci recents pakai checkbox manual
- [ ] Intent HyperOS yang tidak tersedia jatuh ke halaman info app
Test: `manual: di POCO X7 Pro`

# Slice 4: Browser dan Sniffer
**Exclusions:** DRM, ad blocker, tab ganda, bookmark.

**[REQ-018] Browser internal** (MUST)
- [ ] Address bar, back, forward, reload, empty state
Test: `manual: buka 3 situs`

**[REQ-019] Deteksi stream** (MUST)
- [ ] `shouldInterceptRequest` + `ServiceWorkerController`; tangkap `.m3u8`/`.mp4` beserta User-Agent, Referer, cookies
- [ ] Deduplikasi; angka di pill sama dengan jumlah di daftar
Test: `./gradlew :app:testDebugUnitTest --tests "*StreamDetectorTest"`

**[REQ-020] Parser URL/cURL** (MUST)
- [ ] Port `docs/reference/hls-grab.py` (`normalize_curl`, `parse_curl`, penamaan file) ke Kotlin
- [ ] Semua kasus `selftest()` jadi unit test; header `Accept-Encoding` dibuang
Test: `./gradlew :app:testDebugUnitTest --tests "*CurlParserTest"`

**[REQ-021] Download stream** (MUST)
- [ ] HLS digabung ffmpeg `-c copy`, MP4 langsung; masuk antrean yang sama dengan REQ-010
- [ ] 401/403 menampilkan "Token kedaluwarsa, putar ulang videonya"
Test: `manual: 1 stream HLS dan 1 MP4`

# Slice 5: Server Transkrip
**Exclusions:** UI app, akun pengguna, `large-v3-turbo`.

Target: server Linux milik pemilik (detail di `private/server-ops.md`, jangan di-commit).

API (header `X-API-Key` wajib):
```text
POST   /v1/jobs        multipart "file" -> 202 {job_id}
GET    /v1/jobs/{id}   {status: queued|processing|done|error, progress, language, segments:[{start,end,text}], error}
DELETE /v1/jobs/{id}
GET    /v1/health
```

**[REQ-022] API dan autentikasi** (MUST)
- [ ] Key dari environment; tanpa key benar -> 401; upload di atas 90 MB -> 413
Test: `pytest server/tests/test_api.py`

**[REQ-023] Antrean** (MUST)
- [ ] SQLite, satu job sekaligus, job `processing` diulang setelah restart
Test: `pytest server/tests/test_queue.py`

**[REQ-024] Worker Whisper** (MUST)
- [ ] `small`, `device=cpu`, `compute_type=int8`, `cpu_threads=4`, `vad_filter=True`, bahasa otomatis
- [ ] Decode audio dengan ffmpeg ke PCM float32 16 kHz mono (PyAV 19 error dengan faster-whisper 1.2.1)
- [ ] `HF_HUB_DISABLE_XET=1`; model di-cache permanen
- [ ] Batas memori proses 1536 MB; abort kalau MemAvailable < 100 MB selama 5 detik
Test: `pytest server/tests/test_worker.py`

**[REQ-025] Retensi** (MUST)
- [ ] Audio dihapus setelah diproses; hasil dihapus setelah 24 jam; isi transkrip tidak masuk log
Test: `pytest server/tests/test_retention.py`

**[REQ-026] Deploy** (MUST)
- [ ] Deploy mengikuti `private/server-ops.md`; hidup lagi otomatis setelah mati
- [ ] Tanya pemilik sebelum mengubah konfigurasi tunnel
Test: `manual: health dari luar, lalu kill proses dan pastikan hidup lagi`

**[REQ-027] Uji akurasi Indonesia** (MUST)
- [ ] Transkrip audio Indonesia sekitar 5 menit dari pemilik; laporkan teks, durasi, puncak RAM
- [ ] Kalau pemilik tidak puas, berhenti dan diskusikan alternatif. Jangan ganti model sendiri
Test: `manual: persetujuan pemilik`

# Slice 6: Transkrip di App
**Exclusions:** ringkasan, terjemahan, edit teks.

**[REQ-028] Setelan server** (MUST)
- [ ] URL bisa diganti; API key dienkripsi dengan Android Keystore; Tes koneksi
Test: `./gradlew :app:testDebugUnitTest --tests "*ServerSettingsTest"`

**[REQ-029] Siapkan audio** (MUST)
- [ ] Dari link, share, atau file HP; kompres di HP ke Opus mono 16 kHz sekitar 32 kbps
Test: `manual: 1 link, 1 share, 1 file lokal`

**[REQ-030] Upload dan polling** (MUST)
- [ ] Upload di foreground service; polling berkala; retry dengan backoff saat server mati; notifikasi selesai
- [ ] `job_id` tersimpan sehingga bisa lanjut setelah app ditutup
Test: `./gradlew :app:testDebugUnitTest --tests "*TranscriptionClientTest"`

**[REQ-031] Layar proses, hasil, riwayat** (MUST)
- [ ] Sesuai mockup; Salin, Export TXT, Export SRT
Test: `./gradlew :app:testDebugUnitTest --tests "*SubtitleExporterTest"`

## Non-Functional
- Tidak ada secret di repo; tidak ada analytics.
- Server hanya diakses lewat HTTPS.
- Error selalu tampil sebagai pesan yang bisa dipahami, dengan opsi coba lagi.
