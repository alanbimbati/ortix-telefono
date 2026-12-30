package it.ortix.centro

import android.app.Activity
import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.DocumentsContract
import java.io.File
import java.security.MessageDigest

/**
 * Collegamento al centro di sincronizzazione di Ortix.
 *
 * Un solo file, senza dipendenze: si può usare come modulo o copiare. Nessuna funzione lancia
 * eccezioni se Ortix manca, è vecchio o rifiuta: torna [Stato] con `disponibile` falso, e
 * l'app continua come prima. Le letture parlano con un altro processo: vanno fatte fuori dal
 * thread principale.
 */
class CentroOrtix(context: Context) {
    private val context = context.applicationContext

    /** Che cosa sa il centro della cartella di quest'app. */
    class Stato internal constructor(
        /** Falso se Ortix manca, è troppo vecchio o non riconosce quest'app. */
        @JvmField val disponibile: Boolean,
        /** Uno dei codici di [Codici]. */
        @JvmField val codice: String,
        /** Frase pronta da mostrare, in italiano. */
        @JvmField val spiegazione: String,
        /** Percorso della cartella assegnata, o null. Per leggerla davvero vedi [accesso]. */
        @JvmField val percorso: String?,
        /** La stessa cartella come documento, già autorizzata per quest'app. */
        @JvmField val uri: Uri?,
        /** Ultimo file arrivato da un altro dispositivo, in millisecondi; 0 se non si sa. */
        @JvmField val ultimoArrivo: Long,
        @JvmField val conflitti: Int
    ) {
        val assegnata: Boolean get() = percorso != null
        /** Vero solo se in questo momento un altro dispositivo ha tutto. */
        val aggiornata: Boolean get() = codice == Codici.AGGIORNATA
    }

    class Dispositivo internal constructor(
        @JvmField val nome: String,
        @JvmField val collegato: Boolean,
        /** Collegato adesso e senza niente che manchi. */
        @JvmField val aggiornato: Boolean,
        /** Ultima volta visto, in millisecondi; 0 se non si sa. */
        @JvmField val visto: Long
    )

    /** I percorsi sono relativi alla cartella dell'app. */
    class Conflitto internal constructor(
        @JvmField val copia: String,
        @JvmField val originale: String,
        @JvmField val dimensione: Long,
        @JvmField val modificato: Long
    )

    /** Come arrivare ai file senza chiedere niente, quando si può. */
    class Accesso internal constructor(
        /** Non null se l'app legge e scrive già lì con `java.io.File`. */
        @JvmField val cartella: File?,
        /** Non null se il centro ha dato l'accesso tramite documenti. */
        @JvmField val uri: Uri?
    )

    /** Una delle cartelle di cui quest'app può sapere lo stato (contratto 2). */
    class Cartella internal constructor(
        @JvmField val percorso: String,
        /** Uno dei codici di [Codici]. */
        @JvmField val codice: String,
        @JvmField val spiegazione: String,
        @JvmField val conflitti: Int,
        @JvmField val ultimoArrivo: Long,
        /** È la cartella assegnata all'app. */
        @JvmField val assegnata: Boolean,
        @JvmField val condivisa: Boolean,
        /** Identificativo e titolo dalla scheda dell'album, o vuoti. */
        @JvmField val albumId: String,
        @JvmField val titolo: String
    ) {
        /** Vero solo se in questo momento un altro dispositivo ha tutto. */
        val aggiornata: Boolean get() = codice == Codici.AGGIORNATA
    }

    fun interface Ascolto {
        fun cambiato()
    }

    /** Vero se c'è l'Ortix autentico e parla questa versione dell'API. */
    fun disponibile(): Boolean = isGenuine() && try {
        val result = context.contentResolver.call(BASE, METODO_VERSIONE, null, null)
        (result?.getInt(VERSIONE) ?: 0) >= API
    } catch (e: Exception) {
        false
    }

