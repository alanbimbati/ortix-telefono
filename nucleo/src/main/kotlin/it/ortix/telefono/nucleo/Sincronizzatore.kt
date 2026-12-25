package it.ortix.telefono.nucleo

import java.io.File
import java.io.IOException
import java.util.UUID

data class FileVisto(val nome: String, val dimensione: Long, val modificato: Long)

/** Cartella condivisa. Ogni problema (permesso revocato, disco assente) è una [IOException]: mai un elenco vuoto. */
interface Cartella {
    fun elenca(sotto: String): List<FileVisto>
    fun leggi(sotto: String, nome: String): ByteArray
    fun scrivi(sotto: String, nome: String, byte: ByteArray)
    fun elimina(sotto: String, nome: String)
}

data class RigaRubrica(val id: Long, val versione: Long, val uid: String?, val contatto: Contatto, val eliminato: Boolean)

/** Rubrica di sistema, limitata all'account dell'app. */
interface RubricaTelefono {
    /** Null se la rubrica non si può leggere: in quel caso non si conclude nulla. */
    fun leggi(): List<RigaRubrica>?
    fun rileggi(id: Long): RigaRubrica?
    fun inserisci(uid: String, contatto: Contatto): Long
    /** Falso se il contatto è cambiato dopo la lettura: si riprova al giro successivo. */
    fun aggiorna(riga: RigaRubrica, contatto: Contatto): Boolean
    fun assegnaUid(id: Long, uid: String)
    /** Toglie davvero la riga (già segnata come eliminata o cancellata altrove). */
    fun rimuovi(riga: RigaRubrica): Boolean
}

/** Stato privato dell'app, fuori dalla cartella condivisa. È ricostruibile dai file. */
class Stato(private val radice: File) {
    private val doc = File(radice, "contatti").apply { mkdirs() }
    private val ombre = File(radice, "ombre").apply { mkdirs() }
    private val memoria = HashMap<String, Doc>()

    /** Vero se uno stato salvato non si legge più: chi usa la classe deve cambiare identificativo del dispositivo. */
    var rovinato = false
        private set

    private fun nome(uid: String) = RigaVcard.impronta(uid) + ".vcf"

    init {
        doc.listFiles().orEmpty().filter { it.name.endsWith(".vcf") }.forEach { f ->
            val letto = runCatching { Vcard.leggi(f.readBytes()) }.getOrNull()
            if (letto?.uid != null) memoria[letto.uid] = letto.doc else { rovinato = true; f.renameTo(File(f.path + ".rovinato")) }
        }
    }

    fun tutti(): Map<String, Doc> = memoria
    operator fun get(uid: String) = memoria[uid]
    fun salva(uid: String, d: Doc) {
        if (memoria[uid] == d) return
        atomica(File(doc, nome(uid)), Vcard.scrivi(uid, d))
        memoria[uid] = d
    }

    /** I campi com'erano nella rubrica di sistema all'ultimo giro: la differenza sono le modifiche fatte dall'utente. */
    fun ombra(uid: String): Map<String, String>? = File(ombre, nome(uid)).takeIf { it.exists() }
        ?.let { f -> runCatching { Vcard.leggi(f.readBytes()).doc.valori() }.getOrNull() }

    fun salvaOmbra(uid: String, campi: Map<String, String>?) {
        val f = File(ombre, nome(uid))
        if (campi == null) f.delete() else atomica(f, Vcard.scrivi(uid, Doc(campi.mapValues { mapOf(Punto("o", 1) to it.value) }, mapOf("o" to 1L))))
    }

    fun testo(nome: String): String? = File(radice, nome).takeIf { it.exists() }?.readText()
    fun salvaTesto(nome: String, valore: String?) { if (valore == null) File(radice, nome).delete() else atomica(File(radice, nome), valore.toByteArray()) }

    /** File della cartella già letti e uniti allo stato: se dimensione e data non cambiano non serve rileggerli. */
    fun visti(): Map<String, Visto> = testo(VISTI)?.lines().orEmpty().mapNotNull { r ->
        val p = r.split('\t')
        if (p.size != 6) null else runCatching { p[0] to Visto(p[1].toLong(), p[2].toLong(), p[3], p[4], p[5].toInt()) }.getOrNull()
    }.toMap()

