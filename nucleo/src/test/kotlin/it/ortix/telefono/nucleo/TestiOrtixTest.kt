package it.ortix.telefono.nucleo

import org.junit.Assert.assertTrue
import org.junit.Assert.*
import org.junit.Test

class TestiOrtixTest {
    @Test fun `sincronizzata solo con aggiornata`() {
        assertEquals("✓ Sincronizzata", TestiOrtix.titolo("aggiornata"))
        for (c in listOf("non_assegnata", "non_collegata", "collegata", "in_corso", "spento", "attesa", "errore", "ignorata", "sconosciuto", "non_disponibile", "codice_nuovo"))
            assertFalse(c, "Sincronizzata" in TestiOrtix.titolo(c))
        assertEquals("Stato non disponibile", TestiOrtix.titolo("codice_nuovo"))
    }

    @Test fun `dispositivi e conflitti`() {
        assertEquals("allineato adesso", TestiOrtix.dispositivo(true, true))
        assertEquals("collegato, non ancora allineato", TestiOrtix.dispositivo(true, false))
        assertEquals("non collegato", TestiOrtix.dispositivo(false, false))
        assertNull(TestiOrtix.conflitti(0))
        assertEquals("1 conflitto", TestiOrtix.conflitti(1))
        assertEquals("3 conflitti", TestiOrtix.conflitti(3))
    }

    @Test fun `la spiegazione non ripete il titolo`() {
        assertNull(TestiOrtix.sotto("non_collegata", "Non collegata"))
        assertNull(TestiOrtix.sotto("non_collegata", "Non collegata."))
        assertNull(TestiOrtix.sotto("errore", " "))
        assertEquals("Nessun altro dispositivo ha questa cartella.", TestiOrtix.sotto("non_collegata", "Nessun altro dispositivo ha questa cartella."))
    }

    @Test fun `la cartella confermata si prende da sola`() {
        val o = "/storage/emulated/0/Ortix/Telefono"
        assertTrue(ViaOrtix.daPrendere(null, o, null, false)) // nessuna cartella: un tocco solo
        assertTrue(ViaOrtix.daPrendere(null, o, "/storage/emulated/0/Documents/Prima", false))
        assertTrue(ViaOrtix.daPrendere(null, o, o, true)) // tolta e ridata: si riprende l'accesso
        assertFalse(ViaOrtix.daPrendere(null, o, o, false))
        assertFalse(ViaOrtix.daPrendere(null, null, null, false)) // annullato
        assertFalse(ViaOrtix.daPrendere(o, o, "/storage/emulated/0/Documents/Prima", false)) // annullato con una già assegnata
    }
}
