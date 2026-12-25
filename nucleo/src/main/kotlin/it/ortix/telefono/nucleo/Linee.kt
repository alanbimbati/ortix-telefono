package it.ortix.telefono.nucleo

/** Quale chiamata mostrare in primo piano quando ce n'è più di una. */
object Linee {
    /** L'ordine conta: la prima voce è la più urgente. */
    enum class Stato { SQUILLA, IN_PARTENZA, ATTIVA, IN_CHIUSURA, IN_ATTESA, FINITA }

    /** Prima e seconda linea. Chi partecipa a una conferenza è rappresentato dalla conferenza. */
    fun <T> scegli(chiamate: List<T>, partecipa: (T) -> Boolean = { false }, stato: (T) -> Stato): Pair<T?, T?> {
        val vive = chiamate.filter { stato(it) != Stato.FINITA }.ifEmpty { chiamate }
        val ordinate = vive.filterNot(partecipa).ifEmpty { vive }.sortedBy(stato)
        return ordinate.getOrNull(0) to ordinate.getOrNull(1)
    }
}
