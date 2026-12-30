package it.ortix.telefono.nucleo

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.TimeZone

class RegistrazioneTest {
    private val utc = TimeZone.getTimeZone("UTC")

    @Test fun dataENumero() = assertEquals("1970-01-01 00-00-00 +390000000001.m4a", Registrazione.nome(0, "+39 000/000-0001", utc))

    @Test fun numeroNascosto() {
        assertEquals("1970-01-01 00-00-00 nascosto.m4a", Registrazione.nome(0, null, utc))
        assertEquals("1970-01-01 00-00-00 nascosto.m4a", Registrazione.nome(0, "../..", utc))
    }
}