    /** 0 se Ortix manca o rifiuta; 1 fino alla 0.8.1; 2 dalla 0.9.0, con più cartelle per app. */
    fun contratto(): Int {
        if (!isGenuine()) return 0
        return try {
            val result = context.contentResolver.call(BASE, METODO_VERSIONE, null, null) ?: return 0
            if (result.getInt(VERSIONE) < API) 0 else result.getInt(CONTRATTO, 1)
        } catch (e: Exception) {
            0
        }
    }

    fun cartelle(): List<Cartella> = read("cartelle") { cursor -> cursor.map { it.cartella() } }.orEmpty()

    /** Lo stato di una cartella (o sottocartella) che l'app può vedere, altrimenti null. */
    fun cartella(percorso: String): Cartella? =
        read("cartella", percorso) { cursor -> if (cursor.moveToFirst()) cursor.cartella() else null }

    fun dispositivi(percorso: String): List<Dispositivo> =
        read("cartella_dispositivi", percorso) { cursor -> cursor.map { it.dispositivo() } }.orEmpty()

    fun conflitti(percorso: String): List<Conflitto> =
        read("cartella_conflitti", percorso) { cursor -> cursor.map { it.conflitto() } }.orEmpty()

    fun ignorati(percorso: String): List<String> =
        read("cartella_ignorati", percorso) { cursor -> cursor.map { it.text("percorso").orEmpty() } }.orEmpty()

    /**
     * Chiede a Ortix di condividere [percorso] senza farlo diventare la cartella dell'app: i dispositivi
     * si scelgono lì. Con [tipo] ([ALBUM_FOTO] o [ALBUM_MUSICA]) è un album, con [titolo] facoltativo.
     * Falso se Ortix manca o ha un contratto sotto 2.
     */
    @JvmOverloads
    fun richiediCondivisioneCartella(
        activity: Activity, percorso: String, tipo: String? = null, titolo: String? = null
    ): Boolean = richiedi(activity, METODO_CONDIVIDI_CARTELLA, percorso, Bundle().apply {
        putString(TIPO, tipo)
        putString(TITOLO, titolo)
    })

    fun stato(): Stato = read("stato") { cursor ->
        if (!cursor.moveToFirst()) return@read null
        Stato(
            true, cursor.text("codice") ?: Codici.SCONOSCIUTO, cursor.text("spiegazione").orEmpty(),
            cursor.text("percorso"), cursor.text("uri")?.let { Uri.parse(it) },
            cursor.number("ultimo_arrivo"), cursor.number("conflitti").toInt()
        )
    } ?: Stato(
        false, Codici.NON_DISPONIBILE,
        "Ortix non c'è, è una versione vecchia o non riconosce quest'app.", null, null, 0, 0
    )

    fun dispositivi(): List<Dispositivo> =
        read("dispositivi") { cursor -> cursor.map { it.dispositivo() } }.orEmpty()

    fun conflitti(): List<Conflitto> =
        read("conflitti") { cursor -> cursor.map { it.conflitto() } }.orEmpty()

    /** File che la cartella tiene solo su questo telefono, per via delle regole di esclusione. */
    fun ignorati(): List<String> =
        read("ignorati") { cursor -> cursor.map { it.text("percorso").orEmpty() } }.orEmpty()

    /**
     * Chiede a Ortix di assegnare una cartella: apre la sua schermata di conferma.
     * [percorso] è la cartella che l'app usa o propone: Ortix la mostra, e decide la persona.
     * Al ritorno, in `onResume`, si rilegge [stato]. Falso se non si può chiedere.
     */
    @JvmOverloads
    fun richiediCartella(activity: Activity, percorso: String? = null): Boolean =
        richiedi(activity, METODO_RICHIEDI, percorso)

    /**
     * Apre in Ortix la scelta dei dispositivi con cui condividere la cartella dell'app. L'app da sola
     * non condivide niente. Falso se Ortix manca o è una versione che non lo sa fare.
     */
    fun richiediCondivisione(activity: Activity): Boolean = richiedi(activity, METODO_CONDIVIDI)

    /** Apre in Ortix la conferma per smettere di condividere. I file restano. */
    fun richiediRevoca(activity: Activity): Boolean = richiedi(activity, METODO_REVOCA)

