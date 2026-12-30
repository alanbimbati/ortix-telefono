package it.ortix.telefono.nucleo

import kotlinx.serialization.json.*
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.time.OffsetDateTime
import java.util.zip.ZipInputStream
import javax.net.ssl.*

/** Stessi stati e stesse parole in tutte le app Ortix. Solo [AGGIORNATA] può essere verde. */
enum class StatoSyncthing(val testo: String) {
    NON_COLLEGATA("Non collegata"), COLLEGATA("Collegata a Syncthing"), IN_CORSO("In sincronizzazione"),
    AGGIORNATA("Aggiornata"), SPENTO("Syncthing spento o non raggiungibile"),
}

/** [titolo] è lo stato da mostrare, [righe] le spiegazioni. */
data class Verdetto(val stato: StatoSyncthing, val righe: List<String> = emptyList(), val su: List<String> = emptyList(), val problema: ProblemaSyncthing? = null) {
    val titolo get() = if (stato == StatoSyncthing.AGGIORNATA) "Aggiornata su ${su.joinToString(" e ")}" else stato.testo
}

// --- il segnale nascosto ---

/** Una cartella da guardare. [sotto] è il percorso della cartella dei dati visto da qui, vuoto se è lei. */
class Livello(val sotto: String, val nomi: () -> List<String>, val testiSegnale: () -> List<String>)

data class Segnale(val sotto: String, val idCartella: String?, val versioni: Boolean)

object CercaSegnale {
    const val SEGNALE = ".stfolder"
    private val ID = Regex("(?m)^folderID:[ \\t]*(\\S.*?)[ \\t\\r]*$")

    /** Il primo livello che ha il segnale. Una cartella che non si legge vale come senza segnale. */
    fun cerca(livelli: List<Livello>): Segnale? = livelli.firstNotNullOfOrNull { l ->
        val nomi = runCatching(l.nomi).getOrDefault(emptyList())
        if (SEGNALE !in nomi) null
        else Segnale(l.sotto, runCatching(l.testiSegnale).getOrDefault(emptyList()).firstNotNullOfOrNull(::idCartella), ".stversions" in nomi)
    }

    fun idCartella(testo: String): String? = ID.find(testo)?.groupValues?.get(1)
    fun inArrivo(nome: String) = nome.startsWith(".syncthing.") && nome.endsWith(".tmp") || nome.startsWith("~syncthing~") && nome.endsWith(".tmp")
    fun inConflitto(nome: String) = ".sync-conflict-" in nome
}

// --- la chiave ---

object ChiaveSyncthing {
    private const val MASSIMO = 4 * 1024 * 1024
    private val CHIAVE = Regex("<apikey>\\s*([^<\\s]+)\\s*</apikey>")

    /** Solo la chiave da un config.xml o da un'esportazione di Syncthing-Fork senza password; null se non c'è. */
    fun daEsportazione(flusso: InputStream): String? {
        val entrata = flusso.buffered().apply { mark(4) }
        val zip = entrata.read() == 'P'.code && entrata.read() == 'K'.code
        entrata.reset()
        if (!zip) return trova(entrata)
        ZipInputStream(entrata).use { z ->
            while (true) {
                val voce = z.nextEntry ?: return null
                // gli altri file, chiave privata del dispositivo compresa, non si leggono
                if (voce.name == "config.xml") return trova(z)
            }
        }
    }

    private fun trova(f: InputStream): String? {
        val byte = ByteArray(MASSIMO); var n = 0
        while (n < MASSIMO) { val k = f.read(byte, n, MASSIMO - n); if (k < 0) break; n += k }
        return CHIAVE.find(String(byte, 0, n, Charsets.UTF_8))?.groupValues?.get(1)
    }

    /** Una chiave plausibile: un testo sbagliato copiato negli appunti non deve partire verso Syncthing. */
    fun plausibile(s: String) = s.length in 8..256 && s.all { it.code in 33..126 }
}

// --- il collegamento, in sola lettura ---

