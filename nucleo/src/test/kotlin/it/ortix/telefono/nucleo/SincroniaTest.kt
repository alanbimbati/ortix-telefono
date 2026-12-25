package it.ortix.telefono.nucleo

import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlin.random.Random

/** Rubrica di sistema finta, con le stesse regole di Android: chi cancella lascia una riga segnata. */
class RubricaFinta : RubricaTelefono {
    val righe = LinkedHashMap<Long, RigaRubrica>()
    var permesso = true
    private var n = 0L
    override fun leggi() = if (permesso) righe.values.toList() else null
    override fun rileggi(id: Long) = righe[id]
    override fun inserisci(uid: String, contatto: Contatto): Long { val id = ++n; righe[id] = RigaRubrica(id, 1, uid, normale(contatto), false); return id }
    override fun aggiorna(riga: RigaRubrica, contatto: Contatto): Boolean {
        val ora = righe[riga.id] ?: return false
        if (ora.versione != riga.versione) return false
        righe[riga.id] = ora.copy(versione = ora.versione + 1, contatto = normale(contatto)); return true
    }
    override fun assegnaUid(id: Long, uid: String) { righe[id] = righe.getValue(id).copy(uid = uid) }
    override fun rimuovi(riga: RigaRubrica): Boolean { righe.remove(riga.id); return true }
    /** Android ricomprime le foto. */
    private fun normale(c: Contatto) = if (c.foto.isEmpty() || c.foto.endsWith("ZZZZ")) c else c.copy(foto = c.foto + "ZZZZ")

    // azioni dell'utente
    fun crea(c: Contatto) { val id = ++n; righe[id] = RigaRubrica(id, 1, null, c, false) }
    fun modifica(nome: String, f: (Contatto) -> Contatto) {
        val r = righe.values.first { !it.eliminato && it.contatto.nome.nome == nome }
        righe[r.id] = r.copy(versione = r.versione + 1, contatto = f(r.contatto))
    }
    fun cancella(nome: String) { val r = righe.values.first { !it.eliminato && it.contatto.nome.nome == nome }; righe[r.id] = r.copy(eliminato = true, versione = r.versione + 1) }
    fun vivi() = righe.values.filter { !it.eliminato }.map { it.contatto }.sortedBy { it.nome.nome }
    fun nomi() = vivi().map { it.nome.nome }
}

class Telefono(val id: String, base: File, var orologio: Long = 1_700_000_000_000) {
    val cartella = File(base, "$id-cartella").apply { mkdirs() }
    val privata = File(base, "$id-privata")
    val rubrica = RubricaFinta()
    var avvolgi: (Cartella) -> Cartella = { it }
    var letti = 0
    /** Data dei file ricavata dal contenuto: i test girano in pochi millisecondi e le date vere coinciderebbero. */
    private fun datata(v: Cartella) = object : Cartella by v {
        override fun elenca(sotto: String) = v.elenca(sotto).map { it.copy(modificato = 1 + java.util.zip.CRC32().apply { update(v.leggi(sotto, it.nome)) }.value) }
        override fun leggi(sotto: String, nome: String): ByteArray { if (sotto == "contatti") letti++; return v.leggi(sotto, nome) }
    }
    fun giro(riempi: Boolean = false, massa: SceltaMassa = SceltaMassa.CHIEDI) =
        Sincronizzatore(id, Stato(privata), rubrica, avvolgi(datata(CartellaFile(cartella))), { orologio }).esegui(riempi, massa)
    fun file(sotto: String) = File(cartella, sotto).listFiles().orEmpty().sortedBy { it.name }
}

/** Imita Syncthing: porta le modifiche da una cartella all'altra e, se entrambe sono cambiate, crea un `.sync-conflict-*`. */
class SyncthingFinto(private val a: File, private val b: File, private val caso: Random = Random(1)) {
    private var ultimo = mapOf<String, String>()
    private fun foto(r: File) = r.walkTopDown().filter { it.isFile && !it.name.startsWith(".") }.associate { it.relativeTo(r).path to it.readBytes().toString(Charsets.ISO_8859_1) }
    private var n = 0