    private fun richiedi(
        activity: Activity, metodo: String, percorso: String? = null, extras: Bundle? = null
    ): Boolean {
        if (!isGenuine()) return false
        return try {
            val result = context.contentResolver.call(BASE, metodo, percorso, extras) ?: return false
            @Suppress("DEPRECATION")
            val pending = result.getParcelable<PendingIntent>(APRI) ?: return false
            val options = if (Build.VERSION.SDK_INT >= 34) {
                @Suppress("DEPRECATION")
                ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(
                    ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                ).toBundle()
            } else {
                null
            }
            activity.startIntentSender(pending.intentSender, null, 0, 0, 0, options)
            true
        } catch (e: Exception) {
            false
        }
    }

    /**
     * Zero tocchi: prima il percorso, se l'app ci arriva già, poi l'accesso dato dal centro.
     * Null se non c'è una cartella assegnata; allora resta [scelta].
     */
    fun accesso(stato: Stato): Accesso? {
        val directory = stato.percorso?.let { File(it) }
        if (directory != null && canUse(directory)) return Accesso(directory, stato.uri)
        val uri = stato.uri ?: return null
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        return try {
            // Così l'accesso resta dopo un riavvio.
            context.contentResolver.takePersistableUriPermission(uri, flags)
            Accesso(null, uri)
        } catch (e: SecurityException) {
            null
        }
    }

    /** Elencare non basta: con lo spazio isolato si vede la cartella ma non i file degli altri. */
    private fun canUse(directory: File): Boolean {
        val all = when {
            Build.VERSION.SDK_INT >= 30 -> android.os.Environment.isExternalStorageManager()
            Build.VERSION.SDK_INT >= 23 -> context.checkSelfPermission(
                android.Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
            else -> true
        }
        return all && directory.canRead() && directory.canWrite()
    }

    /** Ripiego: la scelta di sistema, già aperta sulla cartella giusta. Bastano due tocchi. */
    fun scelta(stato: Stato): Intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
        val document = stato.percorso?.let { Percorsi.documento(it) }
        if (document != null && Build.VERSION.SDK_INT >= 26) {
            putExtra(
                DocumentsContract.EXTRA_INITIAL_URI, DocumentsContract.buildDocumentUri(
                    "com.android.externalstorage.documents", document
                )
            )
        }
    }

