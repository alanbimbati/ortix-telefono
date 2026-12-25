package it.ortix.telefono.nucleo

import java.io.File

/** Prova a mano contro un Syncthing vero e isolato: indirizzo, cartella dei dati. La chiave arriva da ORTIX_CHIAVE. */
fun main(a: Array<String>) {
    val dati = File(a[1])
    val livelli = generateSequence(dati) { it.parentFile }.take(3).map { d ->
        Livello(dati.relativeTo(d).path, { d.list().orEmpty().toList() }, { File(d, ".stfolder").listFiles().orEmpty().map { it.readText() } })
    }.toList()
    val s = CercaSegnale.cerca(livelli); println("segnale: $s"); println("senza chiave: ${Valuta.soloSegnale(s).titolo}")
    val file = dati.walk().filter { it.isFile }.associate { it.relativeTo(dati).path to FileVisto(it.name, it.length(), it.lastModified()) }.filterKeys(FileOrtix::nostro)
    val v = try {
        val (url, impronta) = ClienteSyncthing.trova(a[0]); println("trovato $url, certificato ${impronta?.take(8)}")
        Valuta.conChiave(ClienteSyncthing(url, System.getenv("ORTIX_CHIAVE"), a.getOrNull(2) ?: impronta), s, dati.path, file) { java.util.Date(it).toString() }
    } catch (e: ErroreSyncthing) { Valuta.errore(e.problema, s) }
    println("${v.titolo}\n  ${v.righe.joinToString("\n  ")}")
}
