---
name: clipflow-ai-video-studio
description: Gunakan saat mengerjakan ClipFlow, terutama Auto Video Editor (upload, potong jeda, format 9:16, subtitle, render FFmpeg), database Supabase, keamanan, PWA, atau UI-nya.
---

# ClipFlow AI Video Studio

## Proyek
- HTML, CSS, JavaScript statis tanpa build step, di Vercel (branch `main` = produksi).
- Supabase Auth dan Postgres, project ref `ywntfkkkghdzkgzpswch`.
- Tabel: `ideas`, `scripts`, `planner_events`, `analytics_metrics` (RLS per `user_id`).
- Bahasa antarmuka: Indonesia. Nama: ClipFlow. Tagline: Create smarter. Publish better.

## Alur kerja
1. Baca kode dan skema saat ini sebelum mengubah apa pun.
2. Kerjakan di branch terpisah. Gabung ke `main` hanya atas persetujuan pemilik.
3. Perubahan database berupa migrasi tambahan (tanpa drop, tanpa melemahkan RLS), ditinjau dulu.
4. Uji dengan file video sungguhan, lalu periksa hasilnya dengan `ffprobe`.
5. Laporkan apa yang sudah diuji dan apa yang belum.

## Pipeline editing
`upload -> validasi -> analisis -> pilih segmen -> subtitle -> render -> selesai`
- Status job disimpan di database; progres di UI hanya berasal dari status itu.
- Potong jeda: `silencedetect`, gabungkan bagian bersuara, beri bantalan 0,15 dtk.
- Vertikal: scale lalu crop tengah 1080x1920. Crop tengah bukan pelacakan wajah.
- Audio: `loudnorm`. Musik hanya dari pustaka berlisensi, dengan ducking `sidechaincompress`.
- Subtitle: transkripsi speech-to-text menjadi SRT/ASS, di area aman bawah.
- Prototipe teruji: `scripts/auto_cut.py input.mp4 output.mp4`.
- Deteksi jeda bukan pemahaman isi video. Jangan menyebutnya AI di UI.

## Arsitektur
- Render berat tidak di Vercel Functions; gunakan worker terpisah dengan antrean dan retry terbatas.
- File di bucket privat, path `user_id/job_id/...`, akses lewat signed URL.

## Standar keamanan
- Secret hanya di environment variable server. Frontend hanya publishable key.
- Server memverifikasi token pengguna dan kepemilikan job.
- Validasi file di server dari isinya (`ffprobe`), bukan ekstensi; batasi ukuran dan durasi.
- Jalankan FFmpeg dengan daftar argumen (bukan shell) dan batas waktu.
- Batasi pemakaian per pengguna; hapus file sementara setelah job selesai.
- Jangan mengaktifkan layanan berbayar tanpa persetujuan.

## Selesai berarti
`node --check` lolos, tanpa error konsol, isolasi antar-akun diuji, hasil unduhan bisa diputar, tidak ada overflow di 390px, PWA tetap bisa dipasang.