    fun salvaVisti(v: Map<String, Visto>) = salvaTesto(VISTI, v.entries.filter { (k, x) -> (k + x.uid).none { it in "\t\r\n" } }
        .joinToString("\n") { (k, x) -> "$k\t${x.dimensione}\t${x.modificato}\t${x.impronta}\t${x.uid}\t${x.doc}" })

    /** Da chiamare quando si sceglie un'altra cartella. */
    fun dimenticaCartella() { salvaTesto("cartella-inizializzata", null); salvaTesto(VISTI, null); salvaTesto("rilettura", null) }

    companion object {
        private const val VISTI = "file-visti"
        fun atomica(f: File, byte: ByteArray) {
            val t = File(f.path + ".nuovo")
            t.outputStream().use { it.write(byte); it.fd.sync() }
            if (!t.renameTo(f)) throw IOException("Impossibile salvare ${f.name}")
        }
    }
}

/** [doc] riassume il documento con cui il file e la rubrica erano già allineati; 0 se non lo erano. */
data class Visto(val dimensione: Long, val modificato: Long, val impronta: String, val uid: String, val doc: Int = 0)

/** Che cosa fare di una cancellazione che sembra un incidente. */
enum class SceltaMassa { CHIEDI, CONFERMA, RIPRISTINA }

enum class Esito { FATTO, RUBRICA_NON_LEGGIBILE, CARTELLA_NON_RAGGIUNGIBILE, CARTELLA_SVUOTATA, FORMATO_PIU_RECENTE }

data class Rapporto(
    val esito: Esito,
    val contatti: Int = 0,
    val conflitti: Int = 0,
    val illeggibili: List<String> = emptyList(),
    /** Cancellazioni in massa sospese finché l'utente non conferma. */
    val inAttesa: Set<String> = emptySet(),
    val daRipetere: Boolean = false,
    val dettaglio: String = "",
)

