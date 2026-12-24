<p align="center"><img src="docs/logo.png" width="112" alt="Document Scanner logo"></p>
<h1 align="center">Document Scanner</h1>

<p align="center">
  Turn photos of documents and ID cards into clean PDFs and images, right on your Android phone.<br>
  No ads. No account. No internet permission.
</p>

<p align="center">
  <a href="https://github.com/Aeriss99/document-scanner/releases/latest/download/DocumentScanner.apk"><b>⬇ Download the APK</b></a>
  &nbsp;·&nbsp;
  <a href="https://github.com/Aeriss99/document-scanner/releases">All releases</a>
</p>

![Design preview](docs/desain.png)

*The picture above is the design mockup with made-up data, not a screenshot.*

## Install on Android

Requires Android 7.0 or newer.

1. On your phone, open the [download link](https://github.com/Aeriss99/document-scanner/releases/latest/download/DocumentScanner.apk) and download `DocumentScanner.apk`.
2. Open the downloaded file from your notifications or the **Files / Downloads** app.
3. If Android asks, allow your browser or file manager to **install unknown apps**, then go back and tap **Install**.
4. Open **Document Scanner** and allow camera access when asked.

To update, download the newest APK and install it over the old one. Your scans are kept.

> Google Play Protect may show a warning because the app is not from the Play Store. The app has no internet permission, so your documents never leave your phone.

## Features

- **Smart camera:** finds the edges of the paper or card, tells you what to fix ("move closer", "too dark", "blurry"), and takes the photo by itself once the picture is sharp
- **Auto crop:** keeps the whole object, including coloured parts like the header band of a card, and ignores notebook lines, shadows and table edges. An open book is cut at its fold
- **Clean filter:** white paper, no shadows, sharp text, and notebook lines kept. ID cards and coloured documents keep their real colours
- **Other filters:** Original, Grey and B and W
- **ID card mode:** front and back side by side on one page at the real card size (85.6 × 54 mm), with an optional watermark such as "For rental registration only"
- **Merge and compress:** PDFs or photos from your phone, or scans made in the app
- **Edit:** crop, rotate, remove marks, add a signature
- **Documents:** multiple pages, reorder, rename, search
- **Export:** PDF in three sizes, password-protected PDF (AES-128), print, or share as PDF, JPG, PNG, WEBP or SVG
- **Languages:** English and Bahasa Indonesia

## Privacy

Everything happens on your phone. The app does not request internet access, has no ads and no analytics, and does not need an account.

## Support the project

If Document Scanner helps you, please **star this repository** ⭐. It helps other people find it.

Made by **Aeriss99 (Lingga Ardyansyah)**: [GitHub](https://github.com/Aeriss99) · [Instagram @lingga_ardyansyh](https://instagram.com/lingga_ardyansyh)

## Known limitations

- No text recognition (OCR) yet
- PDFs merged or compressed from your phone are turned into images, so their text can no longer be selected

## For developers

The app is plain Java with no external libraries and no Android Studio. On Ubuntu with a phone connected over USB debugging:

```bash
git clone https://github.com/Aeriss99/document-scanner.git
cd document-scanner
./pasang.sh          # installs build tools with apt, builds the APK, installs it on the phone
./pasang.sh --build  # rebuild after changing the code
./build.sh           # only build DocumentScanner.apk
```

Builds made this way are signed with a local test key. Uninstall the release version first (`adb uninstall io.github.aeriss99.docscanner`) before installing your own build, and the other way round.

The scan engine can be tested on a computer without a phone:

```bash
mkdir -p tes/kelas tes/hasil
javac -d tes/kelas src/io/github/aeriss99/docscanner/{Mesin,TulisPdf}.java tes/TesMesin.java
java -cp tes/kelas TesMesin photo.jpg tes/hasil
```

| File | Contents |
|---|---|
| `Mesin.java` | Edge detection, perspective correction and filters |
| `Utama.java` | All screens |
| `Dasar.java` | Colours, buttons, language, background work |
| `KameraView.java` | Camera, live detection, guidance and auto capture |
| `BandingView`, `CoretView`, `SudutView` | Draggable before/after, drawing and corner views |
| `Dokumen.java`, `TulisPdf.java`, `Impor.java` | Storage, PDF and image export, import |
| `res/values`, `res/values-in` | English and Indonesian text |

## Font

[Plus Jakarta Sans](https://github.com/tokotype/PlusJakartaSans), SIL Open Font License 1.1 (`assets/font/OFL.txt`).