    fun scambia() {
        val fa = foto(a); val fb = foto(b)
        for (p in (fa.keys + fb.keys + ultimo.keys).shuffled(caso)) {
            val va = fa[p]; val vb = fb[p]; val u = ultimo[p]
            when {
                va == vb -> Unit
                va == u -> metti(a, p, vb)
                vb == u -> metti(b, p, va)
                va == null -> metti(a, p, vb) // come Syncthing: la modifica vince sulla cancellazione
                vb == null -> metti(b, p, va)
                else -> {
                    val vinceA = caso.nextBoolean()
                    val (vince, perde) = if (vinceA) va to vb else vb to va
                    val c = File(p).let { f -> (f.parent?.plus("/") ?: "") + f.nameWithoutExtension + ".sync-conflict-20260101-0000%02d-ABCDEFG.".format(n++ % 60) + f.extension }
                    metti(a, p, vince); metti(b, p, vince); metti(a, c, perde); metti(b, c, perde)
                }
            }
        }
        ultimo = foto(a)
        assertEquals(ultimo, foto(b))
    }
    private fun metti(r: File, p: String, v: String?) { val f = File(r, p); if (v == null) f.delete() else { f.parentFile.mkdirs(); f.writeBytes(v.toByteArray(Charsets.ISO_8859_1)) } }
}

class SincroniaTest {
    private val base = Files.createTempDirectory("ortix").toFile()
    private val a = Telefono("aaaa", base)
    private val b = Telefono("bbbb", base, orologio = 1_000_000_000_000) // orologio indietro di anni
    private val rete = SyncthingFinto(a.cartella, b.cartella)
    @After fun pulisci() { base.deleteRecursively() }

    private fun c(nome: String, tel: String = "", note: String = "") = Contatto(Nome(nome = nome), telefoni = if (tel.isEmpty()) emptyList() else listOf(Voce(tel, 2)), note = note)
    private fun assesta() { repeat(3) { a.giro(); b.giro(); rete.scambia() } }
    private fun allineati() {
        assesta()
        fun senzaRicompressione(t: Telefono) = t.rubrica.vivi().map { it.copy(foto = it.foto.removeSuffix("ZZZZ")).campi() }
        assertEquals(senzaRicompressione(a), senzaRicompressione(b))
        assertTrue("restano conflitti", (a.file("contatti") + a.file("cestino")).none { "sync-conflict" in it.name })
        val prima = a.file("contatti").map { it.name to it.lastModified() }
        a.cartella.walk().forEach { it.setLastModified(1000) }
        a.giro()
        assertTrue("un giro senza novità non riscrive nulla", a.file("contatti").all { it.lastModified() == 1000L })
        assertEquals(prima.size, a.file("contatti").size)
    }

    @Test fun `due telefoni si scambiano i contatti`() {
        a.rubrica.crea(c("Ada", "3335550101")); a.rubrica.crea(c("Bruno").copy(foto = "/9j/AAAA", gruppi = setOf("Mare"), preferito = true))
        b.rubrica.crea(c("Carla", "0255500123"))
        allineati()
        assertEquals(listOf("Ada", "Bruno", "Carla"), a.rubrica.nomi())
        assertEquals(setOf("Mare"), b.rubrica.vivi()[1].gruppi); assertEquals(3, a.file("contatti").size)
    }

    @Test fun `modifiche contemporanee a campi diversi si uniscono`() {
        a.rubrica.crea(c("Ada", "3335550101")); allineati()
        a.rubrica.modifica("Ada") { it.copy(note = "da a", telefoni = it.telefoni + Voce("3335550102", 1)) }
        b.rubrica.modifica("Ada") { it.copy(azienda = "da b", telefoni = it.telefoni + Voce("3335550103", 3)) }
        allineati()
        val x = a.rubrica.vivi().single()
        assertEquals("da a", x.note); assertEquals("da b", x.azienda); assertEquals(3, x.telefoni.size)
        assertEquals(0, a.giro().conflitti)
    }

    @Test fun `lo stesso campo diverso conserva entrambe le versioni e fa scegliere`() {
        a.rubrica.crea(c("Ada", note = "base")); allineati()
        a.rubrica.modifica("Ada") { it.copy(note = "uno") }; b.rubrica.modifica("Ada") { it.copy(note = "due") }
        allineati()
        assertEquals(1, a.giro().conflitti); assertEquals(1, b.giro().conflitti)
        val s = Stato(a.privata); val (uid, d) = s.tutti().entries.single()
        assertEquals(setOf("NOTE:uno", "NOTE:due"), d.versioni("NOTE").toSet())
        val perdente = d.versioni("NOTE")[1]
        s.salva(uid, d.scrivi("aaaa", "NOTE", perdente))
        allineati()
        assertEquals(0, b.giro().conflitti); assertEquals(perdente.removePrefix("NOTE:"), b.rubrica.vivi().single().note)
    }

