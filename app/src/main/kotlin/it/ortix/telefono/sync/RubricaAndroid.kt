package it.ortix.telefono.sync

import android.content.*
import android.database.Cursor
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.*
import android.provider.ContactsContract.Data
import android.provider.ContactsContract.Groups
import android.provider.ContactsContract.RawContacts
import it.ortix.telefono.nucleo.*
import java.io.ByteArrayOutputStream
import java.util.Base64

/** La rubrica di sistema limitata all'account Ortix. I contatti di altri account si leggono soltanto, mai si toccano. */
class RubricaAndroid(private val c: Context) : RubricaTelefono {
    private val r get() = c.contentResolver
    private val tipo = Conto.tipo(c)
    private val nostri = "${RawContacts.ACCOUNT_TYPE}=? AND ${RawContacts.ACCOUNT_NAME}=?"
    private val conto = arrayOf(tipo, Conto.NOME)
    private val gruppiCreati = HashMap<String, Long>()

    companion object {
        private const val FOTO_MASSIMA = 400_000
        private val MESSAGGI = listOf("com.whatsapp", "org.telegram", "org.thoughtcrime", "com.viber", "com.skype", "org.thunderdog", "com.facebook", "ch.threema")

        fun comeSync(c: Context, uri: Uri): Uri = uri.buildUpon()
            .appendQueryParameter(ContactsContract.CALLER_IS_SYNCADAPTER, "true")
            .appendQueryParameter(RawContacts.ACCOUNT_NAME, Conto.NOME)
            .appendQueryParameter(RawContacts.ACCOUNT_TYPE, Conto.tipo(c)).build()
    }

    private fun sync(u: Uri) = comeSync(c, u)
    private fun Cursor.s(n: String): String = getString(getColumnIndexOrThrow(n)).orEmpty()
    private fun Cursor.i(n: String): Int = getInt(getColumnIndexOrThrow(n))
    private fun Cursor.l(n: String): Long = getLong(getColumnIndexOrThrow(n))

    override fun leggi(): List<RigaRubrica>? = leggi(nostri, conto)
    override fun rileggi(id: Long): RigaRubrica? = leggi("${RawContacts._ID}=?", arrayOf(id.toString()))?.firstOrNull()

    /** Contatti del telefono che non stanno nell'account Ortix (memoria locale, SIM, altri account). */
    fun altri(): List<Contatto> = Doppioni.nascosti(c).let { nascosti -> leggi("${RawContacts.DELETED}=0 AND (${RawContacts.ACCOUNT_TYPE} IS NULL OR ${RawContacts.ACCOUNT_TYPE}<>?)", arrayOf(tipo))
        .orEmpty().filter { it.id.toInt() !in nascosti }.map { it.contatto }.filter { it.nomeVisibile().isNotBlank() } }

    /** I contatti interi con questi identificativi, di qualunque account. */
    fun interi(id: List<Long>): List<RigaRubrica> = leggi("${RawContacts._ID} IN (${id.joinToString(",")})", emptyArray()).orEmpty().filter { !it.eliminato }

    /** Solo nome, numeri ed email di tutti gli account: basta per cercare i doppioni e non carica le foto. */
    fun leggeri(): List<Leggero> {
        val conti = LinkedHashMap<Long, Boolean>()
        r.query(RawContacts.CONTENT_URI, arrayOf(RawContacts._ID, RawContacts.ACCOUNT_TYPE, RawContacts.ACCOUNT_NAME), "${RawContacts.DELETED}=0", null, RawContacts._ID)?.use {
            while (it.moveToNext()) {
                val t = it.getString(1).orEmpty()
                // le app di messaggi tengono una copia di ogni numero: non sono doppioni della persona
                if (MESSAGGI.none(t::startsWith)) conti[it.getLong(0)] = t == tipo && it.getString(2) == Conto.NOME
            }
        }
        val dati = HashMap<Long, Contatto>()
        val tipi = listOf(StructuredName.CONTENT_ITEM_TYPE, Phone.CONTENT_ITEM_TYPE, Email.CONTENT_ITEM_TYPE, Organization.CONTENT_ITEM_TYPE)
        r.query(Data.CONTENT_URI, arrayOf(Data.RAW_CONTACT_ID, Data.MIMETYPE, Data.DATA1, Data.DATA2, Data.DATA3, Data.DATA4, Data.DATA5, Data.DATA6),
            "${Data.MIMETYPE} IN (?,?,?,?)", tipi.toTypedArray(), Data._ID)?.use {
            while (it.moveToNext()) {
                val id = it.l(Data.RAW_CONTACT_ID)
                if (id in conti) dati[id] = aggiungi(dati[id] ?: Contatto(), it, emptyMap())
            }
        }
        return conti.mapNotNull { (id, nostro) -> dati[id]?.let { Leggero(id, nostro, it) } }
    }

