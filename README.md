# Ortix Telefono

> **Fork modificato e non ufficiale di Fossify Phone, Contacts e commons** (GPL-3.0). Non è affiliato a FossifyOrg.
> *Modified, unofficial fork of Fossify Phone, Contacts and commons. [English summary](#english).*

App Android libera per telefonate e rubrica, in italiano, con blocco spam sul telefono e dati sincronizzabili con Syncthing. Non usa servizi Google. Il permesso Internet serve solo a parlare con Syncthing [sullo stesso telefono](docs/SYNCTHING.md).

**Opera modificata.** Deriva da [Fossify Phone](https://github.com/FossifyOrg/Phone), [Contacts](https://github.com/FossifyOrg/Contacts) e [commons](https://github.com/FossifyOrg/commons), a loro volta derivati da Simple Mobile Tools. Modifiche del 2026: le due app riunite in una, filtro antispam, sincronizzazione, chiamate di emergenza dirette. Fossify non risponde di questa versione. Crediti originali in `crediti/`.

Licenza: [GPL-3.0](LICENSE).

- [Intento, criteri e tabella delle funzioni](docs/INTENTO.md)
- [Blocco spam](docs/ANTISPAM.md)
- [Sincronizzazione](docs/SINCRONIA.md)
- [Riconoscere Syncthing](docs/SYNCTHING.md)
- [Impostazioni, colori e Ortix (0.1.4)](docs/ORTIX-103.md)
- [Doppioni, condivisione, registrazione e cartella Ortix (0.1.5)](docs/ORTIX-103-0.1.5.md)
- [Unisci tutti fra tutti gli account (0.1.6)](docs/ORTIX-103-0.1.6.md)
- [Stato di Syncthing da Ortix, contratto 2 (0.1.7)](docs/ORTIX-CONTRATTO-2.md)
- [Manutenzione](docs/MANUTENZIONE.md)
- [Prove](docs/PROVE.md)

## Compilare

```
./gradlew :nucleo:test
./gradlew :app:assembleDebug
./gradlew :app:assembleRelease
```

La release si firma se esiste `~/.config/ortix-telefono/keystore.properties` (oppure il file indicato da `ORTIX_KEYSTORE_PROPERTIES`), con `keyAlias`, `keyPassword`, `storeFile`, `storePassword`. Chiave e password non stanno nel repo.

## English
Ortix Telefono is a **modified, unofficial fork** of [Fossify Phone](https://github.com/FossifyOrg/Phone), [Contacts](https://github.com/FossifyOrg/Contacts)
and [commons](https://github.com/FossifyOrg/commons), themselves derived from Simple Mobile Tools. It is not affiliated with or endorsed by FossifyOrg;
please do not report its bugs to them. Original credits are in `crediti/`. Licensed under [GNU GPL 3.0](LICENSE).

Calls and contacts in one app, with an on-device spam filter whose rules you choose, and data that can be synced with Syncthing. No Google services.
Tested on an Android emulator only, with fake numbers.
