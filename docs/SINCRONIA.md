# Sincronizzazione

**La cartella non è cifrata da noi.** Chi può aprirla legge contatti e regole. Syncthing cifra il trasporto e offre cartelle cifrate per i dispositivi non fidati.

```
ortix-telefono.json        segno che la cartella è nostra, con la versione del formato
contatti/<uid>.vcf         una vCard 3.0 per contatto
cestino/<uid>.vcf          contatti cancellati, 90 giorni; poi resta solo il segno
antispam/regole.json       regole ed eccezioni
registro/<dispositivo>.jsonl   registro chiamate, solo se acceso
```

Nessun database nella cartella. Lo stato locale sta nella memoria privata dell'app.

## Come si uniscono le modifiche

- Ogni scrittura porta un punto (dispositivo, contatore) e ogni file dice quali scritture conosce. L'orologio non decide nulla, quindi orologi sfasati e file in ordine diverso danno lo stesso risultato.
- Campi diversi si uniscono da soli. Se lo stesso campo unico (nome, note, compleanno…) cambia su due dispositivi, restano entrambe le versioni e l'app chiede quale tenere.
- Le copie `.sync-conflict-*` vengono lette, unite e poi tolte.
- Un file che manca **non** è una cancellazione: serve un segno esplicito nel cestino.
- Una cancellazione vale solo per le modifiche che conosceva. Una modifica non vista fa tornare il contatto.
- File parziali o non leggibili si saltano e si segnalano. L'app ripete la scrittura se si è chiusa a metà.
- Cartella svuotata, mancante o senza permesso: la rubrica non si tocca e l'app lo dice.
- Se spariscono almeno 10 contatti e più del 30% in un colpo solo, l'app si ferma e chiede.

## Quando parte

All'apertura della schermata, poco dopo una modifica alla rubrica e circa ogni 15 minuti in sottofondo. Android può ritardarla con il risparmio energetico.

I file che non hanno cambiato data e dimensione non si rileggono; una volta al giorno si rilegge tutto. Il primo giro con migliaia di contatti dura minuti (circa dieci con 3000 contatti su un telefono nuovo). Se si interrompe, rilegge i file e aggiunge solo i contatti che mancano.

## Limiti

- Si sincronizza solo l'account Ortix. I contatti di altri account si possono copiare.
- Restano locali suoneria del contatto, numero predefinito, relazioni e indirizzi SIP.
- Disinstallando l'app Android toglie i contatti dell'account Ortix dal telefono; nella cartella restano.
