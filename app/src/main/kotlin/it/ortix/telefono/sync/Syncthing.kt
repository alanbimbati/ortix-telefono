package it.ortix.telefono.sync

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import it.ortix.centro.CentroOrtix
import it.ortix.telefono.nucleo.*
import it.ortix.telefono.ui.quando
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Riconosce se la cartella dei dati è collegata a Syncthing. Non serve alla sincronizzazione dei contatti: la racconta soltanto. */
object Syncthing {
    const val INDIRIZZO = "127.0.0.1:8384"
    private val APP = listOf("com.github.catfriend1.syncthingfork", "com.nutomic.syncthingandroid")
    const val PAGINA = "https://f-droid.org/packages/com.github.catfriend1.syncthingfork/"

    /** Per aprire l'app, o null se non è installata. */
    fun app(c: Context): Intent? = APP.firstNotNullOfOrNull { c.packageManager.getLaunchIntentForPackage(it) }

    // --- la cartella ---

    /** Percorso leggibile da Syncthing, per esempio /storage/emulated/0/Sync/Ortix. Null se la cartella non è nella memoria del telefono o sulla scheda. */
    fun percorso(c: Context): String? = Sincronia.cartella(c)?.let { if (it.authority == ESTERNA) percorso(Sincronia.radiceDocumento(it)) else daOrtix(c, it) }

    /** La cartella data da Ortix è un documento suo: il percorso è quello che Ortix ha detto quando l'abbiamo presa. */
    private fun daOrtix(c: Context, u: Uri) = Sincronia.prefs(c).takeIf { it.getString("uri-ortix", null) == u.toString() }?.getString("percorso-ortix", null)

    /** Vero se alla cartella dei dati si arriva attraverso Ortix: l'accesso finisce se Ortix la toglie. */
    fun diOrtix(c: Context) = Sincronia.cartella(c).let { it != null && Sincronia.prefs(c).getString("uri-ortix", null) == it.toString() }

    /** Falso se Ortix non ha dato l'accesso: allora resta la scelta di Android. */
    fun usaCartellaOrtix(c: Context, o: CentroOrtix.Stato): Boolean {
        val uri = CentroOrtix(c).accesso(o)?.uri ?: return false
        Sincronia.prefs(c).edit().putString("uri-ortix", uri.toString()).putString("percorso-ortix", o.percorso).commit()
        Sincronia.scegliCartella(c, uri)
        return true
    }
    private fun percorso(id: String): String? {
        val (volume, resto) = id.split(':', limit = 2).takeIf { it.size == 2 } ?: return null
        val radice = when (volume) { "primary" -> "/storage/emulated/0"; "home" -> "/storage/emulated/0/Documents"; else -> "/storage/$volume" }
        return if (resto.isEmpty()) radice else "$radice/$resto"
    }
    private const val ESTERNA = "com.android.externalstorage.documents"

    fun superiore(c: Context): Uri? = Sincronia.prefs(c).getString("superiore", null)?.let(Uri::parse)

    /** L'utente apre una cartella superiore solo per farci cercare il segnale. Falso se non contiene quella dei dati. */
    fun guardaSopra(c: Context, u: Uri): Boolean {
        val dati = Sincronia.cartella(c) ?: return false
        if (!contiene(u, dati)) return false
        c.contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        Sincronia.prefs(c).edit().putString("superiore", u.toString()).commit()
        return true
    }

    private fun contiene(sopra: Uri, dati: Uri): Boolean {
        val s = DocumentsContract.getTreeDocumentId(sopra); val d = Sincronia.radiceDocumento(dati)
        return sopra.authority == dati.authority && d != s && d.startsWith(if (s.endsWith(":")) s else "$s/")
    }

