package it.ortix.telefono.nucleo

import com.sun.net.httpserver.HttpServer
import it.ortix.telefono.nucleo.StatoSyncthing.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Finto Syncthing: risponde come quello vero, 2.1.7, visto con curl. */
class SyncthingTest {
    private val risposte = HashMap<String, String>()
    private val richieste = CopyOnWriteArrayList<String>()
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { x ->
            val p = x.requestURI.path.removePrefix("/rest/")
            richieste += "${x.requestMethod} $p ${x.requestHeaders.getFirst("X-API-Key")}"
            val (codice, corpo) = when {
                p == "noauth/health" -> 200 to """{"status":"OK"}"""
                x.requestHeaders.getFirst("X-API-Key") != CHIAVE -> 403 to "Forbidden"
                p in risposte -> 200 to risposte.getValue(p)
                else -> 404 to "no"
            }
            if (p == "rinvio") x.responseHeaders.add("Location", "http://127.0.0.1:1/")
            val b = corpo.toByteArray(); x.sendResponseHeaders(if (p == "rinvio") 307 else codice, b.size.toLong()); x.responseBody.use { it.write(b) }
        }
        start()
    }
    private val url = "http://127.0.0.1:${server.address.port}"
    @After fun ferma() = server.stop(0)

    private companion object { const val CHIAVE = "chiave-finta-1" }
    private val file = mapOf("contatti/uno.vcf" to FileVisto("uno.vcf", 2, 1_000_000_000_000))
    private val segnale = Segnale("Ortix", "prova", false)

    private fun prepara(manca: Int = 0, qui: Int = 0, acceso: Boolean = true, dimensione: Int = 2, pausa: Boolean = false, ha: Boolean = true, soli: Boolean = false, sequenza: Int = 6) {
        val altri = if (soli) "" else """,{"deviceID":"NAS"}"""
        risposte["system/status"] = """{"myID":"IO"}"""
        risposte["config/folders"] = """[{"id":"altra","path":"/storage/emulated/0/Musica","devices":[]},{"id":"prova","path":"/storage/emulated/0/Sync/","type":"sendreceive","paused":$pausa,"devices":[{"deviceID":"IO"}$altri]}]"""
        risposte["config/devices"] = """[{"deviceID":"IO","name":"Telefono"},{"deviceID":"NAS","name":"NAS di casa"}]"""
        risposte["db/status"] = """{"error":"","invalid":"","needTotalItems":$qui,"state":"idle"}"""
        risposte["db/need"] = """{"progress":[],"queued":[],"rest":[${(1..qui).joinToString { """{"name":"Ortix/contatti/n$it.vcf"}""" }}]}"""
        risposte["db/browse"] = """[{"name":"contatti","type":"FILE_INFO_TYPE_DIRECTORY","size":0,"children":[{"name":"uno.vcf","type":"FILE_INFO_TYPE_FILE","size":$dimensione,"modTime":"2001-09-09T03:46:40.5+02:00"},{"name":".nascosto","type":"FILE_INFO_TYPE_FILE","size":1,"modTime":"2001-09-09T03:46:40+02:00"}]}]"""
        risposte["system/connections"] = """{"connections":{"NAS":{"connected":$acceso}}}"""
        risposte["stats/device"] = """{"NAS":{"lastSeen":"2026-12-25T09:43:37+01:00"}}"""
        risposte["db/completion"] = """{"completion":${if (manca > 0) 50 else 100},"needItems":$manca,"needDeletes":0,"sequence":$sequenza,"remoteState":"valid"}"""
        risposte["db/remoteneed"] = """{"files":[${(1..manca).joinToString { """{"name":"Ortix/contatti/n$it.vcf"}""" }}]}"""
        risposte["db/file"] = """{"availability":[${if (ha) """{"id":"NAS","fromTemporary":false}""" else ""}]}"""
    }
    private fun esito(s: Segnale? = segnale, percorso: String? = "/storage/emulated/0/Sync/Ortix", chiave: String = CHIAVE) =
        Valuta.conChiave(ClienteSyncthing(url, chiave, null), s, percorso, file) { "ieri" }

    @Test fun `il segnale si trova qui o in una cartella superiore`() {
        fun l(sotto: String, vararg nomi: String, testo: String = "") = Livello(sotto, { nomi.toList() }, { listOf(testo) })
        val vero = "# This directory is a Syncthing folder marker.\n# Do not delete.\n\nfolderID: contatti-prova\ncreated: 2026-12-25T09:41:05+01:00\n"
        assertEquals(Segnale("", "contatti-prova", true), CercaSegnale.cerca(listOf(l("", ".stfolder", ".stversions", "contatti", testo = vero))))
        assertEquals(Segnale("Ortix", null, false), CercaSegnale.cerca(listOf(l("", "contatti"), l("Ortix", ".stfolder"))))
        assertNull(CercaSegnale.cerca(listOf(l("", "contatti", "stfolder"), l("Ortix"))))
        assertNull("cartella che non si legge", CercaSegnale.cerca(listOf(Livello("", { throw java.io.IOException() }, { emptyList() }))))
        assertEquals("il segnale illeggibile vale lo stesso", Segnale("", null, false), CercaSegnale.cerca(listOf(Livello("", { listOf(".stfolder") }, { throw java.io.IOException() }))))
        assertEquals("a b", CercaSegnale.idCartella("folderID: a b \r\ncreated: x"))
        assertTrue(CercaSegnale.inArrivo(".syncthing.uno.vcf.tmp")); assertFalse(CercaSegnale.inArrivo("uno.vcf.tmp"))
        assertTrue(CercaSegnale.inConflitto("uno.sync-conflict-20261225-100000-ABC.vcf"))
    }

    @Test fun `il solo segnale non promette nulla`() {
        val v = Valuta.soloSegnale(segnale.copy(versioni = true), inArrivo = 2, conflitti = 1)
        assertEquals("Collegata a Syncthing", v.titolo); assertEquals(5, v.righe.size)
        assertFalse((v.righe + v.titolo).any { "sincronizzat" in it.lowercase() || "aggiornat" in it.lowercase() })
        assertEquals(NON_COLLEGATA, Valuta.soloSegnale(null).stato)
    }

    @Test fun `aggiornata solo se un dispositivo acceso ha tutto`() {
        prepara(); val v = esito(); assertEquals(v.righe.toString(), "Aggiornata su NAS di casa", v.titolo); assertEquals(AGGIORNATA, v.stato)
        assertEquals("anche senza segnale, dal percorso", AGGIORNATA, esito(s = null).stato)
        assertEquals("il percorso scritto come sdcard", AGGIORNATA, esito(s = null, percorso = "/sdcard/Sync/Ortix").stato)
        prepara(acceso = false); esito().let { assertEquals(COLLEGATA, it.stato); assertTrue(it.righe.any { r -> "ultimo contatto" in r && "ieri" in r }) }
        prepara(ha = false); esito().let { assertEquals(COLLEGATA, it.stato); assertTrue(it.righe.any { r -> "forse li ignora" in r }) }
        prepara(soli = true); assertEquals(COLLEGATA, esito().stato)
        prepara(sequenza = 0); assertEquals(COLLEGATA, esito().stato)
        prepara(pausa = true); assertEquals(COLLEGATA, esito().stato)
    }

    @Test fun `sincronizzazione incompleta`() {
        prepara(manca = 3); esito().let { assertEquals("In sincronizzazione", it.titolo); assertTrue(it.righe.any { r -> "mancano 3" in r }) }
        prepara(manca = 1, acceso = false); assertEquals(IN_CORSO, esito().stato)
        prepara(qui = 2); esito().let { assertEquals(IN_CORSO, it.stato); assertTrue(it.righe.any { r -> "2 elementi da ricevere" in r }) }
        prepara(dimensione = 9); esito().let { assertEquals(IN_CORSO, it.stato); assertTrue(it.righe.any { r -> "non è ancora passata" in r }) }
        // manca qualcosa, ma fuori dalla nostra cartella
        prepara(manca = 1); risposte["db/remoteneed"] = """{"files":[{"name":"Foto/x.jpg"},{"name":"Ortix2/y"}]}"""; assertEquals(AGGIORNATA, esito().stato)
    }

    @Test fun `cartella che Syncthing non segue`() {
        prepara(); assertEquals(NON_COLLEGATA, esito(s = null, percorso = "/storage/emulated/0/Sync2").stato)
        assertEquals("segnale rimasto da una cartella tolta", NON_COLLEGATA, esito(s = Segnale("", "vecchia", false), percorso = "/storage/emulated/0/Altro").stato)
        assertEquals(NON_COLLEGATA, esito(s = null, percorso = null).stato)
    }

    @Test fun `chiave errata, spento, risposta strana`() {
        prepara(); esito(chiave = "chiave-sbagliata").let { assertEquals(COLLEGATA, it.stato); assertEquals(ProblemaSyncthing.CHIAVE_ERRATA, it.problema); assertFalse(it.toString().contains("chiave-sbagliata")) }
        assertEquals(NON_COLLEGATA, esito(s = null, chiave = "chiave-sbagliata").stato)
        risposte["system/status"] = "<html>"; esito().let { assertEquals(COLLEGATA, it.stato); assertEquals(ProblemaSyncthing.RISPOSTA_STRANA, it.problema) }
        server.stop(0); esito().let { assertEquals("Syncthing spento o non raggiungibile", it.titolo) }
        assertEquals(ProblemaSyncthing.NON_RAGGIUNGIBILE, assertThrows(ErroreSyncthing::class.java) { ClienteSyncthing.trova(url) }.problema)
    }

    @Test fun `solo questo telefono, solo lettura, chiave mai prima del necessario`() {
        for (u in listOf("http://192.168.1.5:8384", "https://example.org", "http://127.0.0.1.example.org", "http://u:p@127.0.0.1:1", "ftp://127.0.0.1", "http://127.0.0.1:1/x", "x")) assertFalse(u, ClienteSyncthing.locale(u))
        assertThrows(ErroreSyncthing::class.java) { ClienteSyncthing("http://192.168.1.5:8384", CHIAVE, null) }
        prepara(); assertEquals(url to null, ClienteSyncthing.trova(url)); assertTrue(richieste.all { it.endsWith("null") })
        esito(); assertTrue(richieste.all { it.startsWith("GET ") })
        assertThrows("un rinvio non si segue", ErroreSyncthing::class.java) { ClienteSyncthing(url, CHIAVE, null).oggetto("rinvio") }
        assertThrows("HTTPS senza impronta: la chiave non parte", IllegalStateException::class.java) { ClienteSyncthing("https://127.0.0.1:1", CHIAVE, null).oggetto("system/status") }
    }

    @Test fun `la chiave da un'esportazione`() {
        val xml = "<configuration><gui tls=\"true\"><address>127.0.0.1:8384</address><apikey> abcDEF123456 </apikey></gui></configuration>"
        assertEquals("abcDEF123456", ChiaveSyncthing.daEsportazione(xml.byteInputStream()))
        fun zip(vararg f: Pair<String, String>) = ByteArrayOutputStream().also { o -> ZipOutputStream(o).use { z -> f.forEach { (n, t) -> z.putNextEntry(ZipEntry(n)); z.write(t.toByteArray()) } } }.toByteArray()
        assertEquals("abcDEF123456", ChiaveSyncthing.daEsportazione(zip("key.pem" to "<apikey>non-questa</apikey>", "config.xml" to xml).inputStream()))
        assertNull(ChiaveSyncthing.daEsportazione(zip("key.pem" to "x").inputStream())); assertNull(ChiaveSyncthing.daEsportazione("".byteInputStream())); assertNull(ChiaveSyncthing.daEsportazione("P".byteInputStream()))
        assertTrue(ChiaveSyncthing.plausibile("abcDEF123456")); assertFalse(ChiaveSyncthing.plausibile("ciao mamma")); assertFalse(ChiaveSyncthing.plausibile(""))
    }
}
