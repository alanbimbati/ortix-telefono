# Stato di Syncthing con il contratto Ortix 2 (0.1.7)

Guida: `stile-ortix/CONTRATTO-ORTIX-2.md`. Base: la 0.1.6 (`918bf88`).

## Intento

Lo stato della cartella della rubrica si legge e si mostra con i testi comuni di tutte le app Ortix, chiedendo all'app Ortix. L'app non avvia Syncthing e non condivide niente da sola.

## Criteri di accettazione

1. `CentroOrtix.kt` è la copia esatta del contratto 2 (somma `b86c24dc…`). Nessun permesso nuovo, nessuna lettura sul thread principale.
2. In «Sincronizzazione»: titolo breve del `codice`, la spiegazione di Ortix, i dispositivi, i conflitti, «Non è una copia di sicurezza…». «✓ Sincronizzata» solo con `aggiornata`.
3. Senza Ortix, con Ortix muto o se una richiesta fallisce: i testi e il tasto del punto 4 della guida. L'app va come prima.
4. «Usa la cartella di Ortix», «Condividi», «Smetti di condividere» solo al tocco. Al ritorno lo stato si rilegge; l'osservatore vive fra `onResume` e `onPause`.
5. La cartella di Ortix si usa solo se lo decide l'utente; con l'accesso dato da Ortix, altrimenti con la scelta di Android.

## Dove l'app è diversa dalla guida (segnalato a chi coordina)

- Il Telefono funziona anche senza Ortix, con Syncthing-Fork diretto (segnale nella cartella, chiave API facoltativa). Il testo comune «serve l'app Ortix» è mostrato, ma sotto resta lo stato letto direttamente, se c'è.
- La cartella dei dati può non essere quella assegnata da Ortix: in quel caso il riquadro non mostra lo stato dell'altra cartella, per non dire «Sincronizzata» di dati diversi.
- Il Telefono ha una cartella sola: il testo del contratto 1 sulle «più cartelle» non serve.
- Per `non_collegata` Ortix 0.9.0 manda come spiegazione le stesse parole del titolo breve («Non collegata»): mostrate «così come sono» si leggono due volte. Il Telefono non ripete la spiegazione quando è uguale al titolo.
- Ortix 0.9.0 ha le librerie solo per ARM: su un emulatore x86_64 non si installa, quindi le prove con conferma non si possono fare lì.
