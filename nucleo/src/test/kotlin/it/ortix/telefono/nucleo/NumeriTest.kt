package it.ortix.telefono.nucleo

import org.junit.Assert.*
import org.junit.Test

class NumeriTest {
    @Test fun `le forme dello stesso cellulare hanno la stessa chiave`() {
        for (n in listOf("+39 333 555 0101", "0039 3335550101", "333 5550101", "393335550101", "tel:+393335550101", "(333) 555-0101"))
            assertEquals(n, "+393335550101", Numeri.chiave(n))
    }

    @Test fun `lo zero dei fissi resta`() {
        for (n in listOf("02 5550 0123", "+39 02 55500123", "0039 0255500123")) assertEquals(n, "+390255500123", Numeri.chiave(n))
        assertNotEquals(Numeri.chiave("0255500123"), Numeri.chiave("255500123"))
    }

    @Test fun `esteri, brevi, vuoti`() {
        assertEquals("+442079460000", Numeri.chiave("0044 20 7946 0000"))
        assertEquals("187", Numeri.chiave("187"))
        assertNull(Numeri.chiave("")); assertNull(Numeri.chiave(null)); assertNull(Numeri.chiave("Privato"))
        assertTrue(Numeri.estero("+442079460000")); assertFalse(Numeri.estero("+393335550101")); assertFalse(Numeri.estero("187"))
        assertTrue(Numeri.estero("+3780549000000"))
    }

    @Test fun `prefissi`() {
        assertEquals("+390844", Numeri.chiavePrefisso("0844"))
        assertEquals("+390844", Numeri.chiavePrefisso("+39 0844"))
        assertEquals("+44", Numeri.chiavePrefisso("0044"))
        assertNull(Numeri.chiavePrefisso("abc")); assertNull(Numeri.chiavePrefisso("00"))
    }

    @Test fun `emergenza`() {
        for (n in listOf("112", "118", "+39112", "1 1 5")) assertTrue(n, Numeri.emergenza(n))
        for (n in listOf("1120", "3331120000", "119", null)) assertFalse("$n", Numeri.emergenza(n))
    }

    @Test fun `T9 trova nome, cognome e accenti`() {
        assertTrue(T9.corrisponde("Niccolò Bianchi", "642"))
        assertTrue(T9.corrisponde("Niccolò Bianchi", "24262"))
        assertTrue(T9.corrisponde("Anna De Luca", "33582"))
        assertFalse(T9.corrisponde("Anna De Luca", "999"))
    }
}