    data class Leggero(val id: Long, val nostro: Boolean, val contatto: Contatto)

    private fun leggi(filtro: String, argomenti: Array<String>): List<RigaRubrica>? = try {
        val nomiGruppi = HashMap<Long, String>()
        r.query(Groups.CONTENT_URI, arrayOf(Groups._ID, Groups.TITLE), "${Groups.DELETED}=0", null, null)?.use {
            while (it.moveToNext()) nomiGruppi[it.getLong(0)] = it.getString(1).orEmpty()
        } ?: return null
        val grezzi = ArrayList<RigaRubrica>()
        r.query(sync(RawContacts.CONTENT_URI).takeIf { filtro === nostri } ?: RawContacts.CONTENT_URI,
            arrayOf(RawContacts._ID, RawContacts.VERSION, RawContacts.SOURCE_ID, RawContacts.DELETED, RawContacts.STARRED), filtro, argomenti, null)?.use {
            while (it.moveToNext()) grezzi += RigaRubrica(it.getLong(0), it.getLong(1), it.getString(2), Contatto(preferito = it.getInt(4) == 1), it.getInt(3) == 1)
        } ?: return null
        val dati = HashMap<Long, Contatto>()
        for (blocco in grezzi.filter { !it.eliminato }.chunked(400)) {
            blocco.forEach { dati[it.id] = it.contatto }
            r.query(Data.CONTENT_URI, null, "${Data.RAW_CONTACT_ID} IN (${blocco.joinToString(",") { it.id.toString() }})", null, Data._ID)?.use {
                while (it.moveToNext()) { val id = it.l(Data.RAW_CONTACT_ID); dati[id] = aggiungi(dati.getValue(id), it, nomiGruppi) }
            } ?: return null
        }
        grezzi.map { g -> dati[g.id]?.let { g.copy(contatto = it) } ?: g }
    } catch (_: SecurityException) { null }

