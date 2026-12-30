package it.ortix.telefono.registra

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.Settings
import it.ortix.telefono.nucleo.Registrazione
import it.ortix.telefono.sync.CartellaOrtix
import java.io.File
import java.util.concurrent.Executors

/** Registra dal microfono e mette i file in Ortix/Registrazioni. Niente qui deve poter disturbare una chiamata. */
object Registratore {
    const val CARTELLA = "Registrazioni"
    private val coda = Executors.newSingleThreadExecutor()
    private var registratore: MediaRecorder? = null
    private var file: File? = null

    data class Voce(val nome: String, val uri: Uri, val byte: Long)

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("registrazioni", Context.MODE_PRIVATE)
    fun attiva(c: Context) = prefs(c).getBoolean("attiva", false)
    fun vivavoce(c: Context) = prefs(c).getBoolean("vivavoce", true)
    fun imposta(c: Context, chiave: String, si: Boolean) = prefs(c).edit().putBoolean(chiave, si).apply()

    fun microfono(c: Context) = c.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun servizioAcceso(c: Context): Boolean {
        val mio = ComponentName(c, ServizioRegistrazione::class.java)
        return Settings.Secure.getString(c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
            .split(':').any { ComponentName.unflattenFromString(it) == mio }
    }

    fun pronta(c: Context) = attiva(c) && microfono(c) && servizioAcceso(c)
    val inCorso get() = registratore != null

    /** Il file nasce nella memoria privata: va nella cartella a chiamata finita. */
    fun avvia(c: Context, numero: String?) {
        if (registratore != null || !pronta(c)) return
        val f = File(File(c.filesDir, "registrazioni").apply { mkdirs() }, Registrazione.nome(System.currentTimeMillis(), numero))
        @Suppress("DEPRECATION")
        val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(c) else MediaRecorder()
        runCatching {
            r.setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioSamplingRate(44100)
            r.setAudioEncodingBitRate(64000)
            r.setOutputFile(f.absolutePath)
            r.prepare()
            r.start()
            registratore = r
            file = f
        }.onFailure { r.release(); f.delete() }
    }

    fun ferma(c: Context) {
        val r = registratore ?: return
        registratore = null
        // stop fallisce se non è arrivato nessun suono: il file è vuoto e si butta
        val buono = runCatching { r.stop() }.isSuccess
        r.release()
        if (!buono) file?.delete()
        file = null
        val app = c.applicationContext
        coda.execute { runCatching { sposta(app) } }
    }

    /** Porta nella cartella Ortix quello che è ancora nella memoria privata. */
    fun sposta(c: Context) {
        val albero = CartellaOrtix.albero(c) ?: return
        val attesa = File(c.filesDir, "registrazioni").listFiles().orEmpty().filter { it != file && it.length() > 0 }
        if (attesa.isEmpty()) return
        val dove = CartellaOrtix.sotto(c, albero, CARTELLA)
        for (f in attesa) {
            val nuovo = DocumentsContract.createDocument(c.contentResolver, dove, "audio/mp4", f.name) ?: continue
            c.contentResolver.openOutputStream(nuovo, "wt")?.use { out -> f.inputStream().use { it.copyTo(out) } } ?: continue
            f.delete()
        }
    }

    fun elenco(c: Context): List<Voce> = runCatching {
        sposta(c)
        val albero = CartellaOrtix.albero(c) ?: return emptyList()
        val id = DocumentsContract.getDocumentId(CartellaOrtix.sotto(c, albero, CARTELLA))
        c.contentResolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(albero, id),
            arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_SIZE), null, null, null)?.use {
            buildList { while (it.moveToNext()) add(Voce(it.getString(1), DocumentsContract.buildDocumentUriUsingTree(albero, it.getString(0)), it.getLong(2))) }
        }.orEmpty().sortedByDescending { it.nome }
    }.getOrDefault(emptyList())

    fun elimina(c: Context, v: Voce) { runCatching { DocumentsContract.deleteDocument(c.contentResolver, v.uri) } }
}
