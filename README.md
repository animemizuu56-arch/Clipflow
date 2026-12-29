# ClipFlow

**Create smarter. Publish better.**

ClipFlow adalah workspace untuk kreator video pendek yang ingin mengelola ide, naskah, jadwal publikasi, dan catatan performa dalam satu tempat.

## MVP v0.1

- Dashboard ringkasan aktivitas.
- Idea Studio: simpan, cari, edit, ubah status, dan hapus ide.
- Script Studio: tulis dan simpan naskah.
- Content Planner: kalender dan daftar jadwal.
- Content Library: pencarian ide dan naskah tersimpan.
- Analytics: pencatatan performa manual dan grafik sederhana.
- PWA: bisa dipasang di ponsel dan komputer, serta bisa dibuka saat offline.
- Auto Video Editor: potong jeda, preset, rasio, musik, dan ekspor MP4 dengan FFmpeg di perangkat.
- Ekspor dan hapus data lokal.

## Menjalankan secara lokal

Jalankan server statis dari root project, misalnya:

```bash
python -m http.server 8000
```

Lalu buka `http://localhost:8000`.

## Catatan data & keamanan

Versi awal ini menyimpan data di `localStorage` browser pada perangkat yang digunakan. Belum ada akun, database cloud, atau sinkronisasi lintas perangkat. Hindari menyimpan informasi sensitif dan jangan gunakan perangkat bersama. Untuk tahap berikutnya, autentikasi dan database perlu ditambahkan dengan aturan akses per pengguna (RLS).

Jangan pernah commit file `.env`, token, password, atau secret. Variabel publik frontend bukan tempat untuk menyimpan service-role keys.

## Stack

HTML, CSS, JavaScript, Web App Manifest, Service Worker. Dirancang mobile-first dan dapat di-host sebagai situs statis.
