# ClipFlow Android (native)

Aplikasi Android native: Kotlin, Jetpack Compose, dan Media3 Transformer. Tidak memakai WebView.

- Data: REST Supabase (tabel dan RLS yang sama dengan web), salinan lokal untuk mode tamu dan offline.
- Editor video: diproses di perangkat; potong jeda, rasio 9:16/1:1/16:9, preset, musik latar.
- Belum ada: subtitle otomatis (web juga belum), efek blur kaca dan lensa mainan di halaman gaya, pendalaman tajam preset Educational.
- Penyamaan suara memakai penguatan RMS, bukan `loudnorm` seperti versi web.

## Rilis

GitHub Actions (`ClipFlow Android APK`) membangun APK bertanda tangan. Pertahankan application ID `com.affm.clipflow` dan kunci tanda tangan yang sama.

Pengguna APK WebView lama: data mode tamu tidak ikut pindah ke versi native. Ekspor atau masuk ke akun sebelum memperbarui.
