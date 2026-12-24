<p align="center"><img src="docs/logo.png" width="112" alt="Logo Document Scanner"></p>
<h1 align="center">Document Scanner</h1>

Aplikasi Android untuk mengubah foto dokumen jadi PDF yang bersih: kertas putih, bayangan hilang, warna logo dan cap tetap. Tanpa iklan, tanpa akun, dan tanpa izin internet. Tersedia dalam Bahasa Indonesia dan English.

![Rancangan tampilan](docs/desain.png)

*Gambar di atas adalah rancangan awal dengan data fiktif, bukan tangkapan layar aplikasi.*

## Fitur

- **Kamera otomatis:** mencari tepi kertas, memotret saat diam, lalu memotong dan meluruskan sendiri. Buku terbuka dipotong di lipatannya
- **Filter Murni:** menghapus bayangan tapi mempertahankan garis buku dan goresan tipis. Kartu dan dokumen berlatar warna (KTP, SIM, brosur) dikenali sendiri: bayangannya dihapus, warnanya tetap
- **Scan KTP:** PDF seukuran kartu asli (85,6 x 54 mm). Dua sisi disusun bersampingan dalam satu halaman, plus tulisan pengaman seperti "Hanya untuk daftar kos"
- **Gabung dan kompres:** PDF atau foto dari HP, maupun hasil scan di aplikasi
- **Rapikan:** potong, putar, hapus noda, tanda tangan
- **Dokumen:** banyak halaman, atur urutan, ganti nama, cari
- **Hasil:** PDF tiga pilihan ukuran, kata sandi (AES-128), cetak, bagikan sebagai PDF, JPG, PNG, WEBP atau SVG

## Jalankan di Ubuntu

Butuh HP Android 7 ke atas dan kabel data. Tidak perlu Android Studio.

1. Di HP, buka Setelan > Tentang ponsel dan ketuk **Nomor build** 7 kali.
2. Buka **Opsi pengembang**, nyalakan **USB debugging**. Di Xiaomi/Redmi/POCO, nyalakan juga **Install via USB**.
3. Sambungkan HP, lalu jalankan:

```bash
git clone https://github.com/Aeriss99/document-scanner.git
cd document-scanner
./pasang.sh
```

Script memasang paket yang kurang lewat `apt`, membuat APK, memasangnya ke HP, lalu membuka aplikasinya. Tekan **Izinkan** saat HP bertanya.

| Perintah | Fungsi |
|---|---|
| `./pasang.sh --build` | Build ulang setelah kode diubah, lalu pasang |
| `./pasang.sh --layar` | Tampilkan juga layar HP di laptop (scrcpy) |
| `./build.sh` | Hanya membuat `DocumentScanner.apk` |

### Kalau gagal

| Pesan | Solusi |
|---|---|
| HP belum terdeteksi | Ganti kabel atau port, ubah mode USB ke Transfer file |
| unauthorized | Buka kunci HP, tekan Izinkan |
| UPDATE_INCOMPATIBLE | `adb uninstall io.github.aeriss99.docscanner`, lalu pasang lagi. Hasil scan di aplikasi ikut terhapus |

## Isi kode

| File | Isi |
|---|---|
| `Mesin.java` | Deteksi tepi, pelurus perspektif, dan filter |
| `Utama.java` | Semua layar |
| `Dasar.java` | Warna, tombol, bahasa, kerja latar |
| `KameraView.java` | Kamera, deteksi langsung, potret otomatis |
| `BandingView`, `CoretView`, `SudutView` | Tampilan yang bisa digeser dan dicoret |
| `Dokumen.java`, `TulisPdf.java`, `Impor.java` | Penyimpanan, pembuat PDF, dan impor file |
| `res/values`, `res/values-in` | Teks English dan Indonesia |

Kodenya Java murni tanpa pustaka luar. Mesin scan bisa dicoba di laptop tanpa HP:

```bash
mkdir -p tes/kelas tes/hasil
javac -d tes/kelas src/io/github/aeriss99/docscanner/{Mesin,TulisPdf}.java tes/TesMesin.java
java -cp tes/kelas TesMesin foto.jpg tes/hasil
```

## Status

Versi 0.5, masih tahap percobaan. Belum ada OCR dan mode buku.

PDF dari HP yang digabung atau dikompres diubah jadi gambar, jadi teksnya tidak bisa disalin lagi.

## English

Android app that turns photos of documents into clean PDFs: white paper, no shadows, original logo and stamp colours. No ads, no account, no internet permission. To run it on Ubuntu, enable USB debugging on an Android 7+ phone, clone this repo and run `./pasang.sh`.

## Font

[Plus Jakarta Sans](https://github.com/tokotype/PlusJakartaSans), SIL Open Font License 1.1 (`assets/font/OFL.txt`).
