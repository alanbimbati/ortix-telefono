package it.ortix.telefono.nucleo

import org.junit.Assert.*
import org.junit.Test

class DuplicatiTest {
    private fun c(nome: String, cognome: String, tel: String = "", mail: String = "", note: String = "", azienda: String = "") = Contatto(
        Nome(nome = nome, cognome = cognome), note = note, azienda = azienda,
        telefoni = if (tel.isEmpty()) emptyList() else listOf(Voce(tel, 2)), email = if (mail.isEmpty()) emptyList() else listOf(Voce(mail, 1)))

    @Test fun `stesso numero scritto in modi diversi, stessa email e stesso nome`() {
        val l = listOf(c("Ada", "Prova", "333 1234567"), c("A.", "P.", "+39 333 1234567", "ada@example.org"), c("Bea", "Finta", "0399999001"),
            c("Adina", "", mail = "ADA@example.org"), c("Finta", "Béa"))
        assertEquals(setOf(setOf(0, 1, 3), setOf(2, 4)), Duplicati.trova(l).map { it.toSet() }.toSet())
    }

    @Test fun `solo il nome di battesimo non basta`() = assertTrue(Duplicati.trova(listOf(c("Marco", ""), c("Marco", ""))).isEmpty())

    @Test fun `l'unione non perde nulla`() {
        val u = Duplicati.unisci(listOf(c("Ada", "", "3331234567", note = "uno", azienda = "Alfa"), c("Ada", "Prova", "+393331234567", "ada@example.org", "due", "Beta").copy(preferito = true, gruppi = setOf("Amici"))))
        assertEquals("Ada Prova", u.nome.toString())
        assertEquals(1, u.telefoni.size); assertEquals(1, u.email.size)
        assertTrue(u.preferito); assertEquals(setOf("Amici"), u.gruppi); assertEquals("Alfa", u.azienda)
        listOf("uno", "due", "Beta").forEach { assertTrue(it, it in u.note) }
    }
}
