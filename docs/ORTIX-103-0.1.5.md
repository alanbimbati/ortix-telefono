# ORTIX-103: doppioni, condivisione, registrazione e cartella Ortix (0.1.5)

Chiesta da Alan il 29 dicembre 2026. Base: la 0.1.4.

## Criteri di accettazione

1. Organizza contatti: un tasto unisce tutti i gruppi di doppioni, dopo conferma.
2. Sincronizzazione: un tasto condivide la rubrica con i dispositivi Syncthing; stato e conflitti stanno nella stessa schermata.
3. Le chiamate si possono registrare; i file stanno sotto la cartella Ortix.
4. La rubrica va di preferenza in `Ortix/Telefono`. Chi ha già scelto una cartella la tiene.

## Scelte e limiti

- Android non fa scrivere in una cartella senza il consenso dell'utente: «di default» è una proposta al primo avvio con il selettore già aperto su Ortix.
- Le registrazioni stanno in `Ortix/Registrazioni`, fuori dalla cartella della rubrica: condividere la rubrica non le manda a nessuno.
- La registrazione è spenta all'inizio. Un'app normale non può catturare l'audio della linea; durante una chiamata solo un servizio di accessibilità riceve il microfono ([documentazione Android](https://developer.android.com/media/platform/sharing-audio-input)). L'altra persona si sente, se si sente, attraverso il vivavoce.
- Il servizio di accessibilità è vuoto: non legge lo schermo.
- Nuovo permesso: `RECORD_AUDIO`, chiesto solo accendendo la registrazione.
- Chiamate di emergenza: mai registrate.