enum class ProblemaSyncthing(val testo: String) {
    NON_RAGGIUNGIBILE("Syncthing non risponde: forse è spento o in pausa."),
    CHIAVE_ERRATA("Syncthing ha rifiutato la chiave API. Copiala di nuovo: cambia se reinstalli Syncthing."),
    CERTIFICATO_CAMBIATO("Chi risponde ha un certificato diverso dal solito, quindi non ho mandato la chiave. Se hai reinstallato Syncthing, cancella la chiave e collegalo di nuovo."),
    NON_LOCALE("L'indirizzo deve essere di questo telefono, per esempio 127.0.0.1:8384."),
    RISPOSTA_STRANA("La risposta non sembra di Syncthing."),
}

/** Non porta mai con sé indirizzi, risposte o chiavi. */
class ErroreSyncthing(val problema: ProblemaSyncthing) : IOException(problema.name)

/** Solo GET e solo verso questo telefono. [impronta] è lo SHA-256 del certificato accettato la prima volta. */
class ClienteSyncthing(private val base: String, private val chiave: String?, private val impronta: String?) {
    init { if (!locale(base)) throw ErroreSyncthing(ProblemaSyncthing.NON_LOCALE) }

    private val fiducia = Fiducia(impronta)
    private val prese by lazy { SSLContext.getInstance("TLS").apply { init(null, arrayOf(fiducia), SecureRandom()) }.socketFactory }
    val improntaVista: String? get() = fiducia.vista

    override fun toString() = "ClienteSyncthing"

    /** C'è Syncthing? Non manda la chiave. */
    fun presente() {
        val o = Json.parseOrNull(chiedi("noauth/health", conChiave = false)) as? JsonObject
        if (o.testo("status") != "OK") throw ErroreSyncthing(ProblemaSyncthing.RISPOSTA_STRANA)
    }

    fun oggetto(percorso: String, vararg q: Pair<String, String>): JsonObject = Json.parseOrNull(chiedi(percorso, *q)) as? JsonObject ?: throw ErroreSyncthing(ProblemaSyncthing.RISPOSTA_STRANA)
    fun elenco(percorso: String, vararg q: Pair<String, String>): List<JsonObject> =
        (Json.parseOrNull(chiedi(percorso, *q)) as? JsonArray ?: throw ErroreSyncthing(ProblemaSyncthing.RISPOSTA_STRANA)).filterIsInstance<JsonObject>()

    private fun chiedi(percorso: String, vararg q: Pair<String, String>, conChiave: Boolean = true): String {
        // su HTTPS la chiave parte solo verso il certificato già accettato
        check(!conChiave || !base.startsWith("https:") || impronta != null)
        val coda = q.joinToString("&") { (k, v) -> "$k=${URLEncoder.encode(v, "UTF-8")}" }
        try {
            val c = URL("$base/rest/$percorso${if (coda.isEmpty()) "" else "?$coda"}").openConnection(java.net.Proxy.NO_PROXY) as HttpURLConnection
            if (c is HttpsURLConnection) {
                c.sslSocketFactory = prese
                // il certificato di Syncthing non riporta 127.0.0.1: vale l'impronta
                c.hostnameVerifier = OGNI_NOME
            }
            c.instanceFollowRedirects = false // un rinvio porterebbe la chiave altrove
            c.connectTimeout = 3_000; c.readTimeout = 15_000; c.useCaches = false
            if (conChiave) c.setRequestProperty("X-API-Key", chiave.orEmpty())
            val codice = c.responseCode
            if (codice >= 400) runCatching { c.errorStream?.use { it.readBytes() } }
            return when (codice) {
                200 -> c.inputStream.use { it.readBytes().decodeToString() }
                401, 403 -> throw ErroreSyncthing(ProblemaSyncthing.CHIAVE_ERRATA)
                404 -> throw NonTrovato()
                in 500..599 -> throw ErroreSyncthing(ProblemaSyncthing.NON_RAGGIUNGIBILE)
                else -> throw ErroreSyncthing(ProblemaSyncthing.RISPOSTA_STRANA)
            }
        } catch (e: ErroreSyncthing) { throw e
        } catch (e: NonTrovato) { throw e
        } catch (_: IOException) {
            throw ErroreSyncthing(if (fiducia.diversa) ProblemaSyncthing.CERTIFICATO_CAMBIATO else ProblemaSyncthing.NON_RAGGIUNGIBILE)
        }
    }

