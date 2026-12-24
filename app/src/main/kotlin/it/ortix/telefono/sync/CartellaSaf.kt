package it.ortix.telefono.sync

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import it.ortix.telefono.nucleo.Cartella
import it.ortix.telefono.nucleo.FileVisto
import java.io.IOException

/** Cartella scelta dall'utente con il selettore di Android. Ogni problema diventa IOException, mai un elenco vuoto. */
class CartellaSaf(private val c: Context, private val albero: Uri) : Cartella {
    private data class Voce(val id: String, val file: FileVisto, val cartella: Boolean)
    private val sotto = HashMap<String, String>()
    private val noti = HashMap<String, HashMap<String, String>>()

    private fun <T> prova(f: () -> T): T = try { f() } catch (e: IOException) { throw e } catch (e: Exception) { throw IOException(e.message ?: e.javaClass.simpleName, e) }

    private fun figli(id: String): List<Voce> = prova {
        val colonne = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED, Document.COLUMN_MIME_TYPE)
        (c.contentResolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(albero, id), colonne, null, null, null) ?: throw IOException("La cartella non risponde")).use {
            buildList { while (it.moveToNext()) add(Voce(it.getString(0), FileVisto(it.getString(1), it.getLong(2), it.getLong(3)), it.getString(4) == Document.MIME_TYPE_DIR)) }
        }
    }

    private val radice = DocumentsContract.getTreeDocumentId(albero)

    private fun verificaRadice() = prova {
        c.contentResolver.query(DocumentsContract.buildDocumentUriUsingTree(albero, radice), arrayOf(Document.COLUMN_DOCUMENT_ID), null, null, null)
            ?.use { if (it.moveToFirst()) Unit else null } ?: throw IOException("Cartella mancante o permesso revocato")
    }

    private fun trova(nome: String, crea: Boolean): String? {
        if (nome.isEmpty()) return radice
        sotto[nome]?.let { return it }
        val id = figli(radice).firstOrNull { it.cartella && it.file.nome == nome }?.id ?: if (crea) prova {
            DocumentsContract.getDocumentId(DocumentsContract.createDocument(c.contentResolver, uri(radice), Document.MIME_TYPE_DIR, nome) ?: throw IOException("Impossibile creare $nome"))
        } else null
        return id?.also { sotto[nome] = it }
    }

    private fun uri(id: String) = DocumentsContract.buildDocumentUriUsingTree(albero, id)

    override fun elenca(sotto: String): List<FileVisto> {
        if (sotto.isEmpty()) verificaRadice()
        val id = trova(sotto, false) ?: return emptyList()
        val voci = figli(id).filter { !it.cartella }
        noti[sotto] = HashMap(voci.associate { it.file.nome to it.id })
        return voci.map { it.file }
    }

    private fun id(sotto: String, nome: String): String? {
        if (sotto !in noti) elenca(sotto)
        return noti[sotto]?.get(nome)
    }

    override fun leggi(sotto: String, nome: String): ByteArray = prova {
        c.contentResolver.openInputStream(uri(id(sotto, nome) ?: throw IOException("$nome non c'è più")))?.use { it.readBytes() } ?: throw IOException("$nome non si legge")
    }

    override fun scrivi(sotto: String, nome: String, byte: ByteArray): Unit = prova {
        val dove = trova(sotto, true)!!
        val esistente = id(sotto, nome)
        val u = if (esistente != null) uri(esistente) else {
            // tipo generico: con un altro Android aggiungerebbe un'estensione al nome
            val nuovo = DocumentsContract.createDocument(c.contentResolver, uri(dove), "application/octet-stream", nome) ?: throw IOException("Impossibile creare $nome")
            noti.getOrPut(sotto) { HashMap() }[nome] = DocumentsContract.getDocumentId(nuovo)
            nuovo
        }
        c.contentResolver.openOutputStream(u, "wt")?.use { it.write(byte) } ?: throw IOException("$nome non si scrive")
    }

    override fun elimina(sotto: String, nome: String): Unit = prova {
        val id = id(sotto, nome) ?: return@prova
        DocumentsContract.deleteDocument(c.contentResolver, uri(id))
        noti[sotto]?.remove(nome)
    }
}
