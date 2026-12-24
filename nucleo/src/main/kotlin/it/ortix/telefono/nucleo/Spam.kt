package it.ortix.telefono.nucleo

/** In ordine di severità: nell'unione fra dispositivi, a parità, vince la meno severa. */
enum class Azione(val codice: String) {
    CONSENTI("consenti"), SEGNALA("segnala"), SILENZIA("silenzia"), RIFIUTA("rifiuta");

    companion object {
        /** Un valore sconosciuto (versione futura, file rovinato) lascia passare. */
        fun da(codice: String?) = entries.firstOrNull { it.codice == codice } ?: CONSENTI
    }
}

enum class Motivo(val testo: String) {
    EMERGENZA("Numero di emergenza"),
    DOPO_EMERGENZA("Chiamata dopo un'emergenza recente"),
    IN_RUBRICA("È in rubrica"),
    ECCEZIONE("Fra le eccezioni"),
    CHIAMATO_DI_RECENTE("Lo hai chiamato di recente"),
    NUMERO("Numero bloccato"),
    PREFISSO("Prefisso bloccato"),
    LISTA("In una lista spam"),
    NASCOSTO("Numero nascosto"),
    ESTERO("Numero estero"),
    SCONOSCIUTO("Non è in rubrica"),
    NESSUNA_REGOLA("Nessuna regola"),
    ERRORE("Controllo non riuscito: lasciata passare"),
}

data class Regola(val azione: Azione, val nota: String = "", val ancheInRubrica: Boolean = false)

data class VoceLista(val azione: Azione, val categoria: String, val lista: String)

data class RegoleSpam(
    val numeri: Map<String, Regola> = emptyMap(),
    val prefissi: Map<String, Regola> = emptyMap(),
    val eccezioni: Map<String, String> = emptyMap(),
    val nascosti: Azione = Azione.CONSENTI,
    val esteri: Azione = Azione.CONSENTI,
    val sconosciuti: Azione = Azione.CONSENTI,
    val liste: Azione = Azione.SEGNALA,
)

/** Esito della ricerca in rubrica. IGNOTO = permesso mancante o errore: si lascia passare. */
enum class InRubrica { SI, NO, IGNOTO }

data class Contesto(
    val emergenza: (String) -> Boolean = { false },
    val emergenzaRecente: Boolean = false,
    val rubrica: (String) -> InRubrica = { InRubrica.NO },
    val chiamatoDiRecente: (String) -> Boolean = { false },
    val lista: (String) -> VoceLista? = { null },
)

data class Decisione(val azione: Azione, val motivo: Motivo, val dettaglio: String = "") {
    companion object {
        fun passa(motivo: Motivo) = Decisione(Azione.CONSENTI, motivo)
    }
}

object Filtro {
    /**
     * Decide che cosa fare di una chiamata in arrivo. Non lancia mai: qualunque errore equivale a CONSENTI.
     * [numero] nullo o vuoto significa numero nascosto.
     */
    fun decidi(numero: String?, regole: RegoleSpam, contesto: Contesto, regione: String = "IT"): Decisione = try {
        valuta(numero, regole, contesto, regione)
    } catch (_: Throwable) {
        Decisione.passa(Motivo.ERRORE)
    }

