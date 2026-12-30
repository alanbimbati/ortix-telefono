package it.ortix.telefono.sync

import android.Manifest
import android.annotation.SuppressLint
import android.app.job.*
import android.content.*
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.CallLog.Calls
import android.provider.ContactsContract
import it.ortix.telefono.antispam.Antispam
import it.ortix.telefono.nucleo.*
import kotlinx.serialization.json.*
import org.fossify.commons.extensions.baseConfig
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

data class ChiamataAltrove(val dispositivo: String, val numero: String, val quando: Long, val durata: Long, val tipo: Int)

object Sincronia {
    private const val PERIODICO = 4101
    private const val MODIFICHE = 4102
    private const val SUBITO = 4103
    const val REGISTRO = "registro"
    private val turno = ReentrantLock()
    val esecutore = Executors.newSingleThreadExecutor()!!

    fun prefs(c: Context) = c.applicationContext.getSharedPreferences("sincronia", Context.MODE_PRIVATE)!!
    private fun radice(c: Context) = File(c.filesDir, "sincronia")

    fun cartella(c: Context): Uri? = prefs(c).getString("cartella", null)?.let(Uri::parse)
    /** La cartella dei dati può essere quella concessa o una sua sottocartella (Ortix/Telefono). */
    fun radiceDocumento(u: Uri): String = if (u.pathSegments.size >= 4 && u.pathSegments[2] == "document") android.provider.DocumentsContract.getDocumentId(u)
        else android.provider.DocumentsContract.getTreeDocumentId(u)

    fun nomeCartella(c: Context): String? = cartella(c)?.let { u -> prefs(c).getString("percorso-ortix", null)?.takeIf { prefs(c).getString("uri-ortix", null) == u.toString() }?.removePrefix("/storage/emulated/0/") } ?: cartella(c)?.let { runCatching { radiceDocumento(it).substringAfter(':').ifEmpty { "Memoria" } }.getOrDefault(it.toString()) }

    private fun dispositivo(c: Context) = prefs(c).getString("dispositivo", null) ?: nuovoDispositivo(c)
    private fun nuovoDispositivo(c: Context) = UUID.randomUUID().toString().replace("-", "").take(12).also { prefs(c).edit().putString("dispositivo", it).commit() }

