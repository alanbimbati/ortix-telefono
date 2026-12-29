# Riconoscere Syncthing

## Intento

L'app capisce da sola se la cartella dei dati è collegata a Syncthing, senza chiedere nulla. Chi vuole una conferma vera può dare la chiave API. Se manca qualcosa, l'app spiega come fare. Tutto è facoltativo: senza Syncthing o senza chiave l'app funziona come prima.

Dalla 0.1.4, se c'è l'app Ortix che ha assegnato la stessa cartella, lo stato arriva da lì senza chiave; la chiave resta sotto «Avanzate» ([ORTIX-103.md](ORTIX-103.md)).

## Stati, uguali in tutte le app Ortix

| Stato | Quando |
|---|---|
| Non collegata | Nessun segnale, oppure Syncthing dice di non seguire questa cartella |
| Collegata a Syncthing | C'è il segnale. Non prova che Syncthing sia attivo né che i dati siano arrivati altrove |
| In sincronizzazione | Syncthing conferma che manca ancora qualcosa, qui o su un altro dispositivo |
| Aggiornata su «dispositivo» | Syncthing conferma adesso che quel dispositivo, acceso e collegato, ha tutto |
| Syncthing spento o non raggiungibile | C'è una chiave salvata ma Syncthing non risponde |

Il verde esiste solo per «Aggiornata su».

## Criteri

1. Il segnale `.stfolder` si cerca nella cartella scelta e in quelle superiori a cui l'utente ha dato accesso. Nessun permesso di leggere tutti i file.
2. Dal segnale si usa l'identificativo della cartella solo se c'è.
3. `.stversions`, `.syncthing.*.tmp` e `.sync-conflict-*` sono informazioni in più, mai una prova.
4. Con il solo segnale l'app non scrive «sincronizzata» e non usa il verde.
5. La chiave è cifrata con l'Android Keystore. Non finisce in log, file sincronizzati, messaggi, schermate o elenco delle app recenti.
6. Si parla solo con questo telefono (127.0.0.1), solo in lettura, senza seguire reindirizzamenti. Il certificato incontrato la prima volta resta l'unico accettato.
7. Prima di leggere la chiave da un'esportazione l'app chiede conferma e prende solo la chiave.
8. Un dispositivo spento non rende mai «Aggiornata»: si mostra l'ultimo contatto.
9. Chiave errata, Syncthing spento, certificato cambiato e cartella sconosciuta hanno ognuno il proprio messaggio.
10. Nessuno di questi casi ferma la sincronizzazione dei contatti con la cartella.

## Che cosa è stato verificato

Con Syncthing 2.1.7 sul PC, Syncthing-Fork 2.2.0.2 sull'emulatore e il suo sorgente ([v2.2.0.2](https://github.com/researchxxl/syncthing-android/tree/v2.2.0.2)).

- **Contenuto del segnale.** `.stfolder` contiene `syncthing-folder-xxxxxx.txt` con la riga `folderID: …`. Le cartelle create da versioni vecchie possono avere il segnale vuoto.
- **Chiave predefinita.** Non esiste: Syncthing ne genera una casuale a ogni installazione.
- **Chiave da un'altra app.** Syncthing-Fork accetta da fuori solo i comandi per avviare, fermare o seguire le condizioni. Nessun intent restituisce la chiave.
- **Esportazione.** «Esporta configurazione» crea `backups/syncthing/config.zip`. Dentro c'è `config.xml` con la chiave, ma anche la chiave privata che identifica il dispositivo. L'app legge un'esportazione già pronta e senza password se la sceglie l'utente; non consiglia di crearne una apposta. Con la password lo zip non si legge: si copia la chiave a mano.

## Il permesso Internet

Android richiede il permesso Internet anche per parlare con un'altra app sullo stesso telefono. Fino alla 0.1.1 l'app non lo aveva; dalla 0.1.2 serve per la conferma con la chiave.

Per ridurre il rischio, `res/xml/rete.xml` vieta il traffico in chiaro tranne che verso questo telefono e non riconosce nessuna autorità di certificazione, quindi una normale richiesta HTTPS verso Internet fallisce. È una protezione contro gli errori, non un muro come l'assenza del permesso.

## Limiti

- **File ignorati dall'altro dispositivo.** Se l'altro ignora un file, Syncthing risponde comunque che ce l'ha. Provato con la 2.1.7: `db/completion` dà 100%, `db/remoteneed` è vuoto e anche `db/file` lo elenca in `availability`. L'app non può accorgersene e lo scrive accanto a «Aggiornata su» e, dalla 0.1.3, anche sotto «era aggiornato all'ultimo contatto».
- Android non lascia vedere le cartelle superiori senza un consenso. Con la chiave non serve: Syncthing dice quali percorsi segue.
- Una copia sincronizzata non è un backup.