    private data class Voce(val id: String, val nome: String, val dimensione: Long, val modificato: Long)
    private fun figli(c: Context, albero: Uri, id: String): List<Voce> =
        c.contentResolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(albero, id),
            arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED), null, null, null)?.use {
            buildList { while (it.moveToNext()) add(Voce(it.getString(0), it.getString(1).orEmpty(), it.getLong(2), it.getLong(3))) }
        }.orEmpty()

    private fun livello(c: Context, albero: Uri, id: String, sotto: String): Livello {
        val voci by lazy { figli(c, albero, id) }
        return Livello(sotto, { voci.map { it.nome } }, {
            voci.first { it.nome == CercaSegnale.SEGNALE }.let { s -> figli(c, albero, s.id) }.filter { it.dimensione in 1..4096 }.take(5).map { v ->
                c.contentResolver.openInputStream(DocumentsContract.buildDocumentUriUsingTree(albero, v.id))!!.use { it.readBytes().decodeToString() }
            }
        })
    }

    private fun livelli(c: Context, dati: Uri): List<Livello> = buildList {
        val id = Sincronia.radiceDocumento(dati)
        add(livello(c, dati, id, ""))
        val sopra = superiore(c)?.takeIf { it.authority == ESTERNA && contiene(it, dati) } ?: return@buildList
        val cima = DocumentsContract.getTreeDocumentId(sopra)
        var su = id
        while (su != cima) {
            su = if ('/' in su) su.substringBeforeLast('/') else su.substringBefore(':') + ":"
            if (su.length < cima.length) break
            add(livello(c, sopra, su, id.removePrefix(su).trim('/')))
        }
    }

    // --- lo stato ---

    /** [ortix] è null se l'app Ortix non c'è, è vecchia o non riconosce questa app; [viaOrtix] se lo stato viene da lì. */
    data class Quadro(val verdetto: Verdetto, val segnale: Boolean, val conChiave: Boolean, val percorso: String?, val installata: Boolean,
        val ortix: CentroOrtix.Stato? = null, val viaOrtix: Boolean = false)

    /** Da chiamare fuori dal thread principale. Non lancia mai: qualunque guaio diventa uno stato più prudente. */
    fun quadro(c: Context): Quadro {
        val dati = Sincronia.cartella(c)
        val percorso = percorso(c)
        val segnale = dati?.let { runCatching { CercaSegnale.cerca(livelli(c, it)) }.getOrNull() }
        val chiave = Collegamento.leggi(c)
        val centro = CentroOrtix(c)
        val ortix = runCatching { centro.stato() }.getOrNull()?.takeIf { it.disponibile }
        val daOrtix = ortix?.let { o ->
            val aggiornati = if (o.aggiornata) centro.dispositivi().filter { it.aggiornato }.map { it.nome } else emptyList()
            ViaOrtix.verdetto(DaOrtix(o.codice, o.spiegazione, o.percorso, aggiornati), percorso, chiave != null)
        }
        val v = daOrtix ?: if (dati == null) Verdetto(StatoSyncthing.NON_COLLEGATA, listOf("Prima scegli una cartella.")) else runCatching {
            val file = HashMap<String, FileVisto>(); var arrivo = 0; var conflitti = 0
            val cima = figli(c, dati, Sincronia.radiceDocumento(dati))
            fun metti(prima: String, voci: List<Voce>) = voci.forEach { f ->
                if (CercaSegnale.inArrivo(f.nome)) arrivo++ else if (CercaSegnale.inConflitto(f.nome)) conflitti++
                if (FileOrtix.nostro(prima + f.nome)) file[prima + f.nome] = FileVisto(f.nome, f.dimensione, f.modificato)
            }
            metti("", cima)
            cima.filter { it.nome in FileOrtix.CARTELLE }.forEach { metti("${it.nome}/", figli(c, dati, it.id)) }
            if (chiave == null) Valuta.soloSegnale(segnale, arrivo, conflitti)
            else Valuta.conChiave(ClienteSyncthing(chiave.indirizzo, chiave.chiave, chiave.impronta), segnale, percorso, file, arrivo, conflitti, ::quando)
        }.getOrElse { Valuta.soloSegnale(segnale) }
        return Quadro(v, segnale != null, chiave != null, percorso, app(c) != null, ortix, daOrtix != null)
    }
}

/** Indirizzo, certificato e chiave API. La chiave è cifrata con una chiave AES che non esce dall'Android Keystore. */
class Collegamento(val indirizzo: String, val chiave: String, val impronta: String?) {
    override fun toString() = "Collegamento"

    companion object {
        private const val ALIAS = "ortix_telefono_syncthing"
        private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("syncthing", Context.MODE_PRIVATE)

        /** Cerca Syncthing, prova la chiave e solo se funziona la salva. */
        fun collega(c: Context, indirizzo: String, impronta: String?, chiave: String) {
            if (!ChiaveSyncthing.plausibile(chiave)) throw ErroreSyncthing(ProblemaSyncthing.CHIAVE_ERRATA)
            ClienteSyncthing(indirizzo, chiave, impronta).oggetto("system/status")
            val cifra = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, segreta()) }
            val dati = Base64.encodeToString(cifra.iv + cifra.doFinal(chiave.toByteArray()), Base64.NO_WRAP)
            prefs(c).edit().putString("indirizzo", indirizzo).putString("impronta", impronta).putString("chiave", dati).commit()
        }

        fun leggi(c: Context): Collegamento? = runCatching {
            val p = prefs(c)
            val b = Base64.decode(p.getString("chiave", null) ?: return null, Base64.NO_WRAP)
            val cifra = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, segreta(), GCMParameterSpec(128, b, 0, 12)) }
            Collegamento(p.getString("indirizzo", null) ?: return null, String(cifra.doFinal(b, 12, b.size - 12)), p.getString("impronta", null))
        }.getOrNull()

        fun cancella(c: Context) {
            prefs(c).edit().clear().commit()
            runCatching { KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(ALIAS) }
        }

        private fun segreta(): SecretKey {
            val k = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            (k.getKey(ALIAS, null) as SecretKey?)?.let { return it }
            return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
                init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build())
            }.generateKey()
        }
    }
}
