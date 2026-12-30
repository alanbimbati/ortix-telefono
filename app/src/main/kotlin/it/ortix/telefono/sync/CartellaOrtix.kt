package it.ortix.telefono.sync

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document

/** La cartella «Ortix» del telefono: dentro ci stanno la rubrica (Telefono) e le registrazioni. */
object CartellaOrtix {
    private const val ESTERNA = "com.android.externalstorage.documents"
    private const val RADICE = "primary:Ortix"
    const val RUBRICA = "Telefono"

    /** Dove far aprire il selettore di Android: il consenso lo dà sempre l'utente. */
    fun suggerita(): Uri = DocumentsContract.buildDocumentUri(ESTERNA, RADICE)

    /** La cartella Ortix concessa, o null se non lo è (o il consenso è stato tolto). */
    fun albero(c: Context): Uri? = Sincronia.prefs(c).getString("ortix", null)?.let(Uri::parse)
        ?.takeIf { u -> c.contentResolver.persistedUriPermissions.any { it.uri == u && it.isWritePermission } }

    /** Se è stata scelta proprio «Ortix» la ricorda e restituisce Ortix/Telefono; altrimenti la cartella scelta. */
    fun accetta(c: Context, scelta: Uri): Uri {
        if (scelta.authority != ESTERNA || DocumentsContract.getTreeDocumentId(scelta) != RADICE) return scelta
        c.contentResolver.takePersistableUriPermission(scelta, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        Sincronia.prefs(c).edit().putString("ortix", scelta.toString()).commit()
        return sotto(c, scelta, RUBRICA)
    }

    /** La sottocartella [nome], creata se manca. */
    fun sotto(c: Context, albero: Uri, nome: String): Uri {
        val radice = DocumentsContract.getTreeDocumentId(albero)
        val esistente = c.contentResolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(albero, radice),
            arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE), null, null, null)?.use {
            var id: String? = null
            while (id == null && it.moveToNext()) if (it.getString(1) == nome && it.getString(2) == Document.MIME_TYPE_DIR) id = it.getString(0)
            id
        }
        return esistente?.let { DocumentsContract.buildDocumentUriUsingTree(albero, it) }
            ?: DocumentsContract.createDocument(c.contentResolver, DocumentsContract.buildDocumentUriUsingTree(albero, radice), Document.MIME_TYPE_DIR, nome)!!
    }
}
