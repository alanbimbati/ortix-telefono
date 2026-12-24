package it.ortix.telefono.nucleo

import java.io.File

/**
 * Un secondo telefono finto da comandare a mano, per provare l'app vera su un emulatore.
 * `specchio` è la copia della cartella dell'emulatore; `scambia` fa la parte di Syncthing, conflitti compresi.
 */
fun main(args: Array<String>) {
    val base = File(args[0]); val specchio = File(base, "specchio").apply { mkdirs() }
    val b = Telefono("telefonob", base); val syncthing = SyncthingFinto(specchio, b.cartella)
    generateSequence(::readLine).forEach { riga ->
        val p = riga.split("|")
        try {
            when (p[0]) {
                "scambia" -> syncthing.scambia()
                "giro" -> println(b.giro())
                "crea" -> b.rubrica.crea(Contatto(nome = Nome(nome = p[1], cognome = p[2]), telefoni = listOf(Voce(p[3], 2))))
                "nota" -> b.rubrica.modifica(p[1]) { it.copy(note = p[2]) }
                "telefono" -> b.rubrica.modifica(p[1]) { it.copy(telefoni = it.telefoni + Voce(p[2], 3)) }
                "cancella" -> b.rubrica.cancella(p[1])
                "mostra" -> b.rubrica.vivi().forEach { println("  B: ${it.nome.nome} ${it.nome.cognome} tel=${it.telefoni.map { t -> t.valore }} note=${it.note}") }
            }
        } catch (e: Throwable) { println("ERRORE $e") }
        println("."); System.out.flush()
    }
}
