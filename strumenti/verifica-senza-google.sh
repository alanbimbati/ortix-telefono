#!/bin/bash
# Controlla che un APK e l'albero delle dipendenze della release non contengano servizi Google proprietari.
# Uso: strumenti/verifica-senza-google.sh file.apk [albero.txt]
set -u
APK=$1; ALBERO=${2:-}
SDK=${ANDROID_HOME:-$HOME/Android/Sdk}
PEZZI=$(find "$SDK/build-tools" -mindepth 1 -maxdepth 1 | sort -V | tail -1)
VIETATI='com[./]google[./](android[./](gms|play|vending)|firebase|mlkit)|com[./]android[./](vending|billingclient)'
T=$(mktemp -d); trap 'rm -r "$T"' EXIT
esito=0
unzip -q -j "$APK" 'classes*.dex' -d "$T"
# le stringhe del dex contengono tutti i nomi delle classi (Lcom/google/...;), anche quelle solo richiamate
cat "$T"/*.dex | strings -n 6 | grep -oE "($VIETATI)[A-Za-z0-9_/.\$]*" | sort -u > "$T/nomi"
grep '/' "$T/nomi" > "$T/classi"
# testi senza classe, per esempio il selettore di foto di AndroidX che prova anche l'azione di Google
grep -v '/' "$T/nomi" | sed 's/^/solo testo, nessuna classe: /'
"$PEZZI/aapt2" dump xmltree --file AndroidManifest.xml "$APK" > "$T/manifesto"
grep -E "$VIETATI" "$T/manifesto" > "$T/m"
unzip -l "$APK" | grep -iE 'gms|firebase|mlkit|play-services' > "$T/file"
for p in classi m file; do
  if [ -s "$T/$p" ]; then echo "TROVATO ($p):"; cat "$T/$p"; esito=1; else echo "$p: niente"; fi
done
# Internet serve solo per Syncthing su 127.0.0.1: si accetta soltanto insieme alla configurazione che blocca il resto
if grep -q 'android.permission.ACCESS_NETWORK_STATE' "$T/manifesto"; then echo "TROVATO: permesso sullo stato della rete"; esito=1; fi
if grep -q 'android.permission.INTERNET' "$T/manifesto"; then
  if grep -q 'networkSecurityConfig' "$T/manifesto"; then echo "permesso Internet: presente, con configurazione di rete limitata"; else echo "TROVATO: Internet senza limiti"; esito=1; fi
else echo "permesso Internet: assente"; fi
if [ -n "$ALBERO" ]; then
  if grep -E 'com\.google\.(android\.(gms|play)|firebase|mlkit)|com\.android\.billingclient' "$ALBERO"; then echo "TROVATO nell'albero"; esito=1; else echo "dipendenze: niente ($(grep -oE '[a-zA-Z0-9_.-]+:[a-zA-Z0-9_.-]+:[0-9][^ ]*' "$ALBERO" | sort -u | wc -l) librerie)"; fi
fi
exit $esito
