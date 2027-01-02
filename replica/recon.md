# Peta rujukan: editor gerak di Android (dari 8 tangkapan layar pemilik, 2 Jan 2027)

Cakupan: alur edit inti di ponsel. Untuk ClipFlow. Yang ditiru fungsi dan alurnya saja;
ikon, contoh gambar, teks, dan logo dibuat sendiri. Tangkapan layar tidak disimpan di repo.
Sumber: hanya tangkapan layar pemilik. Halaman bantuan dan toko aplikasi belum dibaca.

## Layar
| ID | layar | isi yang terlihat |
| --- | --- | --- |
| S01 | Beranda | templat, proyek terbaru, buat proyek baru |
| S02 | Lembar proyek baru | nama, rasio 16:9 9:16 4:5 1:1 4:3 bebas, resolusi, frame rate, warna latar |
| S03 | Editor | pratinjau, urungkan/ulangi/lompat/putar, penggaris waktu dengan penanda, lapisan dengan tombol mata, tombol tambah |
| S04 | Menu tambah | bentuk, media, audio, objek (kamera, nol), templat, gambar bebas, gambar vektor |
| S05 | Penjelajah efek | pilihan unggulan, terakhir dipakai, 12 kategori |
| S06 | Isi kategori | ubin 3 kolom bergambar contoh |
| S07 | Pengatur efek | nilai per parameter dengan penggaris, titik gerak per parameter, kurva, hapus |

## Alur
- F01 Proyek baru: S01 -> S02 -> S03
- F02 Tambah lapisan: S03 -> S04 -> S03
- F03 Pasang dan atur efek: S03 -> S05 -> S06 -> S07 (3 ketukan dari editor ke pengatur)
- F04 Gerakkan efek: S07, pasang titik di dua waktu

## Data (dugaan)
Proyek(rasio, resolusi, fps, latar) > Lapisan(jenis, mulai, selesai, tampak) > Efek(jenis, parameter, titik gerak).
ClipFlow sudah punya klip, lapisan teks/stiker/bentuk, dan tumpukan efek per klip.

## Tidak ditiru
Templat dan efek bermerek milik aplikasi asal, akun, dan langganan.

## Ukuran
L. Paling berat: efek pada tiap lapisan (bukan hanya klip video), bentuk 3D sungguhan, kamera.
