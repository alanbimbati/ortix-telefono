# Prove

24, 25 e 26 dicembre 2026, versioni 0.1.0, 0.1.1, 0.1.2 e 0.1.3 firmate. Solo contatti e numeri finti. Mai composto un numero di emergenza vero.

Emulatore `ortix_telefono_a`: Android 15 AOSP, senza Google Play services. Le tabelle «chiamate simulate» e «sincronizzazione» sono della 0.1.0, senza KVM. Chiamate multiple, conferenza e rubrica grande sono della 0.1.1, con KVM. I tempi non valgono per un telefono vero.

## Automatiche

`./gradlew :nucleo:test`: 54 test, 0 falliti. Regole di blocco, numeri (+39, 0039, senza prefisso), vCard, unione, conflitti, cancellazioni, cartella vuota o sparita, file parziali, orologi sfasati, scelta della chiamata in primo piano, file invariati non riletti, uso casuale su due dispositivi.

`strumenti/verifica-senza-google.sh`: nell'APK nessuna classe, voce di manifest o file di Google Play services, Firebase, ML Kit, Play Core o Billing; nessuna fra le 329 librerie; permesso Internet assente fino alla 0.1.1. Dalla 0.1.2 c'è, limitato dalla configurazione di rete: vedi [SYNCTHING.md](SYNCTHING.md).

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

## Più chiamate insieme (0.1.1)

Il modem dell'emulatore consegna una sola chiamata in arrivo. `strumenti/operatore-finto` è un'app di prova che fa da operatore e passa dal vero sistema Telecom di Android.

| Prova | Esito |
|---|---|
| Seconda chiamata in arrivo durante una in corso | Squilla in primo piano; rispondendo, la prima va in attesa |
| Scambio | Nomi e tempi giusti |
| Unione in conferenza, elenco dei partecipanti, separazione | Sì |
| Terza chiamata con due già aperte, rifiutata | Le altre due restano |
| Chiusura di una sola, poi dell'ultima | Resta l'altra, poi si chiude la schermata |

Schermate 39, 40 e 41 (e 42 per la sincronizzazione in corso) in `docs/schermate`.

## Rubrica grande: 3004 contatti finti, 300 con foto

| Prova | Esito |
|---|---|
| Avvio a freddo | Circa 3 secondi, con una compilazione in corso sul PC |
| Ricerca T9 | Trova i contatti giusti |
| Chiamata da un contatto, app chiusa | Nome e foto nell'avviso |
| Importare 3000 contatti da un file | Circa 4 minuti, con avanzamento. Il collo di bottiglia è la rubrica di Android |
| Scrivere i file nella cartella vuota | Circa 10 al secondo, cinque minuti in tutto |
| Primo giro, con tutti i file da leggere | Oltre 3 minuti |
| Giro senza novità | Circa 24 secondi; prima ne servivano oltre 120 solo per rileggere i file |
| Telefono nuovo che riprende i contatti dalla cartella | 3004 su 3004, nessun doppione, anche interrompendolo a metà con un aggiornamento dell'app. **Lento**: circa 6 contatti al secondo, una decina di minuti; se si interrompe rilegge prima tutti i file |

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

## Syncthing (0.1.2)

Sull'emulatore, con Syncthing-Fork 2.2.0.2 vero e un secondo Syncthing 2.1.7 di prova sul PC. Solo dati finti.

