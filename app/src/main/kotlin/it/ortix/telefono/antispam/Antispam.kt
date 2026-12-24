package it.ortix.telefono.antispam

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.provider.BlockedNumberContract.BlockedNumbers
import android.provider.CallLog.Calls
import android.provider.ContactsContract.PhoneLookup
import it.ortix.telefono.nucleo.*
import it.ortix.telefono.sync.Sincronia
import java.io.File
import java.io.IOException
import java.util.UUID

/** Regole, liste e ricerche che servono al filtro. Tutto resta nella memoria privata dell'app. */
object Antispam {
    private const val DISPOSITIVO = "dispositivo-regole"
    private const val GIORNI_CHIAMATI = 7L
    private var doc: Doc? = null
    private var liste: List<ListaSpam>? = null

    fun prefs(c: Context) = c.applicationContext.getSharedPreferences("antispam", Context.MODE_PRIVATE)!!
    private fun radice(c: Context) = File(c.filesDir, "antispam").apply { mkdirs() }
    private fun fileRegole(c: Context) = File(radice(c), "regole.json")
    fun cartellaListe(c: Context) = File(radice(c), "liste").apply { mkdirs() }

    private fun dispositivo(c: Context): String = prefs(c).getString(DISPOSITIVO, null) ?: nuovoDispositivo(c)
    private fun nuovoDispositivo(c: Context): String {
        val id = "r" + UUID.randomUUID().toString().replace("-", "").take(12)
        prefs(c).edit().putString(DISPOSITIVO, id).commit()
        return id
    }

    @Synchronized
    fun documento(c: Context): Doc = doc ?: run {
        val f = fileRegole(c)
        val letto = if (!f.exists()) Doc() else RegoleDoc.leggi(f.readBytes()) ?: run {
            // regole illeggibili: non si blocca nulla e i contatori ripartono con un'identità nuova
            f.renameTo(File(f.path + ".rovinato")); nuovoDispositivo(c); Doc()
        }
        letto.also { doc = it }
    }

    fun regole(c: Context): RegoleSpam = RegoleDoc.regole(documento(c))

    @Synchronized
    fun scrivi(c: Context, chiave: String, valore: String?) {
        val d = documento(c)
        if (d.versioni(chiave) == listOfNotNull(valore)) return
        salva(c, d.scrivi(dispositivo(c), chiave, valore))
        Sincronia.richiedi(c)
    }

    /** Porta dentro le modifiche arrivate dalla cartella senza perdere quelle fatte nel frattempo. */
    @Synchronized
    fun unisci(c: Context, altro: Doc) { val u = documento(c).unisci(altro); if (u != documento(c)) salva(c, u) }

    private fun salva(c: Context, d: Doc) { Stato.atomica(fileRegole(c), RegoleDoc.scrivi(d)); doc = d }

    fun blocca(c: Context, numero: String, azione: Azione = Azione.RIFIUTA, nota: String = "", ancheInRubrica: Boolean = false): Boolean {
        val k = Numeri.chiave(numero) ?: return false
        if (Emergenza.numero(c, numero)) return false
        scrivi(c, RegoleDoc.numero(k), RegoleDoc.valore(Regola(azione, nota, ancheInRubrica)))
        scrivi(c, RegoleDoc.eccezione(k), null)
        return true
    }

    fun bloccaPrefisso(c: Context, prefisso: String, azione: Azione, nota: String = ""): Boolean {
        val k = Numeri.chiavePrefisso(prefisso) ?: return false
        // +39 bloccherebbe tutta l'Italia
        if (k.length < 3 || "+39".startsWith(k)) return false
        scrivi(c, RegoleDoc.prefisso(k), RegoleDoc.valore(Regola(azione, nota)))
        return true
    }

    fun sblocca(c: Context, numero: String) { Numeri.chiave(numero)?.let { scrivi(c, RegoleDoc.numero(it), null) } }

