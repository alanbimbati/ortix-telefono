# ORTIX-103: impostazioni semplici, colori comuni, Syncthing tramite Ortix (0.1.4)

Approvata da Alan. Base: la 0.1.3 pubblicata (`eaa6609`).

## Intento

In una sola versione: le voci usate spesso in vista e le altre sotto «Avanzate»; i colori di tutte le app Ortix; lo stato della cartella chiesto all'app Ortix, senza chiavi. Pacchetto, firma e cartelle dei dati non cambiano. Nessun Google Play Services. Nelle prove solo dati finti.

## Criteri di accettazione

1. Impostazioni: in vista Sincronizzazione, Organizza contatti, Blocco spam, Personalizza l'aspetto, Torna all'app Telefono precedente. Tutto il resto sta sotto «Avanzate» e resta raggiungibile.
2. Cambia solo la posizione: valori di partenza invariati, preferenze esistenti conservate.
3. Colori di `colori.json`, chiari o scuri come il telefono, predefiniti. Chi aveva salvato un tema suo lo conserva. Niente colori presi dallo sfondo (Material You). I colori con un significato non cambiano. Contrasti di testo almeno 4,5:1.
4. Con l'app Ortix che riconosce il Telefono e la stessa cartella, lo stato arriva da lì, senza chiave. Verde solo se un altro dispositivo ha tutto adesso.
5. Senza Ortix, con una versione vecchia, con un'altra cartella o non assegnata, l'app si comporta come la 0.1.3.
6. La chiave API resta come alternativa sotto «Avanzate» nella schermata Syncthing. Chi l'ha già salvata non perde nulla; se Ortix non vede la cartella collegata, vale la chiave.
7. Si aggiorna dalla 0.1.3 senza perdere dati, e si installa da zero.

## Scelte

- Voci non elencate nella tabella (formato data, tocco su un contatto, chiamata rapida, numeri del tastierino): sotto «Avanzate».
- Il tema «Predefinito di sistema» di Fossify ora è «Ortix» e usa i colori comuni anche se era stato scelto a mano: nella 0.1.3 coincideva con il predefinito e non si distingue.
- La cartella di Ortix si usa solo se la sceglie l'utente (scelta di Android, due tocchi): l'app non sposta da sola la cartella dei contatti.
- Il client `CentroOrtix.kt` è copiato senza modifiche da Ortix File (ramo ORTIX-103), in `app/src/main/kotlin/it/ortix/centro/`.