    /** Avvisa a ogni cambiamento, sul thread principale. Per smettere: [smetti]. */
    fun osserva(ascolto: Ascolto): Any? {
        if (!isGenuine()) return null
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) = ascolto.cambiato()
        }
        return try {
            context.contentResolver.registerContentObserver(BASE, true, observer)
            observer
        } catch (e: SecurityException) {
            null
        }
    }

    fun smetti(osservatore: Any?) {
        (osservatore as? ContentObserver)?.let { context.contentResolver.unregisterContentObserver(it) }
    }

    private fun Cursor.cartella() = Cartella(
        text("percorso").orEmpty(), text("codice") ?: Codici.SCONOSCIUTO, text("spiegazione").orEmpty(),
        number("conflitti").toInt(), number("ultimo_arrivo"), number("assegnata") == 1L,
        number("condivisa") == 1L, text("album_id").orEmpty(), text("titolo").orEmpty()
    )

    private fun Cursor.dispositivo() = Dispositivo(
        text("nome").orEmpty(), number("collegato") == 1L, number("aggiornato") == 1L, number("visto")
    )

    private fun Cursor.conflitto() = Conflitto(
        text("copia").orEmpty(), text("originale").orEmpty(), number("dimensione"), number("modificato")
    )

    private fun <T> read(path: String, percorso: String? = null, block: (Cursor) -> T?): T? {
        if (!isGenuine()) return null
        return try {
            val uri = Uri.withAppendedPath(BASE, path).buildUpon()
                .apply { if (percorso != null) appendQueryParameter("percorso", percorso) }.build()
            context.contentResolver.query(uri, null, null, null, null)
                ?.use(block)
        } catch (e: Exception) {
            // Centro rifiutato, spento o aggiornato in questo momento: per chi chiama è uguale.
            null
        }
    }

    private fun Cursor.text(name: String): String? =
        getColumnIndex(name).takeIf { it >= 0 && !isNull(it) }?.let { getString(it) }

    private fun Cursor.number(name: String): Long =
        getColumnIndex(name).takeIf { it >= 0 && !isNull(it) }?.let { getLong(it) } ?: 0

    private fun <T> Cursor.map(block: (Cursor) -> T): List<T> {
        val result = mutableListOf<T>()
        while (moveToNext()) result += block(this)
        return result
    }

    /** Un'altra app potrebbe usare lo stesso nome dove Ortix non è installato. */
    private fun isGenuine(): Boolean = impronta(context, PACCHETTO) == IMPRONTA

    object Codici {
        const val NON_DISPONIBILE = "non_disponibile"
        const val NON_ASSEGNATA = "non_assegnata"
        /** Assegnata, ma nessun Syncthing la tiene uguale altrove. */
        const val NON_COLLEGATA = "non_collegata"
        /** Condivisa, ma nessun altro dispositivo confermato adesso. */
        const val COLLEGATA = "collegata"
        const val SPENTO = "spento"
        /** Aspetta Wi-Fi, carica o altro. */
        const val ATTESA = "attesa"
        const val IN_CORSO = "in_corso"
        const val AGGIORNATA = "aggiornata"
        const val ERRORE = "errore"
        const val IGNORATA = "ignorata"
        const val SCONOSCIUTO = "sconosciuto"
    }

    /** Sta a parte perché funzioni anche senza Android, nelle prove. */
    object Percorsi {
        /**
         * L'identificativo del selettore di Android per un percorso: `primary:…` per la memoria interna di
         * qualunque utente, `XXXX-XXXX:…` per una scheda. Null per tutto il resto.
         */
        @JvmStatic
        fun documento(percorso: String): String? {
            Regex("^/storage/emulated/\\d+/(.+)$").find(percorso)?.let { return "primary:${it.groupValues[1]}" }
            return Regex("^/storage/([0-9A-Fa-f]{4}-[0-9A-Fa-f]{4})/(.+)$").find(percorso)
                ?.let { "${it.groupValues[1]}:${it.groupValues[2]}" }
        }
    }

    companion object {
        const val PACCHETTO = "it.ortix.file"
        const val AUTORITA = "it.ortix.file.centro"
        const val API = 1
        const val METODO_VERSIONE = "versione"
        const val METODO_RICHIEDI = "richiedi_cartella"
        const val METODO_CONDIVIDI = "condividi"
        const val METODO_REVOCA = "revoca"
        const val METODO_CONDIVIDI_CARTELLA = "condividi_cartella"
        const val CONTRATTO = "contratto"
        const val CONTRATTO_ATTUALE = 2
        const val TIPO = "tipo"
        const val TITOLO = "titolo"
        const val ALBUM_FOTO = "foto"
        const val ALBUM_MUSICA = "musica"
        const val VERSIONE = "versione"
        const val APRI = "apri"
        @JvmField val BASE: Uri = Uri.parse("${ContentResolver.SCHEME_CONTENT}://$AUTORITA/v$API")

        /** Certificato con cui è firmato Ortix. */
        private const val IMPRONTA =
            "034aeb03a39aeec90e25d7291ee2558b75f4d5ce8c19a12daeb0c0f58e0eb016"

        /** SHA-256 dell'unico certificato con cui è firmata l'app, o null. */
        @JvmStatic
        fun impronta(context: Context, pacchetto: String): String? = try {
            val signers = if (Build.VERSION.SDK_INT >= 28) {
                context.packageManager
                    .getPackageInfo(pacchetto, PackageManager.GET_SIGNING_CERTIFICATES)
                    .signingInfo?.apkContentsSigners
            } else {
                @Suppress("DEPRECATION")
                context.packageManager
                    .getPackageInfo(pacchetto, PackageManager.GET_SIGNATURES).signatures
            }
            signers?.singleOrNull()?.let { signer ->
                MessageDigest.getInstance("SHA-256").digest(signer.toByteArray())
                    .joinToString("") { "%02x".format(it) }
            }
        } catch (e: PackageManager.NameNotFoundException) {
            null
        }
    }
}