    private fun contattiPermessi(c: Context) = listOf(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS)
        .all { c.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    /** Crea l'account e lo propone per i contatti nuovi, senza cambiare una scelta già fatta. */
    fun preparaConto(c: Context) {
        if (!contattiPermessi(c)) return
        val nuovo = !Conto.esiste(c)
        Conto.crea(c)
        if (nuovo || c.baseConfig.lastUsedContactSource.isEmpty()) c.baseConfig.lastUsedContactSource = Conto.NOME
    }

    fun scegliCartella(c: Context, uri: Uri) {
        val concessa = android.provider.DocumentsContract.buildTreeDocumentUri(uri.authority, android.provider.DocumentsContract.getTreeDocumentId(uri))
        c.contentResolver.takePersistableUriPermission(concessa, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        turno.withLock {
            // una cartella diversa può essere vuota: non è quella che si è svuotata
            if (cartella(c)?.let { it.authority == uri.authority && radiceDocumento(it) == radiceDocumento(uri) } != true) apriStato(c).dimenticaCartella()
            prefs(c).edit().putString("cartella", uri.toString()).remove("superiore").commit()
        }
        programma(c)
    }

    /** I file restano nella cartella e i contatti restano nel telefono. */
    fun scollega(c: Context) = turno.withLock {
        prefs(c).edit().remove("cartella").remove("rapporto").commit()
        c.getSystemService(JobScheduler::class.java).run { cancel(PERIODICO); cancel(MODIFICHE); cancel(SUBITO) }
    }

    fun programma(c: Context) {
        if (cartella(c) == null) return
        val s = c.getSystemService(JobScheduler::class.java)
        val servizio = ComponentName(c, ServizioSincronia::class.java)
        if (s.getPendingJob(PERIODICO) == null) s.schedule(JobInfo.Builder(PERIODICO, servizio).setPeriodic(15 * 60_000L).setPersisted(true).build())
        if (s.getPendingJob(MODIFICHE) == null) s.schedule(JobInfo.Builder(MODIFICHE, servizio)
            .addTriggerContentUri(JobInfo.TriggerContentUri(ContactsContract.AUTHORITY_URI, JobInfo.TriggerContentUri.FLAG_NOTIFY_FOR_DESCENDANTS))
            .setTriggerContentUpdateDelay(3_000).setTriggerContentMaxDelay(30_000).build())
    }

    fun richiedi(c: Context) {
        if (cartella(c) == null) return
        c.getSystemService(JobScheduler::class.java).schedule(
            JobInfo.Builder(SUBITO, ComponentName(c, ServizioSincronia::class.java)).setMinimumLatency(1_500).setOverrideDeadline(10_000).build())
    }

    /** Un giro completo. Null se non è stata scelta una cartella. */
    fun esegui(c: Context, riempi: Boolean = false, massa: SceltaMassa = SceltaMassa.CHIEDI): Rapporto? = turno.withLock {
        val uri = cartella(c) ?: return null
        val saf = CartellaSaf(c, uri)
        val rapporto = try {
            if (!contattiPermessi(c)) Rapporto(Esito.RUBRICA_NON_LEGGIBILE) else {
                preparaConto(c)
                val stato = apriStato(c)
                var r = Sincronizzatore(dispositivo(c), stato, RubricaAndroid(c), saf).esegui(riempi, massa)
                if (r.daRipetere) r = Sincronizzatore(dispositivo(c), stato, RubricaAndroid(c), saf).esegui(false, massa)
                r
            }
        } catch (e: Exception) {
            Rapporto(Esito.CARTELLA_NON_RAGGIUNGIBILE, dettaglio = "${e.javaClass.simpleName}: ${e.message}")
        }
        val dopo = if (rapporto.esito == Esito.FATTO) try {
            Antispam.unisci(c, sincronizzaRegole(Antispam.documento(c), saf))
            registro(c, saf)
            rapporto
        } catch (e: IOException) {
            rapporto.copy(esito = Esito.CARTELLA_NON_RAGGIUNGIBILE, dettaglio = e.message.orEmpty())
        } else rapporto
        salvaRapporto(c, dopo)
        dopo
    }

    /** Rileggere migliaia di documenti a ogni giro costa secondi: si tengono finché c'è memoria. Solo dentro [turno]. */
    private var statoAperto = java.lang.ref.SoftReference<Stato>(null)
    private fun apriStato(c: Context): Stato = statoAperto.get() ?: Stato(radice(c)).also {
        if (it.rovinato) nuovoDispositivo(c)
        statoAperto = java.lang.ref.SoftReference(it)
    }

    // --- ultimo rapporto, per la schermata ---
    private fun salvaRapporto(c: Context, r: Rapporto) = prefs(c).edit().putString("rapporto", buildJsonObject {
        put("quando", System.currentTimeMillis()); put("esito", r.esito.name); put("contatti", r.contatti); put("conflitti", r.conflitti)
        put("attesa", r.inAttesa.size); put("dettaglio", r.dettaglio); putJsonArray("illeggibili") { r.illeggibili.forEach { add(it) } }
    }.toString()).apply()

    data class Ultimo(val quando: Long, val esito: Esito, val contatti: Int, val conflitti: Int, val attesa: Int, val illeggibili: List<String>, val dettaglio: String)

    fun ultimo(c: Context): Ultimo? = runCatching {
        val o = Json.parseToJsonElement(prefs(c).getString("rapporto", null) ?: return null).jsonObject
        fun i(k: String) = o.getValue(k).jsonPrimitive.int
        Ultimo(o.getValue("quando").jsonPrimitive.long, Esito.valueOf(o.getValue("esito").jsonPrimitive.content), i("contatti"), i("conflitti"), i("attesa"),
            o.getValue("illeggibili").jsonArray.map { it.jsonPrimitive.content }, o.getValue("dettaglio").jsonPrimitive.content)
    }.getOrNull()

    // --- conflitti e cestino ---
    data class Conflitto(val uid: String, val nome: String, val campo: String, val versioni: List<String>)
    data class Cestinato(val uid: String, val nome: String, val quando: Long)

    private val nomiCampi = mapOf("N" to "Nome", "NICKNAME" to "Soprannome", "ORG" to "Azienda", "TITLE" to "Ruolo", "NOTE" to "Note", "BDAY" to "Compleanno", "X-ANNIVERSARY" to "Anniversario", "PHOTO" to "Foto")
    fun nomeCampo(k: String) = nomiCampi[k] ?: k
    fun leggibile(riga: String): String {
        val r = RigaVcard.leggi(riga) ?: return riga
        if (r.nome == "PHOTO") return "Foto (${r.valore.length * 3 / 4 / 1024} kB)"
        if (r.nome == "N") return Contatto.da(mapOf("N" to riga)).nome.toString()
        return Contatto.unesc(r.valore)
    }

    fun conflitti(c: Context): List<Conflitto> = turno.withLock {
        apriStato(c).tutti().filter { !it.value.eliminato }.flatMap { (uid, d) ->
            val nome = Contatto.da(d.valori()).nomeVisibile()
            d.inConflitto().filter { it in RigaVcard.UNICI }.map { Conflitto(uid, nome, it, d.versioni(it)) }
        }
    }

    fun risolvi(c: Context, x: Conflitto, versione: String) {
        turno.withLock { val s = apriStato(c); s[x.uid]?.let { s.salva(x.uid, it.scrivi(dispositivo(c), x.campo, versione)) } }
        esegui(c)
    }

    fun cestino(c: Context): List<Cestinato> = turno.withLock {
        apriStato(c).tutti().filter { it.value.eliminato && !it.value.svuotato }
            .map { (uid, d) -> Cestinato(uid, Contatto.da(d.valori()).nomeVisibile().ifBlank { "Senza nome" }, d.cancellatoIl) }.sortedByDescending { it.quando }
    }

    fun ripristina(c: Context, uid: String) {
        turno.withLock { val s = apriStato(c); s[uid]?.let { s.salva(uid, it.ripristina(dispositivo(c))) } }
        esegui(c)
    }

    // --- registro chiamate, facoltativo: ogni telefono scrive solo il proprio file ---
    fun registroAttivo(c: Context) = prefs(c).getBoolean("registro", false)
    fun attivaRegistro(c: Context, si: Boolean) { prefs(c).edit().putBoolean("registro", si).commit(); esegui(c) }

    @SuppressLint("MissingPermission")
    private fun registro(c: Context, cartella: Cartella) {
        val nome = "${dispositivo(c)}.jsonl"
        val file = cartella.elenca(REGISTRO)
        if (!registroAttivo(c)) {
            if (file.any { it.nome == nome }) cartella.elimina(REGISTRO, nome)
            return
        }
        if (c.checkSelfPermission(Manifest.permission.READ_CALL_LOG) != PackageManager.PERMISSION_GRANTED) return
        val testo = StringBuilder()
        c.contentResolver.query(Calls.CONTENT_URI, arrayOf(Calls.NUMBER, Calls.DATE, Calls.DURATION, Calls.TYPE), "${Calls.DATE}>?",
            arrayOf((System.currentTimeMillis() - 90L * 86_400_000).toString()), "${Calls.DATE} ASC")?.use {
            while (it.moveToNext()) testo.append(buildJsonObject {
                put("numero", it.getString(0).orEmpty()); put("quando", it.getLong(1)); put("durata", it.getLong(2)); put("tipo", it.getInt(3))
            }).append('\n')
        } ?: return
        val byte = testo.toString().toByteArray()
        if (file.none { it.nome == nome } || !cartella.leggi(REGISTRO, nome).contentEquals(byte)) cartella.scrivi(REGISTRO, nome, byte)
    }

    fun chiamateAltrove(c: Context): List<ChiamataAltrove> {
        val cartella = CartellaSaf(c, cartella(c) ?: return emptyList())
        val mio = dispositivo(c)
        return runCatching {
            cartella.elenca(REGISTRO).filter { it.nome.endsWith(".jsonl") && !it.nome.startsWith(mio) && !Sincronizzatore.ignorato(it.nome) }.flatMap { f ->
                cartella.leggi(REGISTRO, f.nome).decodeToString().lines().mapNotNull { r ->
                    // l'ultima riga può essere arrivata a metà
                    runCatching {
                        val o = Json.parseToJsonElement(r).jsonObject
                        ChiamataAltrove(f.nome.take(4), o.getValue("numero").jsonPrimitive.content, o.getValue("quando").jsonPrimitive.long, o.getValue("durata").jsonPrimitive.long, o.getValue("tipo").jsonPrimitive.int)
                    }.getOrNull()
                }
            }.distinct().sortedByDescending { it.quando }
        }.getOrDefault(emptyList())
    }

    internal const val LAVORO_MODIFICHE = MODIFICHE
}

class ServizioSincronia : JobService() {
    override fun onStartJob(p: JobParameters): Boolean {
        Sincronia.esecutore.execute {
            runCatching { Sincronia.esegui(this) }
            jobFinished(p, false)
            // un lavoro legato alle modifiche della rubrica vale una volta sola
            if (p.jobId == Sincronia.LAVORO_MODIFICHE) runCatching { Sincronia.programma(this) }
        }
        return true
    }
    override fun onStopJob(p: JobParameters) = true
}
