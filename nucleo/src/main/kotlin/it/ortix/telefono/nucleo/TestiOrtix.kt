package it.ortix.telefono.nucleo

/** I testi comuni a tutte le app Ortix (CONTRATTO-ORTIX-2, punti 4 e 5). Non cambiarli qui da soli. */
object TestiOrtix {
    const val SEZIONE = "Sincronizzazione"
    const val MANCA = "Per tenere questi dati uguali sui tuoi dispositivi serve l'app Ortix."
    const val MUTO = "Ortix non risponde. Aprilo una volta e torna qui; se non basta, aggiornalo."
    const val NON_APERTO = "Non sono riuscito ad aprire Ortix. Aprilo e riprova."
    const val COPIA = "Non è una copia di sicurezza: quello che elimini qui sparisce anche di là."

    fun titolo(codice: String) = when (codice) {
        "non_assegnata" -> "Nessuna cartella"
        "non_collegata" -> "Non collegata"
        "collegata" -> "Condivisa · in attesa"
        "in_corso" -> "Sincronizzazione in corso"
        "aggiornata" -> "✓ Sincronizzata"
        "spento" -> "Sincronizzazione spenta"
        "attesa" -> "Sincronizzazione in attesa"
        "errore" -> "Problema con la sincronizzazione"
        "ignorata" -> "Esclusa dalla sincronizzazione"
        else -> "Stato non disponibile"
    }

    /** La spiegazione di Ortix così com'è; null se è vuota o ripete il titolo, per non scriverlo due volte. */
    fun sotto(codice: String, spiegazione: String) =
        spiegazione.trim().takeIf { it.isNotEmpty() && !it.trimEnd('.').equals(titolo(codice), ignoreCase = true) }

    fun dispositivo(collegato: Boolean, aggiornato: Boolean) =
        if (aggiornato) "allineato adesso" else if (collegato) "collegato, non ancora allineato" else "non collegato"

    /** Null se non ce ne sono. */
    fun conflitti(n: Int) = if (n <= 0) null else if (n == 1) "1 conflitto" else "$n conflitti"
}
