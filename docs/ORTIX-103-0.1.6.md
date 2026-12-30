# ORTIX-103: «Unisci tutti» che si trova e che vede tutta la rubrica (0.1.6)

Dopo la prova di Alan sul suo telefono: «Ancora non va unisci tutti, non trovo il tasto».

## Causa

La 0.1.5 cercava i doppioni solo nell'account Ortix, e senza doppioni il tasto non si disegnava. I contatti di Alan stanno in più posti (telefono, SIM, account): lì non guardava.

## Criteri di accettazione

1. Il tasto si raggiunge dalla schermata dei contatti: avviso in alto quando ci sono doppioni, e voce nel menu ⋮. In Organizza contatti è la prima cosa e non sparisce: senza doppioni lo dice ed è spento.
2. Si guardano tutti gli account che l'elenco mostra, non quelli delle app di messaggi. Numeri con e senza +39 o 0039, nomi invertiti, accenti e maiuscole.
3. Prima di unire: quanti contatti diventano quanti, chi, e conferma.
4. Nessun numero, email o campo perso. I contatti di altri account non si toccano mai: il contatto unito nasce nell'account Ortix e gli originali vengono solo nascosti nell'elenco, con un tasto per rivederli.
5. «Unisci tutti» non unisce da solo persone con nomi diversi che hanno un numero in comune: restano sotto «Da controllare», una per una.

## Limiti

- Il contatto unito entra nell'account Ortix, quindi nella cartella condivisa se è collegata: la conferma lo dice.
- Le altre app continuano a vedere anche gli originali (Android di solito li mostra come un contatto solo).
- L'app richiede Android 10 (minSdk 29): sul telefono di prova Android 7 non si installa.