    class NonTrovato : IOException()

    private class Fiducia(private val attesa: String?) : X509TrustManager {
        @Volatile var vista: String? = null
        @Volatile var diversa = false
        override fun checkClientTrusted(c: Array<X509Certificate>, a: String) = throw CertificateException()
        override fun checkServerTrusted(c: Array<X509Certificate>, a: String) {
            val i = MessageDigest.getInstance("SHA-256").digest(c[0].encoded).esadecimale()
            vista = i
            if (attesa != null && attesa != i) { diversa = true; throw CertificateException() }
        }
        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }

    companion object {
        private val OGNI_NOME = HostnameVerifier { _, _ -> true }

        fun locale(indirizzo: String): Boolean {
            val u = runCatching { URL(indirizzo) }.getOrNull() ?: return false
            return u.protocol in setOf("http", "https") && u.userInfo == null && u.path.isEmpty() && u.query == null && u.host in setOf("127.0.0.1", "localhost", "[::1]")
        }

        /** Da «127.0.0.1:8384» all'indirizzo che risponde e all'impronta del certificato. Prova prima HTTPS. */
        fun trova(scritto: String): Pair<String, String?> {
            val t = scritto.trim().trimEnd('/')
            var ultimo = ErroreSyncthing(ProblemaSyncthing.NON_RAGGIUNGIBILE)
            for (u in if ("://" in t) listOf(t) else listOf("https://$t", "http://$t")) try {
                val c = ClienteSyncthing(u, null, null); c.presente(); return u to c.improntaVista
            } catch (e: ErroreSyncthing) { ultimo = e } catch (_: NonTrovato) { ultimo = ErroreSyncthing(ProblemaSyncthing.RISPOSTA_STRANA) }
            throw ultimo
        }
    }
}

private fun Json.parseOrNull(s: String): JsonElement? = runCatching { parseToJsonElement(s) }.getOrNull()
private fun JsonObject?.testo(k: String): String = (this?.get(k) as? JsonPrimitive)?.contentOrNull.orEmpty()
private fun JsonObject?.numero(k: String): Long = (this?.get(k) as? JsonPrimitive)?.doubleOrNull?.toLong() ?: 0
private fun JsonObject?.vero(k: String): Boolean = (this?.get(k) as? JsonPrimitive)?.booleanOrNull ?: false
private fun JsonObject?.oggetti(k: String): List<JsonObject> = (this?.get(k) as? JsonArray)?.filterIsInstance<JsonObject>().orEmpty()

// --- il verdetto ---

object Valuta {
    /** Senza chiave: il segnale prova solo che la cartella è stata aggiunta a Syncthing su questo telefono. */
    fun soloSegnale(s: Segnale?, inArrivo: Int = 0, conflitti: Int = 0): Verdetto = if (s == null) Verdetto(StatoSyncthing.NON_COLLEGATA, listOf("Non ho trovato il segnale di Syncthing in questa cartella.")) else
        Verdetto(StatoSyncthing.COLLEGATA, buildList {
            add(if (s.sotto.isEmpty()) "La cartella è stata aggiunta a Syncthing su questo telefono." else "La cartella sta dentro un'altra già aggiunta a Syncthing su questo telefono.")
            add("Non so se Syncthing è acceso né se i dati sono arrivati altrove.")
            addAll(indizi(s, inArrivo, conflitti))
        })

    private fun indizi(s: Segnale?, inArrivo: Int, conflitti: Int) = buildList {
        if (inArrivo > 0) add(if (inArrivo == 1) "Un file risulta in arrivo." else "$inArrivo file risultano in arrivo.")
        if (conflitti > 0) add(if (conflitti == 1) "C'è una copia in conflitto: l'app la unisce al prossimo giro." else "Ci sono $conflitti copie in conflitto: l'app le unisce al prossimo giro.")
        if (s?.versioni == true) add("Syncthing conserva qui le versioni vecchie dei file.")
    }

