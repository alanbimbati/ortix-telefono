package it.ortix.telefono.nucleo

import org.junit.Assert.*
import org.junit.Test

class VcardTest {
    private val pieno = Contatto(
        Nome("Dott.", "Zoë", "Maria", "D'Àmico; figli, & c.", "Jr"), "Zo", "Prova, S.r.l.", "Capo\\ufficio", "Riga 1\nRiga 2; con, segni 🙂 " + "è".repeat(90),
        listOf(Voce("+39 333 5550101", 2), Voce("02 55500123", 4), Voce("333 5550102", 0, "Casa al mare: est; \"b\""), Voce("333 5550103", 9)),
        listOf(Voce("zoe@esempio.invalid", 1), Voce("z2@esempio.invalid", 0, "x")),
        listOf(Indirizzo("Via Finta 1\n00100 Roma RM\nItalia", via = "Via Finta 1", citta = "Roma", regione = "RM", cap = "00100", paese = "Italia", tipo = 2)),
        listOf("https://esempio.invalid/?a=1;b"), listOf(Voce("--01-15", 3), Voce("2010-06-01", 1), Voce("2020-01-01", 0, "Trasloco")),
        listOf(Voce("zoe", -1, "Matrix")), setOf("Famiglia", "Lavoro, vecchio"), true, "/9j/" + "A".repeat(400),
    )
    private fun doc(c: Contatto) = Doc().applica("a", emptyMap(), c.campi())

    @Test fun `andata e ritorno senza perdite`() {
        val d = doc(pieno)
        val byte = Vcard.scrivi("uid-1", d)
        val l = Vcard.leggi(byte)
        assertEquals("uid-1", l.uid); assertEquals(d, l.doc)
        assertArrayEquals(byte, Vcard.scrivi("uid-1", l.doc))
        val r = Contatto.da(l.doc.valori())
        assertEquals(pieno.copy(telefoni = r.telefoni, email = r.email, eventi = r.eventi), r)
        assertEquals(pieno.telefoni.map { it.copy(etichetta = it.etichetta.replace('"', '\'')) }.toSet(), r.telefoni.toSet())
        assertEquals(pieno.eventi.toSet(), r.eventi.toSet())
        assertEquals(pieno.campi().keys, r.campi().keys)
        assertTrue(byte.decodeToString().split("\r\n").all { it.toByteArray().size <= 75 })
    }

    @Test fun `anche un'altra libreria legge i nostri file`() {
        val v = ezvcard.Ezvcard.parse(Vcard.scrivi("uid-1", doc(pieno)).decodeToString()).first()
        assertEquals("D'Àmico; figli, & c.", v.structuredName.family); assertEquals("Zoë", v.structuredName.given)
        assertEquals(4, v.telephoneNumbers.size); assertEquals(pieno.note, v.notes[0].value); assertEquals("uid-1", v.uid.value)
        assertEquals("Roma", v.addresses[0].locality); assertEquals(1, v.photos.size)
    }

    @Test fun `file troncato in qualunque punto non viene mai interpretato`() {
        val byte = Vcard.scrivi("uid-1", doc(pieno))
        // gli ultimi due byte sono solo l'a capo finale
        for (n in 0 until byte.size - 2) try { Vcard.leggi(byte.copyOf(n)); fail("letto troncato a $n") } catch (_: Vcard.Illeggibile) {}
    }

    @Test fun `vCard di altri programmi`() {
        val t = "BEGIN:VCARD\r\nVERSION:4.0\r\nFN:Bruno Finto\r\nitem1.TEL;TYPE=cell:tel:+39-333-555-0104\r\nitem1.X-ABLabel:Barca\r\nCATEGORIES:Amici,Mare\r\nBDAY:19800115\r\nX-ALTRO;P=1:resta\r\nEND:VCARD\r\n"
        val l = Vcard.leggi(t.toByteArray()); val c = Contatto.da(l.doc.valori())
        assertEquals("Bruno Finto", c.nome.toString()); assertEquals(setOf("Amici", "Mare"), c.gruppi); assertEquals("1980-01-15", c.eventi[0].valore)
        assertEquals("Barca", c.telefoni[0].etichetta)
        assertTrue("le proprietà sconosciute restano", Vcard.scrivi("x", l.doc).decodeToString().contains(":resta"))
        assertEquals("stesso risultato su ogni dispositivo", l, Vcard.leggi(t.toByteArray()))
    }

    @Test fun `una riga cambiata a mano è una modifica nuova`() {
        val d = doc(Contatto(Nome(nome = "Ada"), note = "prima"))
        val mano = Vcard.scrivi("u", d).decodeToString().replace("prima", "dopo").toByteArray()
        assertEquals("NOTE:dopo", d.unisci(Vcard.leggi(mano).doc).valore("NOTE"))
        assertTrue(d.unisci(Vcard.leggi(mano).doc).inConflitto().isEmpty())
    }
}
