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
