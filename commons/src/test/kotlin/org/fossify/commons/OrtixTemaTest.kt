package org.fossify.commons

import org.fossify.commons.helpers.OrtixTema
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.pow

class OrtixTemaTest {
    @Test fun chiHaSceltoIColoriLiConserva() {
        assertTrue(OrtixTema.predefinitoDiSistema(testo = false, sfondo = false, principale = false))
        assertEquals(false, OrtixTema.predefinitoDiSistema(testo = true, sfondo = false, principale = false))
        assertEquals(false, OrtixTema.predefinitoDiSistema(testo = false, sfondo = true, principale = false))
        assertEquals(false, OrtixTema.predefinitoDiSistema(testo = false, sfondo = false, principale = true))
    }

    private fun colori(cartella: String) = Regex("""name="you_(\w+)_color">#(\w{6})<""")
        .findAll(File("src/main/res/$cartella/colors_ortix.xml").readText()).associate { it.groupValues[1] to it.groupValues[2].toInt(16) }

    private fun luce(c: Int) = listOf(16 to 0.2126, 8 to 0.7152, 0 to 0.0722).sumOf { (s, peso) ->
        val v = ((c shr s) and 255) / 255.0
        peso * if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
    }

    private fun contrasto(a: Int, b: Int) = (maxOf(luce(a), luce(b)) + 0.05) / (minOf(luce(a), luce(b)) + 0.05)

    @Test fun coloriComuniLeggibili() {
        for (cartella in listOf("values", "values-night")) {
            val c = colori(cartella)
            assertEquals(if (cartella == "values") 0x2E7D23 else 0x8FD86E, c.getValue("primary"))
            val testi = listOf(
                "neutral_text" to "background", "neutral_text" to "dialog_background", "neutral_text" to "surface",
                "primary" to "background", "primary" to "dialog_background", "on_primary" to "primary",
                "on_primary_container" to "primary_container", "on_secondary" to "secondary", "on_secondary_container" to "secondary_container",
                "on_surface_variant" to "surface", "error" to "background", "on_error" to "error",
            )
            for ((sopra, sotto) in testi) assertTrue("$cartella: $sopra su $sotto", contrasto(c.getValue(sopra), c.getValue(sotto)) >= 4.5)
            assertTrue(cartella, contrasto(c.getValue("outline"), c.getValue("background")) >= 3.0)
        }
    }
}