class Sincronizzatore(
    private val dispositivo: String,
    private val stato: Stato,
    private val rubrica: RubricaTelefono,
    private val cartella: Cartella,
    private val adesso: () -> Long = System::currentTimeMillis,
) {
    companion object {
        const val CONTATTI = "contatti"
        const val CESTINO = "cestino"
        const val ANTISPAM = "antispam"
        const val SEGNO = "ortix-telefono.json"
        const val FORMATO = 1
        const val GIORNI_CESTINO = 90L
        private const val INIZIALIZZATA = "cartella-inizializzata"
        private const val RILETTURA = "rilettura"
        /** Ogni tanto si rilegge tutto comunque, nel caso un file sia cambiato senza cambiare data e dimensione. */
        private const val OGNI_QUANTO_TUTTO = 24 * 3_600_000L
        /** Un file appena scritto potrebbe cambiare ancora nello stesso istante: si rilegge al giro dopo. */
        private const val TROPPO_RECENTE = 3_000L
        private val CONFLITTO = Regex("^(.*)\\.sync-conflict-\\d{8}-\\d{6}(?:-[A-Z0-9]+)?(\\.[^.]*)?$")

        /** Nome originale di un file `.sync-conflict-*` di Syncthing, altrimenti il nome stesso. */
        fun originale(nome: String): String = CONFLITTO.matchEntire(nome)?.let { it.groupValues[1] + it.groupValues[2] } ?: nome
        fun ignorato(nome: String) = nome.startsWith(".") || nome.startsWith("~")

        /** Oltre questa soglia una cancellazione sembra un incidente. */
        fun inMassa(quante: Int, totale: Int) = quante >= 10 && quante * 10 > totale * 3
    }

    private data class Copia(val sotto: String, val file: FileVisto)

    /**
     * Un giro completo. Un file che manca non è mai una cancellazione: cancellare richiede un segno esplicito nel cestino.
     * [riempi] conferma che una cartella trovata vuota va riempita di nuovo; [massa] dice che cosa fare delle cancellazioni in massa.
     */
    fun esegui(riempi: Boolean = false, massa: SceltaMassa = SceltaMassa.CHIEDI): Rapporto {
        val righe = rubrica.leggi() ?: return Rapporto(Esito.RUBRICA_NON_LEGGIBILE)
        val inAttesa = HashSet<String>()
        val perUid = raccogliLocali(righe, massa, inAttesa)

        val illeggibili = ArrayList<String>()
        val copie: Map<String, List<Copia>>
        val remoti: Map<String, Doc>
        val contenuti = HashMap<Copia, String>()
        val visti = HashMap<String, Visto>()
        val ora = adesso()
        val tutto = stato.testo(RILETTURA)?.toLongOrNull()?.let { ora - it !in 0 until OGNI_QUANTO_TUTTO } ?: true
        try {
            controllaSegno(riempi)?.let { return Rapporto(it, contaVivi(), inAttesa = inAttesa) }
            val lette = leggiFile(illeggibili, contenuti, visti, if (tutto) emptyMap() else stato.visti(), ora)
            copie = lette.first; remoti = lette.second
        } catch (e: IOException) {
            return Rapporto(Esito.CARTELLA_NON_RAGGIUNGIBILE, contaVivi(), inAttesa = inAttesa, dettaglio = e.message.orEmpty())
        }

        val uniti = (stato.tutti().keys + remoti.keys).associateWith { uid ->
            val l = stato[uid]; val r = remoti[uid]
            if (l == null) r!! else if (r == null) l else l.unisci(r)
        }.toMutableMap()
        val spariti = uniti.filter { (uid, d) -> d.eliminato && stato[uid]?.eliminato == false }.keys
        if (inMassa(spariti.size, contaVivi())) when (massa) {
            SceltaMassa.CONFERMA -> Unit
            SceltaMassa.RIPRISTINA -> spariti.forEach { uniti[it] = uniti.getValue(it).ripristina(dispositivo) }
            SceltaMassa.CHIEDI -> { inAttesa += spariti; spariti.forEach { uniti.remove(it) } }
        }

        var daRipetere = false
        var errore: String? = null
        for ((uid, unito) in uniti) {
            if (uid in inAttesa) continue
            val d = if (unito.eliminato && adesso() - unito.cancellatoIl > GIORNI_CESTINO * 86_400_000) unito.svuota() else unito
            val sue = copie[uid].orEmpty()
            val chiave = sue.singleOrNull()?.let { "${it.sotto}/${it.file.nome}" }
            val riassunto = d.hashCode()
            // niente di nuovo né qui né nella cartella dall'ultimo giro riuscito
            if (!d.eliminato && perUid[uid]?.eliminato == false && uid !in remoti && riassunto != 0 && visti[chiave]?.doc == riassunto) continue
            // prima lo stato privato, poi rubrica e cartella: un'interruzione qui si recupera al giro dopo
            stato.salva(uid, d)
            val inRubrica = portaInRubrica(uid, d, perUid[uid])
            if (!inRubrica) daRipetere = true
            if (errore == null) try {
                val scritto = scriviFile(uid, d, sue, contenuti)
                if (chiave != null) visti.computeIfPresent(chiave) { _, v -> v.copy(doc = if (inRubrica && !scritto) riassunto else 0) }
            } catch (e: IOException) { errore = e.message ?: "errore di scrittura" }
        }
        // solo ora il contenuto dei file letti è nello stato privato; quello sospeso va riletto
        stato.salvaVisti(visti.filterValues { it.uid !in inAttesa })
        if (tutto) stato.salvaTesto(RILETTURA, ora.toString())
        return Rapporto(
            if (errore == null) Esito.FATTO else Esito.CARTELLA_NON_RAGGIUNGIBILE, contaVivi(),
            stato.tutti().values.count { !it.eliminato && it.inConflitto().any { k -> k in RigaVcard.UNICI } },
            illeggibili, inAttesa, daRipetere, errore.orEmpty(),
        )
    }

    private fun contaVivi() = stato.tutti().values.count { !it.eliminato }

    private fun raccogliLocali(righe: List<RigaRubrica>, massa: SceltaMassa, inAttesa: MutableSet<String>): Map<String, RigaRubrica> {
        val perUid = HashMap<String, RigaRubrica>()
        val eliminate = righe.filter { it.eliminato }
        val sospese = inMassa(eliminate.count { r -> r.uid?.let { stato[it]?.eliminato } == false }, righe.size)
        for (r0 in righe.sortedBy { it.id }) {
            var r = r0
            if (r.eliminato) {
                val d = r.uid?.let { stato[it] }
                if (d == null) { if (r.uid == null) rubrica.rimuovi(r) else perUid[r.uid!!] = r; continue }
                perUid[r.uid!!] = r
                if (d.eliminato) continue
                when {
                    !sospese || massa == SceltaMassa.CONFERMA -> stato.salva(r.uid!!, d.elimina(dispositivo, adesso()))
                    massa == SceltaMassa.CHIEDI -> inAttesa += r.uid!!
                    else -> Unit // RIPRISTINA: il documento è vivo e la riga verrà ricreata
                }
                continue
            }
            if (r.uid == null || perUid[r.uid!!]?.eliminato == false) {
                val nuovo = UUID.randomUUID().toString()
                rubrica.assegnaUid(r.id, nuovo)
                r = rubrica.rileggi(r.id) ?: continue
            }
            val uid = r.uid!!
            perUid[uid] = r
            val ora = r.contatto.campi()
            val prima = stato.ombra(uid)
            val d = stato[uid]
            if (prima != ora || d == null) {
                // senza ombra non si sa che cosa è stato tolto: si aggiunge soltanto
                val base = prima ?: d?.valori()?.filterKeys { it !in ora }.orEmpty()
                val dopo = if (prima == null) base + ora else ora
                stato.salva(uid, (d ?: Doc()).applica(dispositivo, base, dopo))
                stato.salvaOmbra(uid, ora)
            }
        }
        return perUid
    }

    private fun controllaSegno(riempi: Boolean): Esito? {
        val radice = cartella.elenca("")
        val segno = radice.firstOrNull { it.nome == SEGNO }
        if (segno == null) {
            if (stato.testo(INIZIALIZZATA) != null && !riempi) return Esito.CARTELLA_SVUOTATA
            cartella.scrivi("", SEGNO, "{\"app\":\"ortix-telefono\",\"formato\":$FORMATO}\n".toByteArray())
        } else {
            val formato = Regex("\"formato\":\\s*(\\d+)").find(cartella.leggi("", SEGNO).decodeToString())?.groupValues?.get(1)?.toIntOrNull()
            if (formato != null && formato > FORMATO) return Esito.FORMATO_PIU_RECENTE
        }
        stato.salvaTesto(INIZIALIZZATA, "1")
        return null
    }

    private fun leggiFile(illeggibili: MutableList<String>, contenuti: MutableMap<Copia, String>, visti: MutableMap<String, Visto>, prima: Map<String, Visto>, ora: Long): Pair<Map<String, List<Copia>>, Map<String, Doc>> {
        val copie = HashMap<String, MutableList<Copia>>()
        val remoti = HashMap<String, Doc>()
        for (sotto in listOf(CONTATTI, CESTINO)) for (f in cartella.elenca(sotto)) {
            if (ignorato(f.nome) || !f.nome.endsWith(".vcf", true)) continue
            val c = Copia(sotto, f)
            val chiave = "$sotto/${f.nome}"
            val noto = prima[chiave]
            if (noto != null && noto.dimensione == f.dimensione && noto.modificato == f.modificato && stato[noto.uid] != null) {
                visti[chiave] = noto; contenuti[c] = noto.impronta
                copie.getOrPut(noto.uid) { ArrayList() } += c
                continue
            }
            val byte = cartella.leggi(sotto, f.nome)
            try {
                val letto = Vcard.leggi(byte)
                val uid = letto.uid ?: originale(f.nome).dropLast(4)
                contenuti[c] = impronta(byte)
                if (f.modificato > 0 && kotlin.math.abs(ora - f.modificato) > TROPPO_RECENTE) visti[chiave] = Visto(f.dimensione, f.modificato, impronta(byte), uid)
                copie.getOrPut(uid) { ArrayList() } += c
                remoti[uid] = remoti[uid]?.unisci(letto.doc) ?: letto.doc
            } catch (_: Vcard.Illeggibile) {
                illeggibili += "$sotto/${f.nome}"
            }
        }
        return copie to remoti
    }

    private fun portaInRubrica(uid: String, d: Doc, riga: RigaRubrica?): Boolean {
        if (d.eliminato) {
            if (riga != null && !rubrica.rimuovi(riga)) return false
            stato.salvaOmbra(uid, null)
            return true
        }
        val voluto = Contatto.da(d.valori())
        val campi = voluto.campi()
        val ombra = stato.ombra(uid)
        val attuale = when {
            // cancellato qui ma modificato altrove: torna in rubrica
            riga == null || riga.eliminato -> {
                if (riga != null) rubrica.rimuovi(riga)
                rubrica.rileggi(rubrica.inserisci(uid, voluto))
            }
            riga.contatto.campi() == campi -> riga
            ombra != null && ombra == riga.contatto.campi() && stato.testo("scritto-" + RigaVcard.impronta(uid)) == impronta(campi) -> riga
            else -> if (rubrica.aggiorna(riga, voluto)) rubrica.rileggi(riga.id) else return false
        } ?: return false
        // il sistema può ricomprimere la foto o ritoccare i valori: si ricorda che cosa si è chiesto
        val risultato = attuale.contatto.campi()
        if (ombra != risultato) stato.salvaOmbra(uid, risultato)
        if (risultato != campi) stato.salvaTesto("scritto-" + RigaVcard.impronta(uid), impronta(campi))
        return true
    }

    private fun impronta(campi: Map<String, String>) = RigaVcard.impronta(campi.toSortedMap().toString())

    private fun impronta(byte: ByteArray) = java.security.MessageDigest.getInstance("SHA-256").digest(byte).esadecimale()

    private fun nomeFile(uid: String): String {
        val sicuro = uid.map { if (it.isLetterOrDigit() && it.code < 128 || it in "-_") it else '_' }.joinToString("").take(80)
        return (if (sicuro == uid) sicuro else sicuro + "-" + RigaVcard.impronta(uid)) + ".vcf"
    }

    private fun scriviFile(uid: String, d: Doc, copie: List<Copia>, contenuti: Map<Copia, String>): Boolean {
        val sotto = if (d.eliminato) CESTINO else CONTATTI
        val byte = Vcard.scrivi(uid, d)
        val principale = copie.filter { it.sotto == sotto && originale(it.file.nome) == it.file.nome }.minByOrNull { it.file.nome }
        val daScrivere = principale == null || contenuti.getValue(principale) != impronta(byte)
        if (daScrivere) {
            cartella.scrivi(sotto, principale?.file?.nome ?: nomeFile(uid), byte)
        }
        for (c in copie) if (c != principale) cartella.elimina(c.sotto, c.file.nome)
        return daScrivere
    }
}

