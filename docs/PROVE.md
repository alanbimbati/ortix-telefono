# Prove

24 dicembre 2026, versione 0.1.0 firmata. Solo contatti e numeri finti. Mai composto un numero di emergenza vero.

Emulatore `ortix_telefono_a`: Android 15 AOSP, senza Google Play services. Il PC non dava accesso a KVM, quindi girava in emulazione software, molto più lento di un telefono: i tempi visti qui non dicono nulla su un telefono vero.

## Automatiche

`./gradlew :nucleo:test`: 42 test, 0 falliti. Regole di blocco, numeri (+39, 0039, senza prefisso), vCard, unione, conflitti, cancellazioni, cartella vuota o sparita, file parziali, orologi sfasati, uso casuale su due dispositivi.

`strumenti/verifica-senza-google.sh`: nell'APK nessuna classe, voce di manifest o file di Google Play services, Firebase, ML Kit, Play Core o Billing; nessuna fra le 329 librerie; permesso Internet assente.

## Sull'emulatore, con chiamate simulate

| Prova | Esito |
|---|---|
| Richiesta di diventare app Telefono e ritorno alla precedente | Sì |
| Chiamata in arrivo: nome, risposta, muto, tastierino, attesa, chiusura | Sì |
| Seconda chiamata in uscita, scambio, chiusura di una sola | Sì |
| Schermo bloccato con PIN: squilla, si risponde, resta bloccato | Sì |
| Ricerca T9, scelta fra due numeri, cronologia | Sì |
| Risposta con SMS | La chiamata è rifiutata e il messaggio risulta inviato |
| Numero bloccato senza prefisso, chiamata con +39 e 0039 | Riconosciuto |
| Rifiuta | Nessuno squillo, avviso, registro con motivo |
| Silenzia / Segnala | Non suona / suona con «Possibile spam» |
| Prefisso 0844 | Rifiutato |
| Contatto in rubrica messo anche tra i bloccati | Squilla |
| «Fuori dalla rubrica: rifiuta» | Sconosciuto rifiutato, contatti passano |
| Emergenza **finta** dal nostro tastierino | Parte; Android affida la schermata al Telefono di sistema |
| Dopo l'emergenza finta, chiamate da sconosciuti | Passano per un'ora |
| Filtro troppo lento (sistema saturo dopo il riavvio) | Squilla |
| Riavvio, prima del primo sblocco | Risponde il Telefono di sistema, senza filtro |
| Riavvio, dopo lo sblocco e a sistema scarico | App e blocco attivi |
| Import vCard 2.1, 3.0 e 4.0, doppioni, esportazione, nuovo contatto | Sì, visibili nella rubrica di sistema |

## Sincronizzazione, app vera e secondo telefono finto

`SecondoTelefono.kt` usa lo stesso nucleo su una seconda cartella e imita Syncthing, conflitti compresi.

| Prova | Esito |
|---|---|
| Campi diversi cambiati sui due | Uniti; copia `.sync-conflict` tolta |
| Stessa nota cambiata sui due | L'app mostra entrambe e fa scegliere; la scelta arriva all'altro |
| A cancella, B aveva una modifica non vista | Il contatto torna con la modifica |
| B cancella | Sparisce anche su A, non riappare, si può ripristinare |
| File troncato | Contatto intatto, file riscritto |
| Cartella svuotata o sparita | Rubrica intatta, l'app lo spiega |
| Registro chiamate | Spento all'inizio, chiede conferma; spegnendolo il file viene tolto |

## Difetti trovati e corretti

- L'app non chiedeva di diventare quella predefinita.
- Al cambio di chiamata restava per qualche secondo il nome della precedente.
- La notifica di chiamata aspettava la lettura di tutta la rubrica; ora dopo un secondo mostra il numero.
- Mentre squillava diceva «Chiamata in corso».

## Non provato

- Telefono vero, rete vera, qualità dell'audio, consumo di batteria.
- **Doppia SIM**: la scelta della SIM viene da Fossify, qui non è stata provata.
- Bluetooth, auricolari, sensore di prossimità, segreteria.
- Seconda chiamata **in arrivo** e conferenza: il modem dell'emulatore non le consegna.
- Numero nascosto e regola «numeri esteri»: solo test automatici.
- Syncthing vero e permesso della cartella revocato dalle impostazioni (provata la cartella sparita).
- Rubriche grandi, altre versioni di Android, lettori di schermo.
- Quanto spam ferma nella realtà: non misurato.
