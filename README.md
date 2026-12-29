# Ortix Telefono

App Android libera per telefonate e rubrica, in italiano, con blocco spam sul telefono e dati sincronizzabili con Syncthing. Nome provvisorio. Non usa servizi Google. Il permesso Internet serve solo a parlare con Syncthing [sullo stesso telefono](docs/SYNCTHING.md).

**Opera modificata.** Deriva da [Fossify Phone](https://github.com/FossifyOrg/Phone), [Contacts](https://github.com/FossifyOrg/Contacts) e [commons](https://github.com/FossifyOrg/commons), a loro volta derivati da Simple Mobile Tools. Modifiche del 2026: le due app riunite in una, filtro antispam, sincronizzazione, chiamate di emergenza dirette. Fossify non risponde di questa versione. Crediti originali in `crediti/`.

Licenza: [GPL-3.0](LICENSE).

- [Intento, criteri e tabella delle funzioni](docs/INTENTO.md)
- [Blocco spam](docs/ANTISPAM.md)
- [Sincronizzazione](docs/SINCRONIA.md)
- [Riconoscere Syncthing](docs/SYNCTHING.md)
- [Impostazioni, colori e Ortix (0.1.4)](docs/ORTIX-103.md)
- [Manutenzione](docs/MANUTENZIONE.md)
- [Prove](docs/PROVE.md)

## Compilare

```
./gradlew :nucleo:test
./gradlew :app:assembleDebug
./gradlew :app:assembleRelease
```

La release si firma se esiste `~/.config/ortix-telefono/keystore.properties` (oppure il file indicato da `ORTIX_KEYSTORE_PROPERTIES`), con `keyAlias`, `keyPassword`, `storeFile`, `storePassword`. Chiave e password non stanno nel repo.