/** Unisce il documento delle regole con le copie nella cartella, conflitti di Syncthing compresi. */
fun sincronizzaRegole(locale: Doc, cartella: Cartella, nome: String = "regole.json"): Doc {
    val copie = cartella.elenca(Sincronizzatore.ANTISPAM).filter { !Sincronizzatore.ignorato(it.nome) && Sincronizzatore.originale(it.nome) == nome }
    var d = locale
    var principale: ByteArray? = null
    val conflitti = ArrayList<String>()
    for (c in copie) {
        val byte = cartella.leggi(Sincronizzatore.ANTISPAM, c.nome)
        val letto = RegoleDoc.leggi(byte)
        if (c.nome == nome) principale = byte else if (letto != null) conflitti += c.nome
        if (letto != null) d = d.unisci(letto)
    }
    val nuovi = RegoleDoc.scrivi(d)
    if (principale?.contentEquals(nuovi) != true && (d.visti.isNotEmpty() || principale != null)) cartella.scrivi(Sincronizzatore.ANTISPAM, nome, nuovi)
    conflitti.forEach { cartella.elimina(Sincronizzatore.ANTISPAM, it) }
    return d
}

/** Cartella normale: usata nei test e per cartelle private. */
class CartellaFile(private val radice: File) : Cartella {
    private fun dir(sotto: String) = if (sotto.isEmpty()) radice else File(radice, sotto)
    override fun elenca(sotto: String): List<FileVisto> {
        if (!radice.isDirectory) throw IOException("Cartella mancante")
        val d = dir(sotto)
        if (!d.exists()) return emptyList()
        return (d.listFiles() ?: throw IOException("Cartella non leggibile")).filter { it.isFile }.map { FileVisto(it.name, it.length(), it.lastModified()) }
    }
    override fun leggi(sotto: String, nome: String) = File(dir(sotto), nome).readBytes()
    override fun scrivi(sotto: String, nome: String, byte: ByteArray) { dir(sotto).mkdirs(); File(dir(sotto), nome).writeBytes(byte) }
    override fun elimina(sotto: String, nome: String) { File(dir(sotto), nome).delete() }
}