| Prova | Esito |
|---|---|
| Aggiornamento dalla 0.1.1 e installazione da zero | Riuscite, stessa firma |
| Cartella senza segnale | «Non collegata», con la guida |
| Syncthing non installato | Lo dice e offre la pagina di Syncthing-Fork |
| Cartella con segnale, senza chiave | «Collegata a Syncthing», mai verde |
| Segnale nella cartella superiore | Trovato dopo il consenso di Android |
| Chiave copiata da Syncthing-Fork e incollata | «Aggiornata su NAS di prova»; appunti svuotati |
| Chiave da un'esportazione (file finto con la chiave vera di prova) | Chiede conferma, poi si collega |
| Chiave errata | Rifiutata, con spiegazione; resta «Collegata a Syncthing» |
| File appena scritto | «In sincronizzazione», poi «Aggiornata» |
| Altro dispositivo spento, modifica in attesa | «In sincronizzazione: manca un elemento», con data dell'ultimo contatto |
| Syncthing fermato, poi riacceso | «Syncthing spento o non raggiungibile», poi «Aggiornata» |
| Segnale solo in alto, con la chiave ma senza consenso per quella cartella | «Aggiornata su NAS di prova» |
| Contatto aggiunto sul PC | Arriva nell'elenco del telefono |
| Cancellazione della chiave | Torna «Collegata a Syncthing» |
| Chiave cercata nel log, nei dati dell'app e nella cartella sincronizzata | Assente |
| Cattura dello schermo dove si inserisce la chiave | Nera |

Sul PC, con due Syncthing veri e il codice dell'app: certificato cambiato, la chiave non parte; cartella non seguita, «Non collegata».

## Icona e avviso (0.1.3)

- «Era aggiornato all'ultimo contatto» ora ha accanto l'avviso sui file ignorati, una volta sola. Provato con i test automatici, non rivisto sullo schermo.
- Icona nuova, a tema da Android 13: vista nell'elenco app, a tema in chiaro e in scuro, e nella schermata d'avvio.
- Aggiornamento dalla 0.1.2 sull'emulatore: stesso certificato, nessun file di dati cambiato, numero bloccato ancora presente. Nessun arresto anomalo.
- Test automatici: 54, 0 falliti. Nessun servizio Google.

## Impostazioni, colori e Ortix (0.1.4, 29 dicembre 2026)

Criteri in [ORTIX-103.md](ORTIX-103.md). Due emulatori propri Android 15 x86_64: AOSP senza Google per aggiornamento e installazione; con servizi Google (solo per tradurre le librerie ARM) per l'app Ortix 0.6.0. Solo dati finti.

| Prova | Esito |
|---|---|
| Test automatici: `nucleo` 58, `commons` 2 | 0 falliti |
| APK: stesso certificato della 0.1.3, stessi permessi, nessun servizio Google | Sì |
| Aggiornamento dalla 0.1.3 con 3 contatti, un numero bloccato, due interruttori cambiati, cartella e chiave | Preferenze, regole, chiave e file conservati |
| Chiave già configurata, con un Syncthing 2.1.7 di prova sul PC | Dopo l'aggiornamento dà lo stesso stato di prima, senza reinserirla |
| Chi non aveva scelto un tema | Passa ai colori Ortix, chiaro e scuro |
| Chi aveva scelto «Scuro» | Colori identici a prima |
| Impostazioni: voci principali e «Avanzate», tutte scorse | Raggiungibili |
| Installazione pulita senza Ortix | Si avvia, diventa app Telefono, schermata di sincronizzazione senza voci Ortix |
| Ortix 0.6.0 vera: riconoscimento, richiesta della cartella, conferma, scelta, stato «Non collegata», schermata di condivisione | Sì |

### Chiamate simulate e ripetizione sulla build finale (29 dicembre, sera)

Con «gsm call» della console dell'emulatore, app Telefono predefinita, solo numeri finti (`0000000001`-`0000000099`), in chiaro e in scuro.

| Prova | Chiaro | Scuro |
|---|---|---|
| In arrivo a schermo sbloccato: avviso con nome, Rispondi dall'avviso | Sì | Sì |
| Rifiuta dall'avviso | Sì | Sì |
| Chiudi dalla schermata di chiamata e dall'avviso «Chiamata in corso» | Sì | Sì |
| In uscita dal tastierino dell'app, schermata di chiamata, chiusura | Sì | Sì |
| In arrivo a schermo bloccato con PIN: schermata intera, risposta a scorrimento, il telefono resta bloccato | Sì | rifiuto e risposta a scorrimento |
| Numero bloccato da una regola | Rifiutato, avviso «Chiamata bloccata» | Rifiutato |
| Numero in rubrica | Squilla con il nome | Squilla con il nome |
| Sconosciuto che riattacca | Avviso di chiamata persa (lo mostra Android) | Sì |
| Pulsanti e testi di avviso, schermata di chiamata, tastierino in chiamata | Si leggono | Si leggono |

