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

    fun dispositivi(): List<Dispositivo> = read("dispositivi") { cursor ->
        cursor.map {
            Dispositivo(
                it.text("nome").orEmpty(), it.number("collegato") == 1L,
                it.number("aggiornato") == 1L, it.number("visto")
            )
        }
    }.orEmpty()

    fun conflitti(): List<Conflitto> = read("conflitti") { cursor ->
        cursor.map {
            Conflitto(
                it.text("copia").orEmpty(), it.text("originale").orEmpty(),
                it.number("dimensione"), it.number("modificato")
            )
        }
    }.orEmpty()

    /** File che la cartella tiene solo su questo telefono, per via delle regole di esclusione. */
    fun ignorati(): List<String> =
        read("ignorati") { cursor -> cursor.map { it.text("percorso").orEmpty() } }.orEmpty()

    /**
     * Chiede a Ortix di assegnare una cartella: apre la sua schermata di conferma.
     * Al ritorno, in `onResume`, si rilegge [stato]. Falso se non si può chiedere.
     */
    fun richiediCartella(activity: Activity): Boolean = richiedi(activity, METODO_RICHIEDI)

    /**
     * Apre in Ortix la scelta dei dispositivi con cui condividere la cartella dell'app. L'app da sola
     * non condivide niente. Falso se Ortix manca o è una versione che non lo sa fare.
     */
    fun richiediCondivisione(activity: Activity): Boolean = richiedi(activity, METODO_CONDIVIDI)

    /** Apre in Ortix la conferma per smettere di condividere. I file restano. */
    fun richiediRevoca(activity: Activity): Boolean = richiedi(activity, METODO_REVOCA)

    private fun richiedi(activity: Activity, metodo: String): Boolean {
        if (!isGenuine()) return false
        return try {
            val result = context.contentResolver.call(BASE, metodo, null, null) ?: return false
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
        val relative = stato.percorso?.substringAfter("/storage/emulated/0/", "").orEmpty()
        if (relative.isNotEmpty() && Build.VERSION.SDK_INT >= 26) {
            putExtra(
                DocumentsContract.EXTRA_INITIAL_URI, DocumentsContract.buildDocumentUri(
                    "com.android.externalstorage.documents", "primary:$relative"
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

    private fun <T> read(path: String, block: (Cursor) -> T?): T? {
        if (!isGenuine()) return null
        return try {
            context.contentResolver.query(Uri.withAppendedPath(BASE, path), null, null, null, null)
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

    companion object {
        const val PACCHETTO = "it.ortix.file"
        const val AUTORITA = "it.ortix.file.centro"
        const val API = 1
        const val METODO_VERSIONE = "versione"
        const val METODO_RICHIEDI = "richiedi_cartella"
        const val METODO_CONDIVIDI = "condividi"
        const val METODO_REVOCA = "revoca"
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