    private fun valuta(numero: String?, regole: RegoleSpam, contesto: Contesto, regione: String): Decisione {
        if (contesto.emergenzaRecente) return Decisione.passa(Motivo.DOPO_EMERGENZA)
        if (numero != null && (Numeri.emergenza(numero) || contesto.emergenza(numero))) return Decisione.passa(Motivo.EMERGENZA)

        val chiave = Numeri.chiave(numero, regione) ?: return esito(regole.nascosti, Motivo.NASCOSTO)
        val esatta = regole.numeri[chiave]

        when (contesto.rubrica(numero!!)) {
            InRubrica.SI -> if (esatta?.ancheInRubrica != true) return Decisione.passa(Motivo.IN_RUBRICA)
            InRubrica.IGNOTO -> return Decisione.passa(Motivo.ERRORE)
            InRubrica.NO -> Unit
        }
        if (chiave in regole.eccezioni) return Decisione.passa(Motivo.ECCEZIONE)
        if (esatta != null) return esito(esatta.azione, Motivo.NUMERO, esatta.nota)
        if (contesto.chiamatoDiRecente(chiave)) return Decisione.passa(Motivo.CHIAMATO_DI_RECENTE)

        // il prefisso più lungo è il più specifico
        regole.prefissi.entries.filter { chiave.startsWith(it.key) }.maxByOrNull { it.key.length }?.let {
            return esito(it.value.azione, Motivo.PREFISSO, it.key)
        }
        if (regole.liste != Azione.CONSENTI) {
            contesto.lista(chiave)?.let { voce ->
                val azione = minOf(voce.azione, regole.liste)
                if (azione != Azione.CONSENTI) return Decisione(azione, Motivo.LISTA, "${voce.categoria} · ${voce.lista}")
            }
        }
        if (regole.esteri != Azione.CONSENTI && Numeri.estero(chiave, regione)) return Decisione(regole.esteri, Motivo.ESTERO)
        return esito(regole.sconosciuti, Motivo.SCONOSCIUTO)
    }

    private fun esito(azione: Azione, motivo: Motivo, dettaglio: String = "") =
        if (azione == Azione.CONSENTI) Decisione.passa(Motivo.NESSUNA_REGOLA) else Decisione(azione, motivo, dettaglio)
}

/** Lista spam in CSV. Riconosce i due formati aperti trovati (Blocklist telefonica Italia e Teleph0ne) e un numero per riga. */
class ListaSpam(val nome: String, private val esatti: Map<String, VoceLista>, private val prefissi: Map<String, VoceLista>) {
    val dimensione get() = esatti.size + prefissi.size

    fun cerca(chiave: String): VoceLista? {
        esatti[chiave]?.let { return it }
        if (prefissi.isEmpty()) return null
        for (n in chiave.length downTo 3) prefissi[chiave.substring(0, n)]?.let { return it }
        return null
    }

    companion object {
        fun leggi(nome: String, righe: Sequence<String>, regione: String = "IT"): ListaSpam {
            val esatti = HashMap<String, VoceLista>()
            val prefissi = HashMap<String, VoceLista>()
            for (riga in righe) {
                val campi = riga.removePrefix("\uFEFF").split(',', ';').map { it.trim().trim('"') }
                val numero = campi[0]
                if (numero.none { it.isDigit() } || numero.startsWith("#")) continue
                val severita = campi.getOrNull(1)?.toIntOrNull()
                val categoria = (if (severita != null) campi.getOrNull(2) else campi.getOrNull(1)).orEmpty().ifEmpty { "spam" }
                val voce = VoceLista(if (severita != null && severita < 3) Azione.SEGNALA else Azione.RIFIUTA, categoria, nome)
                if (numero.endsWith("*")) {
                    // un prefisso troppo corto bloccherebbe un paese intero: si ignora
                    val p = Numeri.chiavePrefisso(numero.dropLast(1), regione) ?: continue
                    if (p.length >= 5) prefissi[p] = voce
                } else {
                    val k = Numeri.chiave(numero, regione) ?: continue
                    if (!Numeri.emergenza(k)) esatti[k] = voce
                }
            }
            return ListaSpam(nome, esatti, prefissi)
        }
    }
}

data class Suggerimento(val prefisso: String, val titolo: String, val spiegazione: String)

/** Prefissi stabiliti dall'AGCOM. Fonti e limiti in docs/ANTISPAM.md. */
val SUGGERIMENTI_ITALIA = listOf(
    Suggerimento("0844", "0844 · ricerche di mercato e vendite", "Codice AGCOM (delibera 156/18/CIR). I call center possono usare anche numeri normali: di fatto quasi nessuno lo usa."),
    Suggerimento("0843", "0843 · indagini statistiche", "Codice AGCOM (delibera 156/18/CIR) per le chiamate statistiche."),
)
