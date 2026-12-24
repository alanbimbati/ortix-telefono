# Blocco spam

## Ordine delle decisioni

Vale la prima condizione vera.

1. Emergenza chiamata nell'ultima ora: passa.
2. Numero di emergenza: passa.
3. Numero nascosto: segue la scelta dell'utente (all'inizio passa).
4. In rubrica: passa, salvo blocco esplicito di quel contatto. Rubrica non leggibile: passa.
5. Fra le eccezioni: passa.
6. Numero bloccato.
7. Numero chiamato dall'utente negli ultimi 7 giorni: passa.
8. Prefisso bloccato (vince il più lungo).
9. Lista spam importata.
10. Numero estero, poi numero fuori dalla rubrica (all'inizio passano).

Azioni: lascia passare, squilla e segnala, silenzia, rifiuta. Qualunque errore, o un'attesa oltre 3 secondi, lascia passare. Se due dispositivi scelgono azioni diverse vale la meno severa.

Con le impostazioni iniziali non si blocca nulla.

## Call center italiani

- **0844** (ricerche di mercato e vendite) e **0843** (statistiche) vengono dalla delibera AGCOM 156/18/CIR. L'app li propone, non li attiva. Aiutano poco: la legge 5/2018 permette in alternativa numeri normali purché identificabili, e nella consultazione AGCOM del 2026 alcuni partecipanti dichiarano lo 0844 mai usato.
- La delibera AGCOM 21/26/CIR (aprile 2026) permette alle aziende di mostrare un **numero breve di tre cifre**. È una possibilità, non un obbligo: non è un segno di spam. La numerazione dedicata solo al telemarketing è ancora da definire.
- I filtri contro i falsi numeri italiani dall'estero (delibera 106/25/CONS) li applicano gli operatori: fissi dal 19 agosto 2025, mobili dal 19 novembre 2025.

Fonti: [comunicato AGCOM](https://www.agcom.it/comunicazione/comunicati-stampa/nuove-norme-il-contrasto-alle-frodi-telefoniche-con-numeri-brevi), [allegato A alla 21/26/CIR](https://www.agcom.it/sites/default/files/media/allegato/2026/Allegato%20A%20alla%20delibera%20n.%2021-26-CIR.pdf), [Agenda Digitale](https://www.agendadigitale.eu/infrastrutture/chiamate-da-numeri-falsi-nuove-regole-agcom-ecco-cosa-cambia/).

## Liste aperte trovate (dicembre 2026)

| Fonte | Licenza | Utilità per l'Italia |
|---|---|---|
| [Blocklist telefonica Italia](https://github.com/thesqual87/blocklist-telefonica-italia) | CC BY-SA 4.0 | 3 numeri |
| [Teleph0ne spam list](https://github.com/rafgomindo/teleph0ne-spam-list) | ODbL 1.0 | nessun numero italiano |
| PhoneBlock | GPL-3.0 | Germania |

**Non esiste una lista aperta valida per l'Italia.** L'app non ne include nessuna e non promette un'efficacia, che non è stata misurata. Può importare i formati delle prime due.

L'app non ha il permesso Internet: la lista si scarica intera dal browser e si importa come file. Nessun numero esce dal telefono per il controllo.