    /**
     * Con la chiave. [percorso] è la cartella dei dati sul telefono, [locali] i file dell'app con il percorso visto da lì.
     * Un errore di collegamento non diventa mai «Non collegata» se il segnale c'è.
     */
    fun conChiave(c: ClienteSyncthing, segnale: Segnale?, percorso: String?, locali: Map<String, FileVisto>, inArrivo: Int = 0, conflitti: Int = 0, ora: (Long) -> String = { "" }): Verdetto = try {
        conferma(c, segnale, percorso, locali, indizi(segnale, inArrivo, conflitti), ora)
    } catch (e: ErroreSyncthing) {
        errore(e.problema, segnale)
    } catch (_: ClienteSyncthing.NonTrovato) {
        errore(ProblemaSyncthing.RISPOSTA_STRANA, segnale)
    }

    fun errore(p: ProblemaSyncthing, segnale: Segnale?) = when {
        p == ProblemaSyncthing.NON_RAGGIUNGIBILE -> Verdetto(StatoSyncthing.SPENTO, listOf("La cartella e i contatti funzionano lo stesso; i dati partiranno quando Syncthing torna attivo."), problema = p)
        segnale != null -> Verdetto(StatoSyncthing.COLLEGATA, listOf("Non posso confermare altro. ${p.testo}"), problema = p)
        else -> Verdetto(StatoSyncthing.NON_COLLEGATA, listOf(p.testo), problema = p)
    }

    /** Verificato con la 2.1.7: chi ignora un file risulta averlo, in completion, remoteneed e availability. */
    internal const val AVVERTENZA = "Lo conferma Syncthing adesso. Se l'altro dispositivo ignora dei file, da qui non si vede."
    /** Accanto a uno stato vecchio: lo stesso limite vale per l'ultimo contatto. */
    private const val AVVERTENZA_PASSATA = "Lo diceva Syncthing. Se quel dispositivo ignora dei file, da qui non si vede."

    internal fun pulito(p: String) = p.trimEnd('/').replace(Regex("^/sdcard(?=/|$)"), "/storage/emulated/0")

