package it.ortix.telefono.nucleo

import it.ortix.telefono.nucleo.Linee.Stato.*
import org.junit.Assert.assertEquals
import org.junit.Test

class LineeTest {
    private data class C(val nome: String, val stato: Linee.Stato, val figlia: Boolean = false)
    private fun scegli(vararg c: C) = Linee.scegli(c.toList(), { it.figlia }) { it.stato }.let { it.first?.nome to it.second?.nome }

    @Test fun `chi squilla sta in primo piano, in qualunque ordine`() {
        val a = C("a", ATTIVA); val s = C("s", SQUILLA); val t = C("t", IN_ATTESA)
        assertEquals("s" to "a", scegli(a, s)); assertEquals("s" to "a", scegli(s, a))
        assertEquals("s" to "a", scegli(t, a, s)); assertEquals("s" to "t", scegli(t, s))
    }

    @Test fun `finita una chiamata resta l'altra`() {
        assertEquals("t" to null, scegli(C("f", FINITA), C("t", IN_ATTESA)))
        assertEquals("f" to null, scegli(C("f", FINITA)))
        assertEquals(null to null, scegli())
    }

    @Test fun `la conferenza rappresenta chi partecipa`() {
        val p = C("p", ATTIVA, true); val q = C("q", ATTIVA, true); val k = C("conf", ATTIVA)
        assertEquals("conf" to null, scegli(p, q, k))
        assertEquals("s" to "conf", scegli(p, q, k, C("s", SQUILLA)))
        assertEquals("n" to "conf", scegli(p, q, k.copy(stato = IN_ATTESA), C("n", IN_PARTENZA)))
    }
}
