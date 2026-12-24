#!/usr/bin/env bash
# Membuat DocumentScanner.apk dari kode sumber. Tidak butuh Android Studio.
set -euo pipefail
for a in aapt javac dalvik-exchange zipalign apksigner keytool; do
  command -v $a >/dev/null || { echo "Alat '$a' belum ada. Jalankan: ./pasang.sh --build"; exit 1; }
done
cd "$(dirname "$(readlink -f "$0")")"
SDK=/usr/lib/android-sdk/platforms/android-23/android.jar
[ -f "$SDK" ] || SDK=/usr/share/java/com.android.android-23.jar
K=build; rm -rf "$K"; mkdir -p "$K/gen" "$K/kelas"
echo "1/5 Menyusun tampilan"
aapt package -f -m -J "$K/gen" -M AndroidManifest.xml -S res -A assets -I "$SDK" -0 arsc -F "$K/mentah.apk"
echo "2/5 Mengompilasi kode"
javac -encoding UTF-8 -nowarn -Xlint:-options -source 8 -target 8 -bootclasspath "$SDK" -d "$K/kelas" $(find src "$K/gen" -name '*.java')
echo "3/5 Mengubah ke format Android"
dalvik-exchange --dex --min-sdk-version=24 --output="$K/classes.dex" "$K/kelas"
(cd "$K" && aapt add mentah.apk classes.dex >/dev/null)
echo "4/5 Merapikan"
zipalign -f -p 4 "$K/mentah.apk" "$K/rapi.apk"
echo "5/5 Menandatangani"
# Rilis resmi: RILIS_KS=/jalan/ke/kunci.jks RILIS_PASS=sandi ./build.sh (kunci rilis tidak pernah masuk repo).
if [ -n "${RILIS_KS:-}" ]; then
  apksigner sign --ks "$RILIS_KS" --ks-pass env:RILIS_PASS --key-pass env:RILIS_PASS --out DocumentScanner.apk "$K/rapi.apk"
  rm -f DocumentScanner.apk.idsig
  echo "Selesai (rilis): $(pwd)/DocumentScanner.apk"
  exit 0
fi
if [ ! -f kunci-tes.jks ]; then
  keytool -genkeypair -keystore kunci-tes.jks -storetype PKCS12 -storepass android -keypass android -alias tes -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Document Scanner Test" >/dev/null 2>&1
fi
apksigner sign --ks kunci-tes.jks --ks-pass pass:android --out DocumentScanner.apk "$K/rapi.apk"
rm -f DocumentScanner.apk.idsig
echo "Selesai: $(pwd)/DocumentScanner.apk"