    private fun conferma(c: ClienteSyncthing, segnale: Segnale?, percorso: String?, locali: Map<String, FileVisto>, indizi: List<String>, ora: (Long) -> String): Verdetto {
        val io = c.oggetto("system/status").testo("myID")
        val cartelle = c.elenco("config/folders")
        // prima l'identificativo scritto nel segnale, poi il percorso più vicino
        val perId = segnale?.idCartella?.let { id -> cartelle.firstOrNull { it.testo("id") == id } }
        val qui = percorso?.let(::pulito)
        val cartella = perId ?: cartelle.filter { qui != null && (qui == pulito(it.testo("path")) || qui.startsWith(pulito(it.testo("path")) + "/")) }.maxByOrNull { it.testo("path").length }
            ?: return Verdetto(StatoSyncthing.NON_COLLEGATA, listOf("Syncthing è attivo, ma questa cartella non è fra quelle che segue."))
        val sotto = if (perId != null) segnale!!.sotto else qui!!.removePrefix(pulito(cartella.testo("path"))).trim('/')
        val id = cartella.testo("id")
        fun mia(nome: String) = sotto.isEmpty() || nome == sotto || nome.startsWith("$sotto/")
        fun solo(vararg r: String) = Verdetto(StatoSyncthing.COLLEGATA, r.toList() + indizi)
        fun inCorso(r: List<String>) = Verdetto(StatoSyncthing.IN_CORSO, r + indizi)

        if (cartella.vero("paused")) return solo("Syncthing è attivo, ma questa cartella è in pausa.")
        val stato = c.oggetto("db/status", "folder" to id)
        stato.testo("error").ifEmpty { stato.testo("invalid") }.takeIf { it.isNotEmpty() }?.let { return solo("Syncthing segnala un problema con questa cartella: aprilo per vedere quale.") }
        val dispositivi = c.elenco("config/devices").associateBy { it.testo("deviceID") }
        val altri = cartella.oggetti("devices").map { it.testo("deviceID") }.filter { it != io }
        if (altri.isEmpty()) return solo("La cartella non è condivisa con nessun altro dispositivo.")

        val note = ArrayList<String>()
        if (cartella.testo("type") == "receiveonly") note += "Su questo telefono la cartella è di sola ricezione: le modifiche fatte qui non partono."

        // 1. quello che manca qui
        val arrivo = if (stato.numero("needTotalItems") == 0L) 0L else if (sotto.isEmpty()) stato.numero("needTotalItems") else {
            val n = c.oggetto("db/need", "folder" to id)
            listOf("progress", "queued", "rest").sumOf { k -> n.oggetti(k).count { mia(it.testo("name")) } }.toLong()
        }
        if (arrivo > 0) note += if (arrivo == 1L) "Manca un elemento da ricevere." else "Mancano $arrivo elementi da ricevere."

        // 2. quello che Syncthing non ha ancora visto
        val noti = registrati(c, id, sotto)
        val nuovi = locali.count { (nome, f) -> noti[nome]?.let { it.first != f.dimensione || kotlin.math.abs(it.second - f.modificato) >= 2_000 } ?: true } + noti.keys.count { it !in locali }
        if (nuovi > 0 && arrivo == 0L) note += if (nuovi == 1) "Una modifica fatta qui non è ancora passata da Syncthing." else "$nuovi modifiche fatte qui non sono ancora passate da Syncthing."

        // 3. quello che manca agli altri
        val connessi = c.oggetto("system/connections")["connections"] as? JsonObject
        val visti = c.oggetto("stats/device")
        val aggiornati = ArrayList<String>(); var manca = false; var passato = false
        for (d in altri) {
            val nome = dispositivi[d].testo("name").ifEmpty { d.take(7) }
            val acceso = (connessi?.get(d) as? JsonObject).vero("connected")
            val quando = runCatching { OffsetDateTime.parse((visti[d] as? JsonObject).testo("lastSeen")).toInstant().toEpochMilli() }.getOrDefault(0L)
            val ultimo = if (acceso) "" else if (quando > 86_400_000L && ora(quando).isNotEmpty()) " (spento o lontano, visto il ${ora(quando)})" else " (spento o lontano)"
            val x = c.oggetto("db/completion", "folder" to id, "device" to d)
            val remoto = x.testo("remoteState")
            if (x.numero("sequence") == 0L || remoto == "notSharing") { note += "$nome: non ha ancora accettato la cartella o non si è mai collegato."; continue }
            var mancano = x.numero("needItems") + x.numero("needDeletes")
            if (mancano > 0 && sotto.isNotEmpty()) mancano = c.oggetto("db/remoteneed", "folder" to id, "device" to d).oggetti("files").count { mia(it.testo("name")) }.toLong()
            when {
                mancano > 0 -> { manca = true; note += "$nome: ${if (mancano == 1L) "manca un elemento" else "mancano $mancano elementi"}$ultimo." }
                !acceso -> { passato = true; note += "$nome: era aggiornato all'ultimo contatto$ultimo." }
                remoto == "paused" -> note += "$nome: ha messo in pausa la cartella."
                else -> aggiornati += nome
            }
        }
        if (passato && aggiornati.isEmpty()) note += AVVERTENZA_PASSATA
        return when {
            arrivo > 0 || nuovi > 0 -> inCorso(note)
            aggiornati.isNotEmpty() -> Verdetto(StatoSyncthing.AGGIORNATA, listOf(AVVERTENZA) + note + indizi, aggiornati)
            manca -> inCorso(note)
            else -> solo(*note.toTypedArray())
        }
    }