Ripetute sulla build finale anche: aggiornamento dalla 0.1.3 (preferenze, regole, chiave, contatti e file identici; chiave ancora valida), tema «Scuro» scelto nella 0.1.3 (identico), installazione pulita (diventa app Telefono, risponde a una chiamata), Ortix 0.6.0 vera (riconoscimento, cartella assegnata, «Non collegata», schermata di condivisione), voci delle impostazioni e di «Personalizza l'aspetto».

Non provato: stati «Aggiornata», «In sincronizzazione», «Collegata», «Spento» ricevuti da Ortix (il suo motore ARM non parte su emulatore x86: coperti solo dai test automatici); telefono vero e chiamate vere; audio, vivavoce e sensore di prossimità; Android 10-14; `Ortix` con una cartella diversa da quella già scelta. L'avviso di chiamata persa è quello di Android, non dell'app.

![impostazioni](schermate/43-impostazioni.png)
![chiaro](schermate/44-colori-chiaro.png)
![scuro](schermate/45-colori-scuro.png)
![Ortix](schermate/46-cartella-ortix.png)
![chiamata, chiaro](schermate/47-chiamata-chiaro.png)
![chiamata, scuro](schermate/48-chiamata-scuro.png)

## Doppioni, conflitti, cartella Ortix e registrazione (0.1.5, 29 dicembre 2026)

Emulatore Android 15 (AOSP, API 35), solo contatti e numeri finti. Test automatici e build release riusciti.

- Al primo avvio compare la proposta della cartella; scelta «Ortix», i contatti vanno in `Ortix/Telefono`.
- Quattro contatti finti, due coppie di doppioni: «Unisci tutti» ne lascia due.
- Copia `.sync-conflict` scritta a mano con un nome diverso: il conflitto compare, si sceglie la versione, sparisce anche dal file.
- «Condividi la rubrica» senza Ortix e senza Syncthing apre la guida.
- Registrazione accesa: chiamata simulata, file `.m4a` in `Ortix/Registrazioni`, ascolto e cancellazione. Spenta: nessun file.
- Aggiornamento dalla 0.1.4 con un'altra cartella già scelta: resta quella, nessuna proposta.
- Tema scuro della schermata di registrazione.

Non provato: **l'audio registrato** (l'emulatore non dice se su un telefono vero si sentono le due voci), Android 16, l'accensione del servizio di accessibilità toccando lo schermo (qui acceso con `adb`), il blocco delle «impostazioni con restrizioni», la condivisione attraverso l'app Ortix e con un secondo dispositivo.

## «Unisci tutti» fra tutti gli account (0.1.6, 29 dicembre 2026)

Emulatore Android 15 (AOSP, API 35). 11 contatti finti in quattro posti (telefono, SIM, un account «lavoro», WhatsApp), scritti con `content insert`: stessa persona con numero senza prefisso, con +39 e con 0039, nome in maiuscolo, invertito, tagliato, con accento. Test automatici e build release riusciti.

- Scheda Contatti: avviso «Hai 7 contatti doppi — Unisci tutti». Menu ⋮: «Unisci tutti i doppioni».
- Conferma «Unire 7 contatti in 3?» con i nomi; dopo, 3 contatti nell'account Ortix con tutti i numeri e le email, i 7 originali intatti e nascosti dall'elenco.
- Due persone con lo stesso numero fisso: restano sotto «Da controllare», si uniscono solo una per una.
- La copia di WhatsApp non conta come doppione.
- «Mostra» gli originali e di nuovo «Unisci tutti»: nessun contatto in più, note non ripetute.
- Senza doppioni: tasto spento e «Nessun doppione: ho guardato i contatti di tutti gli account del telefono»; l'avviso sparisce.
- Tema scuro, aggiornamento dalla 0.1.5, una chiamata simulata.