    /** Il numero passa sempre, qualunque regola lo colpisca. */
    fun consentiSempre(c: Context, numero: String, nota: String = "") {
        val k = Numeri.chiave(numero) ?: return
        scrivi(c, RegoleDoc.numero(k), null)
        scrivi(c, RegoleDoc.eccezione(k), nota.ifBlank { "consentito" })
    }

    fun bloccato(c: Context, numero: String): Boolean = Numeri.chiave(numero)?.let { it in regole(c).numeri } == true

    @Synchronized
    fun liste(c: Context): List<ListaSpam> = liste ?: cartellaListe(c).listFiles().orEmpty().filter { it.extension == "csv" }.sortedBy { it.name }
        .mapNotNull { f -> runCatching { f.useLines { ListaSpam.leggi(f.nameWithoutExtension, it) } }.getOrNull() }.also { liste = it }

    @Synchronized
    fun importaLista(c: Context, nome: String, byte: ByteArray): Int {
        val sicuro = nome.substringBeforeLast('.').replace(Regex("[^\\p{L}\\d _.-]"), "_").take(60).ifBlank { "lista" }
        val lista = ListaSpam.leggi(sicuro, byte.decodeToString().lineSequence())
        if (lista.dimensione == 0) throw IOException("Nel file non c'è nessun numero riconoscibile")
        Stato.atomica(File(cartellaListe(c), "$sicuro.csv"), byte)
        liste = null
        return lista.dimensione
    }

    @Synchronized
    fun eliminaLista(c: Context, nome: String) { File(cartellaListe(c), "$nome.csv").delete(); liste = null }

    fun contesto(c: Context) = Contesto(
        emergenza = { Emergenza.numero(c, it) },
        emergenzaRecente = Emergenza.recente(c),
        rubrica = { inRubrica(c, it) },
        chiamatoDiRecente = { chiamato(c, it) },
        lista = { k -> liste(c).firstNotNullOfOrNull { it.cerca(k) } },
    )

    private fun inRubrica(c: Context, numero: String): InRubrica {
        for (n in setOfNotNull(numero, Numeri.chiave(numero))) {
            val cursore = try {
                c.contentResolver.query(Uri.withAppendedPath(PhoneLookup.CONTENT_FILTER_URI, Uri.encode(n)), arrayOf(PhoneLookup._ID), null, null, null)
            } catch (_: SecurityException) { null } ?: return InRubrica.IGNOTO
            cursore.use { if (it.count > 0) return InRubrica.SI }
        }
        return InRubrica.NO
    }

    @SuppressLint("MissingPermission")
    private fun chiamato(c: Context, chiave: String): Boolean {
        val dal = System.currentTimeMillis() - GIORNI_CHIAMATI * 86_400_000
        c.contentResolver.query(Calls.CONTENT_URI, arrayOf(Calls.NUMBER), "${Calls.TYPE}=? AND ${Calls.DATE}>?",
            arrayOf(Calls.OUTGOING_TYPE.toString(), dal.toString()), null)?.use {
            while (it.moveToNext()) if (Numeri.chiave(it.getString(0)) == chiave) return true
        }
        return false
    }

    /** Numeri già bloccati nelle impostazioni di Android, visibili solo all'app Telefono predefinita. */
    fun bloccatiDaAndroid(c: Context): List<String> = runCatching {
        c.contentResolver.query(BlockedNumbers.CONTENT_URI, arrayOf(BlockedNumbers.COLUMN_ORIGINAL_NUMBER), null, null, null)?.use {
            buildList { while (it.moveToNext()) it.getString(0)?.let(::add) }
        }
    }.getOrNull().orEmpty()

    /** Android applica la propria lista prima della nostra e ignora le eccezioni: conviene averne una sola. */
    fun spostaDaAndroid(c: Context): Int = bloccatiDaAndroid(c).count { n ->
        blocca(c, n, nota = "Dalla lista di Android") &&
            c.contentResolver.delete(BlockedNumbers.CONTENT_URI, "${BlockedNumbers.COLUMN_ORIGINAL_NUMBER}=?", arrayOf(n)) > 0
    }
}