    @Test fun `una cancellazione arriva dall'altra parte e non riappare`() {
        a.rubrica.crea(c("Ada")); a.rubrica.crea(c("Bruno")); allineati()
        a.rubrica.cancella("Ada"); allineati()
        assertEquals(listOf("Bruno"), b.rubrica.nomi()); assertEquals(1, a.file("cestino").size); assertEquals(1, a.file("contatti").size)
        // un file vecchio che ricompare (dispositivo rimasto spento) non resuscita il contatto
        repeat(2) { allineati() }; assertEquals(listOf("Bruno"), a.rubrica.nomi())
    }

    @Test fun `cancellazione e modifica insieme - vince la modifica, contatto intero`() {
        a.rubrica.crea(c("Ada", "3335550101", "nota")); allineati()
        a.rubrica.cancella("Ada"); b.rubrica.modifica("Ada") { it.copy(azienda = "nuova") }
        allineati()
        val x = a.rubrica.vivi().single()
        assertEquals("nuova", x.azienda); assertEquals("nota", x.note); assertEquals(1, x.telefoni.size); assertEquals(0, a.file("cestino").size)
    }

    @Test fun `cestino vecchio svuotato ma la cancellazione resta`() {
        a.rubrica.crea(c("Ada", note = "segreto")); allineati()
        a.rubrica.cancella("Ada"); assesta()
        a.orologio += 100L * 86_400_000; assesta()
        assertFalse("segreto" in a.file("cestino").single().readText())
        assertTrue(b.rubrica.nomi().isEmpty())
    }

    @Test fun `cartella vuota, mancante o senza permesso non tocca mai la rubrica`() {
        repeat(20) { a.rubrica.crea(c("n%02d".format(it))) }
        assertEquals(Esito.FATTO, a.giro().esito)
        a.cartella.listFiles()!!.forEach { it.deleteRecursively() }
        assertEquals(Esito.CARTELLA_SVUOTATA, a.giro().esito); assertEquals(20, a.rubrica.vivi().size); assertEquals(0, a.file("contatti").size)
        a.cartella.deleteRecursively()
        assertEquals(Esito.CARTELLA_NON_RAGGIUNGIBILE, a.giro().esito); assertEquals(20, a.rubrica.vivi().size)
        a.cartella.mkdirs()
        a.avvolgi = { object : Cartella by it { override fun elenca(sotto: String): List<FileVisto> = throw IOException("permesso revocato") } }
        assertEquals(Esito.CARTELLA_NON_RAGGIUNGIBILE, a.giro().esito); assertEquals(20, a.rubrica.vivi().size)
        a.avvolgi = { it }
        assertEquals(Esito.FATTO, a.giro(riempi = true).esito); assertEquals(20, a.file("contatti").size)
        // spariscono solo i contatti, il segno resta: si rimettono, non si cancellano
        a.file("contatti").forEach { it.delete() }
        a.giro(); assertEquals(20, a.rubrica.vivi().size); assertEquals(20, a.file("contatti").size)
    }

    @Test fun `rubrica di sistema svuotata o permesso negato non cancella nulla altrove`() {
        repeat(12) { a.rubrica.crea(c("n$it")) }; allineati()
        a.rubrica.permesso = false
        assertEquals(Esito.RUBRICA_NON_LEGGIBILE, a.giro().esito); rete.scambia(); b.giro(); assertEquals(12, b.rubrica.vivi().size)
        a.rubrica.permesso = true
        a.rubrica.righe.clear() // dati della rubrica di Android azzerati: nessun segno di cancellazione
        allineati(); assertEquals(12, a.rubrica.vivi().size)
    }

