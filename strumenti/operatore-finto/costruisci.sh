#!/bin/bash
# Compila l'operatore finto senza Gradle. Uso: costruisci.sh <cartella di uscita>
set -e
Q=$(cd "$(dirname "$0")" && pwd); O=$1; mkdir -p "$O/classi"
S=${ANDROID_HOME:-$HOME/Android/Sdk}; B=$(ls -d "$S"/build-tools/* | tail -1); A=$(ls "$S"/platforms/android-3[5-9]*/android.jar | tail -1)
javac -nowarn -source 17 -target 17 -cp "$A" -d "$O/classi" "$Q"/*.java
"$B/d8" --min-api 29 --lib "$A" --output "$O" "$O"/classi/it/ortix/prova/operatore/*.class
"$B/aapt2" link -I "$A" --manifest "$Q/AndroidManifest.xml" -o "$O/base.apk"
(cd "$O" && zip -q base.apk classes.dex); "$B/zipalign" -f 4 "$O/base.apk" "$O/allineato.apk"
"$B/apksigner" sign --ks "$HOME/.android/debug.keystore" --ks-pass pass:android --out "$O/operatore-finto.apk" "$O/allineato.apk"
