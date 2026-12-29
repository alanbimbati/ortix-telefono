package it.ortix.telefono.nucleo

import org.junit.Assert.*
import org.junit.Test

class ViaOrtixTest {
    private val dati = "/storage/emulated/0/Ortix/Telefono"
    private fun o(codice: String, percorso: String? = dati, aggiornati: List<String> = emptyList()) = DaOrtix(codice, "Spiegazione finta", percorso, aggiornati)

    @Test fun soloLaCartellaAssegnata() {
        assertTrue(ViaOrtix.stessaCartella(dati, dati))
        assertTrue(ViaOrtix.stessaCartella("$dati/", "/sdcard/Ortix/Telefono"))
        assertTrue(ViaOrtix.stessaCartella("/storage/emulated/0/Ortix", dati))
        assertFalse(ViaOrtix.stessaCartella(dati, "${dati}2"))
        assertFalse(ViaOrtix.stessaCartella(dati, "/storage/emulated/0/Ortix"))
        assertFalse(ViaOrtix.stessaCartella(null, dati))
        assertFalse(ViaOrtix.stessaCartella(dati, null))
        assertNull(ViaOrtix.verdetto(o("aggiornata", "/altrove"), dati, false))
    }

    @Test fun senzaNotizieValeQuelloDiPrima() {
        assertNull(ViaOrtix.verdetto(null, dati, false))
        assertNull(ViaOrtix.verdetto(o("non_disponibile"), dati, false))
        assertNull(ViaOrtix.verdetto(o("non_assegnata"), dati, false))
        assertNull(ViaOrtix.verdetto(o("non_collegata"), dati, true))
        assertEquals(StatoSyncthing.NON_COLLEGATA, ViaOrtix.verdetto(o("non_collegata"), dati, false)!!.stato)
    }

    @Test fun ilTitoloNonSiRipete() {
        assertEquals(emptyList<String>(), ViaOrtix.verdetto(DaOrtix("non_collegata", "Non collegata", dati), dati, false)!!.righe)
    }

    @Test fun verdeSoloSeAggiornata() {
        val v = ViaOrtix.verdetto(o("aggiornata", aggiornati = listOf("PC finto")), dati, true)!!
        assertEquals("Aggiornata su PC finto", v.titolo)
        for (c in listOf("collegata", "attesa", "errore", "ignorata", "sconosciuto", "codice_nuovo")) assertEquals(StatoSyncthing.COLLEGATA, ViaOrtix.verdetto(o(c), dati, false)!!.stato)
        assertEquals(StatoSyncthing.IN_CORSO, ViaOrtix.verdetto(o("in_corso"), dati, false)!!.stato)
        assertEquals(StatoSyncthing.SPENTO, ViaOrtix.verdetto(o("spento"), dati, false)!!.stato)
    }
}