    @Test fun `cancellazione in massa - si ferma e chiede, da entrambi i lati`() {
        repeat(20) { a.rubrica.crea(c("n%02d".format(it))) }; allineati()
        repeat(15) { a.rubrica.cancella("n%02d".format(it)) }
        assertEquals(15, a.giro().inAttesa.size); rete.scambia(); b.giro(); assertEquals(20, b.rubrica.vivi().size)
        a.giro(massa = SceltaMassa.RIPRISTINA); assertEquals(20, a.rubrica.vivi().size)
        repeat(15) { a.rubrica.cancella("n%02d".format(it)) }
        a.giro(massa = SceltaMassa.CONFERMA); assertEquals(5, a.rubrica.vivi().size); rete.scambia()
        assertEquals(15, b.giro().inAttesa.size); assertEquals(20, b.rubrica.vivi().size)
        b.giro(massa = SceltaMassa.RIPRISTINA); allineati(); assertEquals(20, a.rubrica.vivi().size)
    }

    @Test fun `file parziali, estranei e temporanei`() {
        a.rubrica.crea(c("Ada", "3335550101")); a.giro()
        val f = a.file("contatti").single(); val intero = f.readBytes()
        f.writeBytes(intero.copyOf(intero.size / 2))
        File(f.parentFile, ".syncthing.x.vcf.tmp").writeText("BEGIN"); File(f.parentFile, "vuoto.vcf").writeText("")
        val r = a.giro()
        assertEquals(2, r.illeggibili.size); assertEquals(1, a.rubrica.vivi().size)
        assertArrayEquals("il file rovinato torna intero", intero, f.readBytes())
        File(f.parentFile, "da fuori.vcf").writeText("BEGIN:VCARD\nVERSION:3.0\nFN:Esterno\nTEL:3335550109\nEND:VCARD\n")
        a.giro(); assertTrue("Esterno" in a.rubrica.nomi())
    }

    @Test fun `i file invariati non si rileggono, quelli cambiati sì`() {
        repeat(5) { a.rubrica.crea(c("n$it", "333555010$it")) }; a.giro(); a.giro()
        a.letti = 0; a.giro(); assertEquals("nulla di nuovo", 0, a.letti)
        // stessa dimensione, data diversa
        val f = a.file("contatti").first { "n3" in it.readText() }; f.writeText(f.readText().replace("3335550103", "3335550193"))
        a.giro(); assertEquals(1, a.letti); assertTrue(a.rubrica.vivi().any { it.telefoni.single().valore == "3335550193" })
        a.giro() // il file modificato da fuori è stato riscritto con le versioni
        a.letti = 0; a.rubrica.modifica("n1") { it.copy(note = "x") }; a.giro(); assertEquals("una modifica del telefono non fa rileggere", 0, a.letti)
        assertTrue(a.file("contatti").any { "NOTE" in it.readText() })
        a.giro(); assertEquals("il file scritto da qui si rilegge una volta", 1, a.letti)
        a.letti = 0; a.orologio += 25 * 3_600_000L; a.giro(); assertEquals("una volta al giorno si rilegge tutto", 5, a.letti)
        // un file che manca viene riscritto anche se era già noto
        f.delete(); a.giro(); assertEquals(5, a.file("contatti").size)
        // stato privato perso: si rilegge
        a.letti = 0; a.privata.deleteRecursively(); a.giro(); assertEquals(5, a.letti); assertEquals(5, a.rubrica.vivi().size)
    }

    @Test fun `app chiusa durante la scrittura in qualunque momento`() {
        for (passo in 0..14) {
            val q = File(base, "crash$passo"); val x = Telefono("aaaa", q); val y = Telefono("bbbb", q); val s = SyncthingFinto(x.cartella, y.cartella)
            repeat(4) { x.rubrica.crea(c("n$it", "333555010$it")) }; repeat(2) { x.giro(); y.giro(); s.scambia() }; y.giro()
            x.rubrica.modifica("n0") { it.copy(note = "nuova") }; x.rubrica.cancella("n1"); y.rubrica.modifica("n2") { it.copy(note = "y") }
            y.giro(); s.scambia()
            var n = 0
            x.avvolgi = { vera -> object : Cartella by vera {
                override fun scrivi(sotto: String, nome: String, byte: ByteArray) { if (n++ == passo) { vera.scrivi(sotto, nome, byte.copyOf(byte.size / 3)); throw Error("processo ucciso") }; vera.scrivi(sotto, nome, byte) }
                override fun elimina(sotto: String, nome: String) { if (n++ == passo) throw Error("processo ucciso"); vera.elimina(sotto, nome) }
            } }
            try { x.giro() } catch (_: Error) {}
            x.avvolgi = { it }
            s.scambia(); y.giro(); repeat(3) { x.giro(); y.giro(); s.scambia() }
            assertEquals("passo $passo", listOf("n0", "n2", "n3"), y.rubrica.nomi()); assertEquals(y.rubrica.vivi().map { it.campi() }, x.rubrica.vivi().map { it.campi() })
            assertEquals("nuova", y.rubrica.vivi()[0].note); assertEquals("y", x.rubrica.vivi()[1].note)
        }
    }