    /** I file dell'app nell'indice di Syncthing: nome visto dalla cartella dei dati → dimensione e data. */
    private fun registrati(c: ClienteSyncthing, id: String, sotto: String): Map<String, Pair<Long, Long>> {
        val m = HashMap<String, Pair<Long, Long>>()
        fun metti(prima: String, voci: List<JsonObject>) { for (v in voci) {
            val nome = prima + v.testo("name")
            if (v.testo("type") == "FILE_INFO_TYPE_DIRECTORY") metti("$nome/", v.oggetti("children"))
            else if (FileOrtix.nostro(nome)) m[nome] = v.numero("size") to runCatching { OffsetDateTime.parse(v.testo("modTime")).toInstant().toEpochMilli() }.getOrDefault(0L)
        } }
        try { metti("", c.elenco("db/browse", "folder" to id, "prefix" to sotto, "levels" to "1")) } catch (_: ClienteSyncthing.NonTrovato) {}
        return m
    }
}

/** I file che contano per lo stato: quelli scritti dall'app, senza temporanei né file estranei. */
object FileOrtix {
    val CARTELLE = listOf(Sincronizzatore.CONTATTI, Sincronizzatore.CESTINO, Sincronizzatore.ANTISPAM, "registro")
    fun nostro(nome: String): Boolean {
        if (nome == Sincronizzatore.SEGNO) return true
        val p = nome.split('/')
        return p.size == 2 && p[0] in CARTELLE && !Sincronizzatore.ignorato(p[1])
    }
}

// --- tramite l'app Ortix ---

/** Quello che l'app Ortix dice della cartella che ha assegnato al Telefono. [codice] è uno di quelli del suo client. */
data class DaOrtix(val codice: String, val spiegazione: String, val percorso: String?, val aggiornati: List<String> = emptyList())

object ViaOrtix {
    /** Vero se la cartella dei dati è quella assegnata da Ortix, o sta al suo interno. */
    fun stessaCartella(ortix: String?, dati: String?): Boolean {
        if (ortix.isNullOrBlank() || dati == null) return false
        val o = Valuta.pulito(ortix); val d = Valuta.pulito(dati)
        return d == o || d.startsWith("$o/")
    }

    /**
     * Dopo una conferma chiesta a Ortix: vero se la cartella assegnata va presa subito, senza un secondo tocco.
     * [prima] e [ora] sono quelle assegnate prima della richiesta e al ritorno (null = nessuna: anche annullando).
     * Se i dati sono già lì con l'accesso di Android non si tocca niente; con quello di Ortix lo si riprende.
     */
    fun daPrendere(prima: String?, ora: String?, dati: String?, accessoDiOrtix: Boolean) =
        ora != null && ora != prima && (accessoDiOrtix || !stessaCartella(ora, dati))

    /**
     * Null quando Ortix non sa dire niente di questa cartella: allora valgono la chiave o il segnale, come prima.
     * Vale anche se Ortix non la vede collegata ma c'è una chiave: può essere un altro Syncthing a seguirla.
     */
    fun verdetto(o: DaOrtix?, dati: String?, conChiave: Boolean): Verdetto? {
        if (o == null || !stessaCartella(o.percorso, dati)) return null
        // Ortix a volte spiega con le stesse parole del titolo: non si ripete
        val titoli = StatoSyncthing.entries.map { it.testo }
        val righe = listOf(o.spiegazione).filter { it.isNotBlank() && it.trimEnd('.') !in titoli }
        return when (o.codice) {
            "non_disponibile", "non_assegnata" -> null
            "non_collegata" -> if (conChiave) null else Verdetto(StatoSyncthing.NON_COLLEGATA, righe)
            "aggiornata" -> Verdetto(StatoSyncthing.AGGIORNATA, righe + Valuta.AVVERTENZA, o.aggiornati.ifEmpty { listOf("un altro dispositivo") })
            "in_corso" -> Verdetto(StatoSyncthing.IN_CORSO, righe)
            "spento" -> Verdetto(StatoSyncthing.SPENTO, righe)
            // condivisa, in attesa, in errore o codice nuovo: mai verde
            else -> Verdetto(StatoSyncthing.COLLEGATA, righe)
        }
    }
}