    private fun aggiungi(c0: Contatto, d: Cursor, gruppi: Map<Long, String>): Contatto = when (d.s(Data.MIMETYPE)) {
        StructuredName.CONTENT_ITEM_TYPE -> {
            val n = Nome(d.s(StructuredName.PREFIX), d.s(StructuredName.GIVEN_NAME), d.s(StructuredName.MIDDLE_NAME), d.s(StructuredName.FAMILY_NAME), d.s(StructuredName.SUFFIX))
            c0.copy(nome = if (n.vuoto) Nome(nome = d.s(StructuredName.DISPLAY_NAME)) else n)
        }
        Nickname.CONTENT_ITEM_TYPE -> c0.copy(soprannome = d.s(Nickname.NAME))
        Organization.CONTENT_ITEM_TYPE -> c0.copy(azienda = d.s(Organization.COMPANY), ruolo = d.s(Organization.TITLE))
        Note.CONTENT_ITEM_TYPE -> c0.copy(note = d.s(Note.NOTE))
        Phone.CONTENT_ITEM_TYPE -> c0.copy(telefoni = c0.telefoni + Voce(d.s(Phone.NUMBER), d.i(Phone.TYPE), d.s(Phone.LABEL)))
        Email.CONTENT_ITEM_TYPE -> c0.copy(email = c0.email + Voce(d.s(Email.ADDRESS), d.i(Email.TYPE), d.s(Email.LABEL)))
        StructuredPostal.CONTENT_ITEM_TYPE -> c0.copy(indirizzi = c0.indirizzi + Indirizzo(
            d.s(StructuredPostal.FORMATTED_ADDRESS), d.s(StructuredPostal.STREET), d.s(StructuredPostal.POBOX), d.s(StructuredPostal.NEIGHBORHOOD), d.s(StructuredPostal.CITY),
            d.s(StructuredPostal.REGION), d.s(StructuredPostal.POSTCODE), d.s(StructuredPostal.COUNTRY), d.i(StructuredPostal.TYPE), d.s(StructuredPostal.LABEL)))
        Website.CONTENT_ITEM_TYPE -> c0.copy(siti = c0.siti + d.s(Website.URL))
        Event.CONTENT_ITEM_TYPE -> c0.copy(eventi = c0.eventi + Voce(d.s(Event.START_DATE), d.i(Event.TYPE), d.s(Event.LABEL)))
        @Suppress("DEPRECATION") Im.CONTENT_ITEM_TYPE ->
            @Suppress("DEPRECATION") c0.copy(messaggistica = c0.messaggistica + Voce(d.s(Im.DATA), d.i(Im.PROTOCOL), d.s(Im.CUSTOM_PROTOCOL)))
        GroupMembership.CONTENT_ITEM_TYPE -> gruppi[d.l(GroupMembership.GROUP_ROW_ID)]?.let { c0.copy(gruppi = c0.gruppi + it) } ?: c0
        Photo.CONTENT_ITEM_TYPE -> c0.copy(foto = foto(d))
        else -> c0
    }

    private fun foto(d: Cursor): String {
        val grande = d.l(Photo.PHOTO_FILE_ID).takeIf { it > 0 }?.let { id ->
            runCatching { r.openInputStream(ContentUris.withAppendedId(ContactsContract.DisplayPhoto.CONTENT_URI, id))?.use { it.readBytes() } }.getOrNull()
        }
        val byte = grande ?: d.getBlob(d.getColumnIndexOrThrow(Photo.PHOTO)) ?: return ""
        return Base64.getEncoder().encodeToString(byte)
    }

    override fun inserisci(uid: String, contatto: Contatto): Long =
        ContentUris.parseId(r.applyBatch(ContactsContract.AUTHORITY, ArrayList(operazioni(uid, contatto, 0)))[0].uri!!)

    /**
     * Molti contatti in poche transazioni: una per contatto costa decine di millisecondi.
     * Se un blocco non entra si riprova un contatto alla volta. Restituisce quanti ne ha scritti.
     */
    fun inserisciTutti(contatti: Sequence<Contatto>, avanzamento: (Int) -> Unit = {}): Int {
        var fatti = 0; var peso = 0
        val blocco = ArrayList<Pair<String, Contatto>>(); val op = ArrayList<ContentProviderOperation>()
        fun scrivi() {
            if (blocco.isEmpty()) return
            fatti += runCatching { r.applyBatch(ContactsContract.AUTHORITY, op); blocco.size }
                .getOrElse { blocco.count { (uid, k) -> runCatching { inserisci(uid, k) }.isSuccess } }
            blocco.clear(); op.clear(); peso = 0
            avanzamento(fatti)
        }
        for (k in contatti) {
            // una transazione regge 500 operazioni e meno di 1 MB in tutto
            val pesoSuo = k.foto.length * 3 / 4
            if (blocco.size >= 50 || op.size > 350 || peso + pesoSuo > FOTO_MASSIMA) scrivi()
            val uid = java.util.UUID.randomUUID().toString()
            val sue = runCatching { operazioni(uid, k, op.size) }.getOrNull() ?: continue
            op += sue; blocco += uid to k; peso += pesoSuo
        }
        scrivi()
        return fatti
    }

    private fun operazioni(uid: String, contatto: Contatto, base: Int): List<ContentProviderOperation> {
        val op = arrayListOf(ContentProviderOperation.newInsert(sync(RawContacts.CONTENT_URI))
            .withValue(RawContacts.ACCOUNT_NAME, Conto.NOME).withValue(RawContacts.ACCOUNT_TYPE, tipo)
            .withValue(RawContacts.SOURCE_ID, uid).withValue(RawContacts.STARRED, if (contatto.preferito) 1 else 0).build())
        pezzi(contatto).values.flatten().forEach { v ->
            op += ContentProviderOperation.newInsert(sync(Data.CONTENT_URI)).withValueBackReference(Data.RAW_CONTACT_ID, base).withValues(v).build()
        }
        return op
    }

