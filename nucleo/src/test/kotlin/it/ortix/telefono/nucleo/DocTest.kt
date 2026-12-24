package it.ortix.telefono.nucleo

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class DocTest {
    /** Tre dispositivi che scrivono, cancellano e si scambiano stati a caso: l'ordine di arrivo non deve contare. */
    @Test fun `unione commutativa, associativa, idempotente`() {
        repeat(3000) { seme ->
            val r = Random(seme)
            val d = Array(3) { Doc().scrivi("d0", "N", "base") }
            repeat(12) {
                val i = r.nextInt(3); val dev = "d$i"
                d[i] = when (r.nextInt(6)) {
                    0, 1 -> d[i].scrivi(dev, "k${r.nextInt(3)}", "v${r.nextInt(5)}")
                    2 -> d[i].scrivi(dev, "k${r.nextInt(3)}", null)
                    3 -> d[i].unisci(d[r.nextInt(3)])
                    4 -> if (r.nextInt(3) == 0) d[i].elimina(dev, r.nextLong(100)) else d[i]
                    else -> d[i].scrivi(dev, "N", "n${r.nextInt(3)}")
                }
            }
            val (a, b, c) = d.toList()
            assertEquals("comm $seme", a.unisci(b), b.unisci(a))
            assertEquals("ass $seme", a.unisci(b).unisci(c), a.unisci(b.unisci(c)))
            assertEquals("idem $seme", a, a.unisci(a))
        }
    }

    @Test fun `campi diversi si uniscono, lo stesso campo conserva entrambe le versioni`() {
        val base = Doc().scrivi("a", "N", "N:Rossi;Ada").scrivi("a", "NOTE", "NOTE:x")
        val a = base.scrivi("a", "NOTE", "NOTE:da a")
        val b = base.scrivi("b", "TITLE", "TITLE:da b")
        val u = a.unisci(b)
        assertEquals("NOTE:da a", u.valore("NOTE")); assertEquals("TITLE:da b", u.valore("TITLE")); assertTrue(u.inConflitto().isEmpty())
        val c = base.scrivi("b", "NOTE", "NOTE:da b")
        val v = a.unisci(c)
        assertEquals(setOf("NOTE"), v.inConflitto()); assertEquals(setOf("NOTE:da a", "NOTE:da b"), v.versioni("NOTE").toSet())
        val scelto = v.scrivi("a", "NOTE", "NOTE:da b")
        assertTrue(scelto.unisci(a).unisci(c).inConflitto().isEmpty())
    }

    @Test fun `cancellazione - non riappare, ma una modifica che non la conosceva sopravvive intera`() {
        val base = Doc().scrivi("a", "N", "N:Rossi").scrivi("a", "TEL|1", "TEL:1")
        val morto = base.elimina("a", 5)
        assertTrue(morto.unisci(base).eliminato)
        val modificato = base.scrivi("b", "NOTE", "NOTE:nuova")
        val u = morto.unisci(modificato)
        assertFalse(u.eliminato); assertEquals(3, u.campi.size)
        assertTrue("anche dopo lo svuotamento del cestino", morto.svuota().unisci(base).eliminato)
        assertEquals(3, morto.svuota().unisci(modificato).campi.size)
        assertFalse(morto.ripristina("a").unisci(morto).eliminato)
    }
}
