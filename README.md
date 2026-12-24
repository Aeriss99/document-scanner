<p align="center"><img src="docs/logo.png" width="112" alt="Logo Document Scanner"></p>
<h1 align="center">Document Scanner</h1>

Aplikasi Android untuk mengubah foto dokumen jadi PDF yang bersih: kertas putih, bayangan hilang, warna logo dan cap tetap. Tanpa iklan, tanpa akun, dan tanpa izin internet. Tersedia dalam Bahasa Indonesia dan English.

![Rancangan tampilan](docs/desain.png)

*Gambar di atas adalah rancangan tampilan dengan data fiktif, bukan tangkapan layar aplikasi.*

## Fitur

- **Filter Murni:** menghapus bayangan dan warna kertas, dengan perbandingan sebelum/sesudah
- **Luruskan otomatis:** mencari tepi kertas, sudutnya bisa digeser manual
- **Scan KTP:** dua sisi di satu lembar A4 dengan ukuran asli, plus tulisan pengaman seperti "Hanya untuk daftar kos"
- **Rapikan:** potong, putar, hapus noda, tanda tangan
- **Dokumen:** banyak halaman, atur urutan, gabung, ganti nama, cari
- **Hasil:** PDF tiga pilihan ukuran, kata sandi (AES-128), JPG, cetak, bagikan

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
| `BandingView`, `CoretView`, `SudutView` | Tampilan yang bisa digeser dan dicoret |
| `Dokumen.java`, `TulisPdf.java` | Penyimpanan dan pembuat PDF |
| `res/values`, `res/values-in` | Teks English dan Indonesia |

Kodenya Java murni tanpa pustaka luar. Mesin scan bisa dicoba di laptop tanpa HP:

```bash
mkdir -p tes/kelas tes/hasil
javac -d tes/kelas src/io/github/aeriss99/docscanner/{Mesin,TulisPdf}.java tes/TesMesin.java
java -cp tes/kelas TesMesin foto.jpg tes/hasil
```

## Status

Versi 0.2, masih tahap percobaan. Foto diambil lewat aplikasi kamera HP. Belum ada: deteksi kertas langsung di kamera, OCR, dan mode buku.

## English

Android app that turns photos of documents into clean PDFs: white paper, no shadows, original logo and stamp colours. No ads, no account, no internet permission. To run it on Ubuntu, enable USB debugging on an Android 7+ phone, clone this repo and run `./pasang.sh`.

## Font

[Plus Jakarta Sans](https://github.com/tokotype/PlusJakartaSans), SIL Open Font License 1.1 (`assets/font/OFL.txt`).