    override fun aggiorna(riga: RigaRubrica, contatto: Contatto): Boolean {
        val prima = pezzi(riga.contatto); val dopo = pezzi(contatto)
        val op = arrayListOf(ContentProviderOperation.newAssertQuery(ContentUris.withAppendedId(RawContacts.CONTENT_URI, riga.id))
            .withValue(RawContacts.VERSION, riga.versione).withExpectedCount(1).build())
        op += ContentProviderOperation.newUpdate(sync(RawContacts.CONTENT_URI)).withSelection("${RawContacts._ID}=?", arrayOf(riga.id.toString()))
            .withValue(RawContacts.STARRED, if (contatto.preferito) 1 else 0).build()
        for (mime in prima.keys + dopo.keys) {
            // si riscrive solo ciò che cambia: numero preferito e suoneria del contatto restano
            if (prima[mime]?.map(::confronto) == dopo[mime]?.map(::confronto)) continue
            op += ContentProviderOperation.newDelete(sync(Data.CONTENT_URI))
                .withSelection("${Data.RAW_CONTACT_ID}=? AND ${Data.MIMETYPE}=?", arrayOf(riga.id.toString(), mime)).build()
            dopo[mime]?.forEach { op += ContentProviderOperation.newInsert(sync(Data.CONTENT_URI)).withValue(Data.RAW_CONTACT_ID, riga.id).withValues(it).build() }
        }
        return try { r.applyBatch(ContactsContract.AUTHORITY, op); true } catch (_: OperationApplicationException) { false }
    }

    private fun confronto(v: ContentValues) = v.keySet().sorted().map { k -> k to v.get(k).let { if (it is ByteArray) it.contentHashCode() else it } }

    override fun assegnaUid(id: Long, uid: String) {
        r.update(sync(RawContacts.CONTENT_URI), ContentValues().apply { put(RawContacts.SOURCE_ID, uid) }, "${RawContacts._ID}=?", arrayOf(id.toString()))
    }

    override fun rimuovi(riga: RigaRubrica): Boolean {
        val quale = if (riga.eliminato) "${RawContacts._ID}=? AND ${RawContacts.DELETED}=1" else "${RawContacts._ID}=? AND ${RawContacts.VERSION}=?"
        val arg = if (riga.eliminato) arrayOf(riga.id.toString()) else arrayOf(riga.id.toString(), riga.versione.toString())
        return r.delete(sync(RawContacts.CONTENT_URI), quale, arg) > 0
    }

    /** Come se la cancellasse l'utente: Android lascia il segno, la sincronizzazione la porta nel cestino. */
    fun eliminaDaUtente(id: Long) = r.delete(ContentUris.withAppendedId(RawContacts.CONTENT_URI, id), null, null) > 0

    private fun gruppo(titolo: String): Long = gruppiCreati.getOrPut(titolo) {
        r.query(Groups.CONTENT_URI, arrayOf(Groups._ID), "${Groups.TITLE}=? AND ${Groups.DELETED}=0 AND ${Groups.ACCOUNT_TYPE}=? AND ${Groups.ACCOUNT_NAME}=?",
            arrayOf(titolo, tipo, Conto.NOME), null)?.use { if (it.moveToFirst()) return@getOrPut it.getLong(0) }
        ContentUris.parseId(r.insert(sync(Groups.CONTENT_URI), ContentValues().apply {
            put(Groups.TITLE, titolo); put(Groups.GROUP_VISIBLE, 1); put(Groups.ACCOUNT_NAME, Conto.NOME); put(Groups.ACCOUNT_TYPE, tipo)
        })!!)
    }

