# ClipFlow Android

Editor video native (Kotlin, Jetpack Compose, Media3). Semua pemrosesan terjadi di ponsel.

## Fitur
- Proyek tersimpan otomatis, bisa dilanjutkan, ganti nama, hapus.
- Garis waktu: geser, pisah, pangkas, urutkan, gandakan, hapus, tambah klip, urungkan/ulangi.
- Buang jeda hening otomatis (berdasarkan volume suara).
- Kecepatan 0,5x sampai 3x, volume per klip, filter warna, zoom bertitik (keyframe).
- Efek jedag-jedug mengikuti ketukan, transisi, atur warna, putar dan cermin.
- Teks dan stiker: digeser/dicubit di layar, gaya 3D, mengikuti benda (pelacakan 2D).
- Teks, musik (bisa didengar dulu), ukuran 9:16, 4:5, 1:1, 16:9.
- Ekspor MP4 480p, 720p, 1080p ke galeri, lalu bagikan.
- Pembaruan dari dalam aplikasi.

## Build
GitHub Actions `ClipFlow Android APK` membangun APK bertanda tangan dan menjalankan tes di emulator.
Artefak `ClipFlow-release-apk` berisi APK; `ClipFlow-rilis` berisi APK dan `latest.json`
untuk diunggah ke bucket Supabase `releases`.

## Terbit
Push ke `editor-v2` atau `main` yang lolos tes otomatis diterbitkan lewat Edge Function `publish-release`.
Aplikasi terpasang menemukannya di Setelan, tombol Cek pembaruan.

## React Effect Studio

The editor embeds the repository-level `react-lab/` React module as a bundled local WebView asset. Android remains responsible for project storage, effect validation, preview, and export.

Local builds require Node.js 20+ and npm in addition to JDK 17 and the Android SDK. Gradle's `:app:preBuild` task runs `npm install`, builds the React app, and copies `react-lab/dist` into generated Android assets. No hosted website is required at runtime.

The WebView exposes only the versioned `effectStackChanged` bridge message. Android validates effect types and parameter ranges against `EffectCatalog` before saving them. Blur and Shake currently have native render implementations; other catalog effects remain stored until their renderers are implemented.
