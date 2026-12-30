# Ortix Telefono: intento, criteri e funzioni

Nome provvisorio. Non esiste ancora un repo GitHub: questo documento fa da issue.

## Intento

Una sola app Android, in italiano, per telefonare e gestire i contatti, vicina nell'uso a Google Telefono e Google Contatti, con un blocco spam integrato e i dati in una cartella che Syncthing può sincronizzare. Non usa nome, logo o icone di Google.

## Base scelta

Fossify Phone, Contacts e Commons (GPL-3.0), riuniti in una sola app. Erano attivi a dicembre 2026, coprono già tastierino, registro, schermata di chiamata, due SIM e modifica completa dei contatti. Una schermata di chiamata nuova sarebbe stata la parte più rischiosa da scrivere da zero.
Considerato anche [SpamBlocker](https://github.com/aj3423/SpamBlocker) (MIT): molto ricco, ma 53 mila righe per una parte che qui serve piccola e verificabile. Il filtro è quindi nostro.

| Codice importato | Commit |
|---|---|
| [FossifyOrg/Phone](https://github.com/FossifyOrg/Phone) | `cb71730741ee1819efa389fdf8e0a83730db68cd` |
| [FossifyOrg/Contacts](https://github.com/FossifyOrg/Contacts) | `7776ddbe42bc2bac09d29232c7b771b711839369` |
| [FossifyOrg/commons](https://github.com/FossifyOrg/commons) | `dc33ebc5ed3c2871b670098d40f93b1f9a20c32d` |

Moduli: `app` (telefono e schermate nuove), `rubrica` (contatti), `commons`, `nucleo` (Kotlin puro: numeri, filtro, vCard, unione; è la parte coperta dai test automatici).

## Criteri di accettazione

1. Si imposta come app Telefono predefinita; riceve e fa chiamate, anche a schermo bloccato e dopo un riavvio.
2. Le chiamate di emergenza non passano da conferme, scelta SIM o blocchi. Dopo una chiamata di emergenza per un'ora non si blocca nulla.
3. Se il filtro sbaglia, manca un permesso o tarda più di 3 secondi, il telefono squilla.
4. Un contatto in rubrica non viene mai fermato da una regola generale: solo da un blocco esplicito su quel contatto.
5. Ogni chiamata fermata compare nel registro con il motivo e si sblocca con un tocco.
6. I contatti stanno nella rubrica di sistema e le altre app li vedono.
7. Una cartella vuota, mancante o senza permesso non toglie nessun contatto.
8. Le modifiche su due dispositivi si uniscono per campo; se lo stesso campo è diverso restano entrambe le versioni e sceglie l'utente.
9. Un contatto cancellato non riappare; una modifica che l'altro dispositivo non aveva visto prevale sulla cancellazione.
10. Il registro chiamate non si sincronizza finché l'utente non lo accende.
11. **Senza Google Play Services**: niente Play Services, Firebase, ML Kit, Play Core o Billing, nemmeno transitivi o nella release. Verifica sull'albero delle dipendenze della release, sull'APK finale (classi e manifesto) e su un emulatore AOSP senza Google.
12. Nessun dato verso Internet. Dalla 0.1.2 il permesso Internet c'è, solo per chiedere conferma a Syncthing sullo stesso telefono: vedi [Riconoscere Syncthing](SYNCTHING.md).
13. L'utente torna all'app Telefono precedente dalle Impostazioni.

## Funzioni di Google Telefono

| Funzione | Qui |
|---|---|
| Tastierino con ricerca T9 | Sì: nome (inizio di ogni parola) e numero |
| Preferiti, chiamata rapida | Sì |
| Registro chiamate, raggruppamento, ricerca | Sì |
| Chiamata in arrivo e in corso: muto, vivavoce, Bluetooth, tastierino, attesa | Sì |
| Seconda chiamata, scambio, conferenza | Sì, se la rete lo permette |
| Doppia SIM | Sì: scelta per chiamata o ricordata per numero |
| Rifiuta con SMS | Sì, quattro testi pronti o libero; l'SMS lo invia Android |
| Segreteria | Solo la chiamata alla segreteria dell'operatore, tenendo premuto 1 |
| Segreteria visiva | No: serve un accordo con l'operatore e il suo protocollo |
| ID chiamante e spam di Google | No: è un servizio di Google che riceve i numeri. Qui valgono rubrica, regole e liste sul telefono |
| Filtro chiamate con l'assistente vocale | No: è un servizio Google e l'audio della chiamata è riservato alle app di sistema |
| Registrazione delle chiamate | Dalla 0.1.5, solo dal microfono e spenta all'inizio: l'audio della linea richiede un permesso (`CAPTURE_AUDIO_OUTPUT`) riservato alle app di sistema. Vedi [0.1.5](ORTIX-103-0.1.5.md) |
| Attività vicine, chiamate verificate | No: dati e servizi di Google |
| Videochiamate dell'operatore | No in questa versione |

## Funzioni di Google Contatti

| Funzione | Qui |
|---|---|
| Più numeri, email, indirizzi, siti, date, note, foto | Sì |
| Gruppi, preferiti, ricerca | Sì |
| Unione dei doppioni | Sì, proposta e confermata a mano, nell'account Ortix |
| Import/export vCard | Sì: legge 2.1, 3.0 e 4.0, scrive 3.0 |
| Cestino | Sì, 90 giorni, quando la sincronizzazione è attiva |
| Sincronizzazione fra dispositivi | Con una cartella e Syncthing invece dell'account Google |
| Foto e dati presi dai profili Google | No: servizio di Google |