Non provato: telefono vero e rubrica vera, account veri di Google o di altre app (qui gli account erano finti, e Android li toglie quando cambia l'elenco degli account), rubriche con migliaia di contatti, Android 16. Android 7 (Hisense): l'app richiede Android 10.

## Difetti trovati e corretti

- **«Unisci tutti» non si trovava** (0.1.5, segnalato da Alan sul suo telefono). Cercava i doppioni solo nell'account Ortix e, non trovandone, non disegnava il tasto. Ora guarda tutti gli account e il tasto c'è sempre.

- **I pulsanti dell'avviso di chiamata chiudevano l'app** (dalla 0.1.0 alla 0.1.3, trovato il 29 dicembre provando la 0.1.4). Toccando Rispondi, Rifiuta o Chiudi nell'avviso a comparsa l'app andava in crash: `OrtixApp` sostituiva il contesto di base per avere i testi in italiano e Android non riusciva più ad avviare `CallActionReceiver`. La chiamata restava a squillare e passava al Telefono di sistema. Dalla schermata intera (telefono bloccato) funzionava, per questo le prove precedenti non l'avevano visto. Corretto lasciando il contesto di Android e cambiando solo le risorse; riprodotto sulla 0.1.3, sparito sulla 0.1.4.

- L'app non chiedeva di diventare quella predefinita.
- Al cambio di chiamata restava per qualche secondo il nome della precedente.
- La notifica di chiamata aspettava la lettura di tutta la rubrica; ora dopo un secondo mostra il numero.
- Mentre squillava diceva «Chiamata in corso».

Nella 0.1.1:

- Una seconda chiamata in arrivo restava nascosta dietro quella in corso; con tre linee non se ne vedeva nessuna.
- Chiudendone una si chiudeva la schermata di tutte; una chiamata nuova entro tre secondi spariva.
- L'importazione scriveva un contatto per volta: ora a blocchi, con avanzamento.
- Ogni giro di sincronizzazione rileggeva tutti i file, circa due minuti con 3000 contatti. Ora solo quelli cambiati, più una rilettura completa al giorno.
- Durante il primo giro, e subito dopo aver scelto la cartella, la schermata della sincronizzazione non spiegava nulla: ora dice che cosa sta facendo.
- All'avvio l'elenco diceva «Nessun contatto trovato» mentre stava ancora leggendo.

Nella 0.1.2:

- Il messaggio «chiave rifiutata» compariva in cima alla schermata, fuori vista: ora sta sotto il campo.
- La guida usava nomi diversi da quelli di Syncthing-Fork.

## Non provato

- Telefono vero, rete vera, qualità dell'audio, consumo di batteria.
- **Doppia SIM**: la scelta della SIM viene da Fossify, qui non è stata provata.
- Bluetooth, auricolari, sensore di prossimità, segreteria.
- Seconda chiamata e conferenza con un operatore vero: provate solo con quello finto.
- Numero nascosto e regola «numeri esteri»: solo test automatici.
- Il Syncthing di chi usa l'app, altre versioni di Syncthing-Fork, un'esportazione prodotta davvero da Syncthing-Fork, un Syncthing senza HTTPS.
- Permesso della cartella revocato dalle impostazioni (provata la cartella sparita).
- Fluidità dello scorrimento con molti contatti: la grafica dell'emulatore è simulata.
- Protezione dalle cancellazioni in massa con 3000 contatti nell'app: solo test automatici.
- Altre versioni di Android, lettori di schermo.
- Quanto spam ferma nella realtà: non misurato.