    @Suppress("DEPRECATION")
    private fun pezzi(k: Contatto): Map<String, List<ContentValues>> {
        val m = LinkedHashMap<String, MutableList<ContentValues>>()
        fun metti(mime: String, vararg v: Pair<String, Any?>) {
            m.getOrPut(mime) { ArrayList() } += ContentValues().apply {
                put(Data.MIMETYPE, mime)
                v.forEach { (n, x) -> when (x) { is Int -> put(n, x); is Long -> put(n, x); is ByteArray -> put(n, x); else -> put(n, x as String?) } }
            }
        }
        val n = k.nome
        if (!n.vuoto) metti(StructuredName.CONTENT_ITEM_TYPE, StructuredName.PREFIX to n.prefisso, StructuredName.GIVEN_NAME to n.nome, StructuredName.MIDDLE_NAME to n.secondo,
            StructuredName.FAMILY_NAME to n.cognome, StructuredName.SUFFIX to n.suffisso)
        if (k.soprannome.isNotBlank()) metti(Nickname.CONTENT_ITEM_TYPE, Nickname.NAME to k.soprannome, Nickname.TYPE to Nickname.TYPE_DEFAULT)
        if (k.azienda.isNotBlank() || k.ruolo.isNotBlank()) metti(Organization.CONTENT_ITEM_TYPE, Organization.COMPANY to k.azienda, Organization.TITLE to k.ruolo, Organization.TYPE to Organization.TYPE_WORK)
        if (k.note.isNotBlank()) metti(Note.CONTENT_ITEM_TYPE, Note.NOTE to k.note)
        k.telefoni.forEach { metti(Phone.CONTENT_ITEM_TYPE, Phone.NUMBER to it.valore, Phone.TYPE to it.tipo, Phone.LABEL to it.etichetta) }
        k.email.forEach { metti(Email.CONTENT_ITEM_TYPE, Email.ADDRESS to it.valore, Email.TYPE to it.tipo, Email.LABEL to it.etichetta) }
        k.indirizzi.forEach { metti(StructuredPostal.CONTENT_ITEM_TYPE, StructuredPostal.FORMATTED_ADDRESS to it.testo, StructuredPostal.STREET to it.via, StructuredPostal.POBOX to it.casella,
            StructuredPostal.NEIGHBORHOOD to it.quartiere, StructuredPostal.CITY to it.citta, StructuredPostal.REGION to it.regione, StructuredPostal.POSTCODE to it.cap,
            StructuredPostal.COUNTRY to it.paese, StructuredPostal.TYPE to it.tipo, StructuredPostal.LABEL to it.etichetta) }
        k.siti.forEach { metti(Website.CONTENT_ITEM_TYPE, Website.URL to it, Website.TYPE to Website.TYPE_HOMEPAGE) }
        k.eventi.forEach { metti(Event.CONTENT_ITEM_TYPE, Event.START_DATE to it.valore, Event.TYPE to it.tipo, Event.LABEL to it.etichetta) }
        k.messaggistica.forEach { metti(Im.CONTENT_ITEM_TYPE, Im.DATA to it.valore, Im.PROTOCOL to it.tipo, Im.CUSTOM_PROTOCOL to it.etichetta) }
        k.gruppi.sorted().forEach { metti(GroupMembership.CONTENT_ITEM_TYPE, GroupMembership.GROUP_ROW_ID to gruppo(it)) }
        if (k.foto.isNotEmpty()) byteFoto(k.foto)?.let { metti(Photo.CONTENT_ITEM_TYPE, Photo.PHOTO to it) }
        return m
    }

    /** Una transazione verso la rubrica non può superare 1 MB: le foto grandi si riducono. */
    private fun byteFoto(b64: String): ByteArray? {
        val byte = runCatching { Base64.getDecoder().decode(b64) }.getOrNull() ?: return null
        if (byte.size <= FOTO_MASSIMA) return byte
        val b = BitmapFactory.decodeByteArray(byte, 0, byte.size) ?: return null
        val k = 720f / maxOf(b.width, b.height, 720)
        return ByteArrayOutputStream().also { Bitmap.createScaledBitmap(b, (b.width * k).toInt().coerceAtLeast(1), (b.height * k).toInt().coerceAtLeast(1), true).compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()
    }
}