    @Test fun `app reinstallata - stato perso, nessun doppione`() {
        a.rubrica.crea(c("Ada", "3335550101")); allineati()
        val nuovo = Telefono("cccc", File(base, "x").apply { mkdirs() }); a.cartella.copyRecursively(nuovo.cartella, true)
        nuovo.giro(); assertEquals(listOf("Ada"), nuovo.rubrica.nomi())
        a.privata.deleteRecursively(); a.giro(); allineati(); assertEquals(listOf("Ada"), a.rubrica.nomi()); assertEquals(0, a.giro().conflitti)
    }

    @Test fun `regole antispam fra due cartelle con conflitto`() {
        var ra = Doc().scrivi("aaaa", RegoleDoc.numero("+393335550101"), RegoleDoc.valore(Regola(Azione.RIFIUTA)))
        var rb = Doc().scrivi("bbbb", RegoleDoc.prefisso("+390844"), RegoleDoc.valore(Regola(Azione.SILENZIA)))
        fun giro() { ra = sincronizzaRegole(ra, CartellaFile(a.cartella)); rb = sincronizzaRegole(rb, CartellaFile(b.cartella)); rete.scambia() }
        repeat(3) { giro() }
        assertEquals(ra, rb); assertEquals(1, RegoleDoc.regole(ra).numeri.size); assertEquals(1, RegoleDoc.regole(ra).prefissi.size); assertEquals(1, a.file("antispam").size)
        ra = ra.scrivi("aaaa", RegoleDoc.numero("+393335550101"), null); repeat(3) { giro() }
        assertTrue(RegoleDoc.regole(rb).numeri.isEmpty())
        File(a.cartella, "antispam/regole.json").writeText("{ rotto"); giro(); assertEquals(1, RegoleDoc.regole(ra).prefissi.size)
    }
}

/** Diviso in quattro classi perché girino in parallelo. */
abstract class UsoCasuale(private val semi: IntRange) {
    private val base = Files.createTempDirectory("ortix").toFile()
    @After fun pulisci() { base.deleteRecursively() }

    @Test fun `uso casuale prolungato - i due telefoni finiscono sempre uguali`() {
        for (seme in semi) {
            val r = Random(seme); val q = File(base, "caso$seme"); val t = listOf(Telefono("aaaa", q), Telefono("bbbb", q)); val s = SyncthingFinto(t[0].cartella, t[1].cartella, Random(seme))
            repeat(40) { i ->
                val x = t[r.nextInt(2)]; val n = x.rubrica.nomi()
                when (r.nextInt(7)) {
                    0, 1 -> x.rubrica.crea(Contatto(Nome(nome = "n$i"), telefoni = listOf(Voce("33355501%02d".format(i), 2))))
                    2 -> if (n.isNotEmpty()) x.rubrica.modifica(n.random(r)) { it.copy(note = "v$i") }
                    3 -> if (n.isNotEmpty()) x.rubrica.modifica(n.random(r)) { it.copy(telefoni = it.telefoni + Voce("0255500%03d".format(i), 1)) }
                    4 -> if (n.isNotEmpty() && r.nextBoolean()) x.rubrica.cancella(n.random(r))
                    5 -> s.scambia()
                    else -> x.giro()
                }
            }
            repeat(4) { t.forEach { it.giro() }; s.scambia() }
            assertEquals("seme $seme", t[0].rubrica.vivi().map { it.campi() }, t[1].rubrica.vivi().map { it.campi() })
            assertTrue(t[0].file("contatti").none { "conflict" in it.name })
        }
    }
}

class UsoCasuale1Test : UsoCasuale(0..19)
class UsoCasuale2Test : UsoCasuale(20..39)
class UsoCasuale3Test : UsoCasuale(40..59)
class UsoCasuale4Test : UsoCasuale(60..79)
