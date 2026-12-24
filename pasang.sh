#!/usr/bin/env bash
# Installer Document Scanner untuk Ubuntu.
#   ./pasang.sh           pasang ke HP (build dulu kalau APK belum ada)
#   ./pasang.sh --build   build ulang dari kode sumber, lalu pasang ke HP
#   tambahkan --layar     sekalian tampilkan layar HP di laptop
set -euo pipefail
cd "$(dirname "$(readlink -f "$0")")"
BUILD=0; LAYAR=0
for a in "$@"; do
  case "$a" in
    --build) BUILD=1;;
    --layar) LAYAR=1;;
    -h|--help) sed -n '2,5p' "$0"; exit 0;;
    *) echo "Opsi tidak dikenal: $a"; exit 1;;
  esac
done
if [ ! -f DocumentScanner.apk ]; then BUILD=1; fi
command -v apt-get >/dev/null || { echo "Installer ini khusus Ubuntu atau Debian."; exit 1; }

paket=(); perlu() { dpkg -s "$1" >/dev/null 2>&1 || paket+=("$1"); }
perlu adb; perlu android-sdk-platform-tools-common
if [ $LAYAR = 1 ]; then perlu scrcpy; fi
if [ $BUILD = 1 ]; then for p in default-jdk-headless aapt apksigner zipalign dalvik-exchange libandroid-23-java; do perlu "$p"; done; fi
if [ ${#paket[@]} -gt 0 ]; then
  echo "Memasang paket: ${paket[*]}"
  sudo apt-get update -qq
  sudo apt-get install -y "${paket[@]}"
fi

if [ $BUILD = 1 ]; then ./build.sh; fi
[ -f DocumentScanner.apk ] || { echo "DocumentScanner.apk tidak ada. Jalankan: ./pasang.sh --build"; exit 1; }

adb start-server >/dev/null 2>&1 || true
echo "Menunggu HP (sambungkan USB, nyalakan USB debugging, tekan Izinkan di HP)"
HP=""
for i in $(seq 1 60); do
  HP=$(adb devices | awk 'NR>1 && $2=="device"{print $1; exit}')
  [ -n "$HP" ] && break
  if [ "$i" = 5 ] && adb devices | grep -q unauthorized; then echo "HP terdeteksi. Buka kuncinya lalu tekan Izinkan."; fi
  sleep 2
done
if [ -z "$HP" ]; then
  echo "HP belum terdeteksi. Cek: kabel data (bukan kabel cas saja), USB debugging, lalu jalankan lagi."
  adb devices
  exit 1
fi

echo "Memasang ke HP $HP"
if ! hasil=$(adb -s "$HP" install -r DocumentScanner.apk 2>&1); then
  echo "$hasil"
  case "$hasil" in
    *UPDATE_INCOMPATIBLE*) echo "Versi lama memakai kunci lain. Hapus dulu dengan: adb uninstall io.github.aeriss99.docscanner (semua hasil scan di aplikasi ikut terhapus)";;
    *USER_RESTRICTED*) echo "Di HP Xiaomi, nyalakan juga 'Install via USB' di Opsi pengembang.";;
  esac
  exit 1
fi
adb -s "$HP" shell am start -n io.github.aeriss99.docscanner/.Utama >/dev/null
echo "Selesai. Document Scanner sudah terbuka di HP."
if [ $LAYAR = 1 ]; then scrcpy -s "$HP"; fi
