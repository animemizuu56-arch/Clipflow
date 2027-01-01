# Cloudflare Worker "Tanya ClipFlow"

Binding: `AI` (Workers AI) dan `LIMIT` (rate limit 10 permintaan per menit per IP). Tidak ada rahasia di kode maupun di APK.

Aplikasi tidak memanggil Worker ini langsung, melainkan lewat `supabase/functions/tanya` (domain yang sama dengan unduhan update). Rute: `/tanya` (obrolan) dan `/subtitle` (audio menjadi kata berwaktu, Whisper).
