# Ortix Telefono su Android 7.1 (0.1.8)

## Intento

Vedere la rubrica, e telefonare, anche su un telefono con Android 7.1 (API 25). Oggi l'app chiede Android 10. Sui telefoni nuovi non cambia niente.

## Criteri di accettazione

- `minSdk` 25; stesso pacchetto, stessa firma, stessi permessi, `versionCode` più alto.
- Su Android 7.1 l'app si installa, si apre, mostra la rubrica e ha la sua icona. Nessun arresto in rubrica, tastierino, impostazioni, antispam e sincronizzazione.
- Sotto Android 10 il telefono predefinito si sceglie con `TelecomManager`; il blocco spam resta.
- Lint (`NewApi`) senza errori.
- Su Android 10 e successivi il comportamento è quello della 0.1.7.

## Non si può provare

Chiamate vere sull'Android 7 di prova (lo si sta usando): restano da provare. La registrazione delle chiamate su Android 7 non è garantita.

# Cartella predefinita e due correzioni (stessa versione)

## Intento

La rubrica sta di default in `Ortix/Telefono`, condivisibile da Ortix (regola del 30 dicembre). Due difetti trovati provando la 0.1.7 con Ortix in emulatore.

## Criteri di accettazione

- Al primo avvio e dopo l'aggiornamento, senza cartella scelta, l'app propone `Ortix/Telefono` una volta; con Ortix basta la sua conferma, senza permessi nuovi. Senza Ortix resta la scelta di Android.
- Chi ha già una cartella resta com'è. I contatti degli altri account non si spostano da soli (si copiano da «Organizza contatti»).
- Un solo tocco su «Usa la cartella di Ortix»: al ritorno dalla conferma la cartella è presa. Annullando non cambia niente.
- Se Ortix toglie la cartella (anche con «Smetti di condividere»), l'app lo dice in parole semplici e con un tocco la riprende. La rubrica non si tocca.

- Sotto Android 10 il blocco spam non può «silenziare» una chiamata (Android non lo permette): quelle squillano; il rifiuto funziona.
