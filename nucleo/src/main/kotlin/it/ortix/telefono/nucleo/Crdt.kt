package it.ortix.telefono.nucleo

/**
 * Documento a campi che si unisce senza guardare l'orologio.
 *
 * Ogni scrittura riceve un punto (dispositivo, contatore); [visti] dice quali scritture il documento conosce.
 * Una versione sparisce solo se l'altro lato l'aveva vista e l'ha tolta o sostituita; se due dispositivi
 * cambiano lo stesso campo senza vedersi, restano entrambe. L'unione è commutativa, associativa e idempotente:
 * l'ordine di arrivo dei file non conta.
 */
data class Punto(val dispositivo: String, val n: Long) : Comparable<Punto> {
    override fun compareTo(other: Punto) = compareValuesBy(this, other, { it.n }, { it.dispositivo })
    override fun toString() = "$dispositivo:$n"

    companion object {
        fun da(s: String): Punto? {
            val i = s.lastIndexOf(':')
            if (i <= 0) return null
            return Punto(s.substring(0, i), s.substring(i + 1).toLongOrNull()?.takeIf { it > 0 } ?: return null)
        }
    }
}

typealias Visti = Map<String, Long>

fun Visti.conosce(p: Punto) = (this[p.dispositivo] ?: 0) >= p.n
fun Visti.unisci(altro: Visti): Visti = (keys + altro.keys).associateWith { maxOf(this[it] ?: 0, altro[it] ?: 0) }
fun Visti.compreso(in_: Visti) = all { (d, n) -> (in_[d] ?: 0) >= n }

data class Doc(
    val campi: Map<String, Map<Punto, String>> = emptyMap(),
    val visti: Visti = emptyMap(),
    /** Fotografia di [visti] al momento della cancellazione: ogni modifica non compresa qui fa rivivere il documento. */
    val cancellato: Visti = emptyMap(),
    val cancellatoIl: Long = 0,
    /** Nel cestino da troppo tempo: i valori sono stati tolti e la loro assenza non dice nulla agli altri. */
    val svuotato: Boolean = false,
) {
    val eliminato get() = cancellato.isNotEmpty() && visti.compreso(cancellato)

    /** Il valore mostrato: la scrittura con il punto più alto, uguale su tutti i dispositivi. */
    fun valore(chiave: String): String? = campi[chiave]?.maxByOrNull { it.key }?.value
    fun valori(): Map<String, String> = campi.mapValues { (_, v) -> v.maxBy { it.key }.value }
    fun versioni(chiave: String): List<String> =
        campi[chiave].orEmpty().entries.sortedByDescending { it.key }.map { it.value }.distinct()
    fun inConflitto(): Set<String> = campi.filterValues { it.values.toSet().size > 1 }.keys

    private fun prossimo(dispositivo: String) = Punto(dispositivo, (visti[dispositivo] ?: 0) + 1)

    fun scrivi(dispositivo: String, chiave: String, valore: String?): Doc {
        val p = prossimo(dispositivo)
        val nuovi = if (valore == null) campi - chiave else campi + (chiave to mapOf(p to valore))
        return copy(campi = nuovi, visti = visti + (dispositivo to p.n))
    }

    /** Porta i campi ai valori dati, scrivendo solo le differenze rispetto a [prima]. */
    fun applica(dispositivo: String, prima: Map<String, String>, dopo: Map<String, String>): Doc {
        var d = this
        for (k in (prima.keys + dopo.keys).sorted()) {
            if (prima[k] != dopo[k] && d.valore(k) != dopo[k]) d = d.scrivi(dispositivo, k, dopo[k])
        }
        return d
    }

    fun elimina(dispositivo: String, adesso: Long): Doc {
        val v = visti + (dispositivo to prossimo(dispositivo).n)
        return copy(visti = v, cancellato = cancellato.unisci(v), cancellatoIl = adesso)
    }

    fun ripristina(dispositivo: String): Doc = copy(visti = visti + (dispositivo to prossimo(dispositivo).n))

    fun svuota(): Doc = if (eliminato && !svuotato) copy(campi = emptyMap(), svuotato = true) else this

    fun unisci(altro: Doc): Doc {
        val v = visti.unisci(altro.visti)
        val c = cancellato.unisci(altro.cancellato)
        val quando = maxOf(cancellatoIl, altro.cancellatoIl)
        if (svuotato || altro.svuotato) {
            val morto = c.isNotEmpty() && v.compreso(c)
            val pieno = if (svuotato) altro else this
            return if (morto || pieno.svuotato) Doc(emptyMap(), v, c, quando, true) else Doc(pieno.campi, v, c, quando)
        }
        val uniti = HashMap<String, Map<Punto, String>>()
        for (k in campi.keys + altro.campi.keys) {
            val a = campi[k].orEmpty()
            val b = altro.campi[k].orEmpty()
            val tenuti = HashMap<Punto, String>()
            for ((p, v) in a) if (p in b || !altro.visti.conosce(p)) tenuti[p] = b[p]?.let { maxOf(it, v) } ?: v
            for ((p, v) in b) if (p !in a && !visti.conosce(p)) tenuti[p] = v
            if (tenuti.isNotEmpty()) uniti[k] = tenuti
        }
        return Doc(uniti, v, c, quando)
    }
}
