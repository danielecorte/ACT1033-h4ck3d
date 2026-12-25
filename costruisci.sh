#!/bin/sh
# Compila l'app usando solo JDK e SDK Android già installati. Risultato: PannelloLED.apk
set -eu
cd "$(dirname "$0")"
SDK="${ANDROID_HOME:-$HOME/Android/Sdk}"
JAVA_HOME="${JAVA_HOME:-$HOME/.local/opt/jdk-17}"; export JAVA_HOME
PATH="$JAVA_HOME/bin:$PATH"; export PATH
BT="$SDK/build-tools/36.0.0"
JAR="$SDK/platforms/android-36/android.jar"
T=$(mktemp -d); trap 'rm -rf "$T"' EXIT

# La chiave serve per installare gli aggiornamenti sopra la versione precedente: conservarla.
CHIAVE="${CHIAVE:-chiave.jks}"; export PAROLA="${PAROLA:-android}"
[ -f "$CHIAVE" ] || keytool -genkeypair -keystore "$CHIAVE" -storepass:env PAROLA -alias app \
    -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Pannello LED"

"$BT/aapt2" compile --dir res -o "$T/res.zip"
"$BT/aapt2" link -I "$JAR" --manifest AndroidManifest.xml -A assets -o "$T/app.apk" \
    --min-sdk-version 33 --target-sdk-version 36 --version-code 15 --version-name 4.8 "$T/res.zip"
mkdir "$T/classi"
javac -Xlint:all,-options -source 17 -target 17 -cp "$JAR" -d "$T/classi" src/it/ledpanel/*.java
"$BT/d8" --release --min-api 33 --lib "$JAR" --output "$T" $(find "$T/classi" -name '*.class')
python3 -c 'import sys,zipfile; zipfile.ZipFile(sys.argv[1],"a",zipfile.ZIP_DEFLATED).write(sys.argv[2],"classes.dex")' \
    "$T/app.apk" "$T/classes.dex"
"$BT/zipalign" -f 4 "$T/app.apk" "$T/allineato.apk"
"$BT/apksigner" sign --ks "$CHIAVE" --ks-pass env:PAROLA --out PannelloLED.apk "$T/allineato.apk"
rm -f PannelloLED.apk.idsig
"$BT/apksigner" verify PannelloLED.apk
echo "Creato $(pwd)/PannelloLED.apk"
