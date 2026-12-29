# Manutenzione

- Compilare e provare: `./gradlew :nucleo:test :commons:testDebugUnitTest :app:assembleRelease`, poi `strumenti/verifica-senza-google.sh <apk>`.
- JDK 17; Android SDK 36 (minimo 29). Versioni delle librerie in `gradle/libs.versions.toml`.
- Chiave di firma: fuori dal repo, percorsi in `~/.config/ortix-telefono/keystore.properties`.
- Novità da upstream: i commit di partenza di Fossify sono in [INTENTO.md](INTENTO.md). Il codice Ortix sta in `it/ortix/`; in `commons` sono modificati tema e colori (`colors_ortix.xml`, `OrtixTema.kt`).
- `app/src/main/kotlin/it/ortix/centro/CentroOrtix.kt` è copiato da Ortix File: si aggiorna copiandolo di nuovo.
- Punti fragili: ruolo di app Telefono, chiamate di emergenza, unione dei contatti, tema Material di Fossify.
