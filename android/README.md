# ClipFlow Android (native)

Aplikasi Android native: Kotlin, Jetpack Compose, dan Media3 Transformer. Tidak memakai WebView.

- Data: REST Supabase (tabel dan RLS yang sama dengan web), salinan lokal untuk mode tamu dan offline.
- Editor video: diproses di perangkat; potong jeda, rasio 9:16/1:1/16:9, preset, musik latar.
- Belum ada: subtitle otomatis (web juga belum), penajaman preset Educational, AI untuk Tanya ClipFlow (sambungkan lewat `Assistant`).
- Blur kaca butuh Android 12+, pembiasan lensa Android 13+.
- Penyamaan suara memakai penguatan RMS, bukan `loudnorm` seperti versi web.

## Rilis

GitHub Actions (`ClipFlow Android APK`) membangun APK bertanda tangan. Pertahankan application ID `com.affm.clipflow` dan kunci tanda tangan yang sama.

Pengguna APK WebView lama: data mode tamu tidak ikut pindah ke versi native. Ekspor atau masuk ke akun sebelum memperbarui.

## Menerbitkan pembaruan dalam aplikasi

1. Unduh artifact `ClipFlow-rilis` dari run Actions di `main`.
2. Di Supabase, Storage, bucket publik `releases`: unggah `ClipFlow.apk` dan `latest.json` (timpa yang lama).
3. Aplikasi menawarkan **Perbarui** bila `versionCode` lebih tinggi. Siapa pun yang punya tautan bisa mengunduh APK ini.
