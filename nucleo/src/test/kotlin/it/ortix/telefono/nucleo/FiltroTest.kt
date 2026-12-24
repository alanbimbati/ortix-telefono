package it.ortix.telefono.nucleo

import org.junit.Assert.*
import org.junit.Test

class FiltroTest {
    private val num = "+393335550101"
    private val tutto = RegoleSpam(
        numeri = mapOf(num to Regola(Azione.RIFIUTA)), prefissi = mapOf("+39" to Regola(Azione.RIFIUTA)),
        nascosti = Azione.RIFIUTA, esteri = Azione.RIFIUTA, sconosciuti = Azione.RIFIUTA, liste = Azione.RIFIUTA,
    )
    private fun ctx(r: InRubrica = InRubrica.NO) = Contesto(rubrica = { r })

    @Test fun `un contatto in rubrica passa sempre, anche con tutte le regole accese`() {
        val c = Contesto(rubrica = { InRubrica.SI }, lista = { VoceLista(Azione.RIFIUTA, "truffa", "x") })
        assertEquals(Decisione.passa(Motivo.IN_RUBRICA), Filtro.decidi("333 5550101", tutto, c))
    }

    @Test fun `un contatto si blocca solo con conferma esplicita`() {
        val r = RegoleSpam(numeri = mapOf(num to Regola(Azione.RIFIUTA, ancheInRubrica = true)))
        assertEquals(Azione.RIFIUTA, Filtro.decidi(num, r, ctx(InRubrica.SI)).azione)
    }

    @Test fun `rubrica non leggibile o errori lasciano passare`() {
        assertEquals(Azione.CONSENTI, Filtro.decidi(num, tutto, ctx(InRubrica.IGNOTO)).azione)
        val rotto = Contesto(rubrica = { error("guasto") })
        assertEquals(Decisione.passa(Motivo.ERRORE), Filtro.decidi(num, tutto, rotto))
        val listaRotta = Contesto(lista = { throw OutOfMemoryError() })
        assertEquals(Azione.CONSENTI, Filtro.decidi(num, RegoleSpam(liste = Azione.RIFIUTA), listaRotta).azione)
    }

    @Test fun `emergenze mai bloccate, nemmeno se qualcuno le mette fra le regole`() {
        val r = tutto.copy(numeri = mapOf("112" to Regola(Azione.RIFIUTA, ancheInRubrica = true)))
        assertEquals(Motivo.EMERGENZA, Filtro.decidi("112", r, ctx()).motivo)
        assertEquals(Motivo.EMERGENZA, Filtro.decidi("5550112", r, Contesto(emergenza = { it == "5550112" })).motivo)
        assertEquals(Azione.CONSENTI, Filtro.decidi(null, r, Contesto(emergenzaRecente = true)).azione)
        assertEquals(Azione.CONSENTI, Filtro.decidi(num, r, Contesto(emergenzaRecente = true)).azione)
    }

    @Test fun `ordine delle regole`() {
        val r = RegoleSpam(
            numeri = mapOf(num to Regola(Azione.RIFIUTA)),
            prefissi = mapOf("+3933355" to Regola(Azione.SEGNALA), "+39333" to Regola(Azione.RIFIUTA)),
            eccezioni = mapOf("+393335550199" to ""),
        )
        assertEquals(Motivo.NUMERO, Filtro.decidi("00393335550101", r, ctx()).motivo)
        assertEquals("vince il prefisso più specifico", Azione.SEGNALA, Filtro.decidi("3335550102", r, ctx()).azione)
        assertEquals(Azione.RIFIUTA, Filtro.decidi("3334440102", r, ctx()).azione)
        assertEquals(Motivo.ECCEZIONE, Filtro.decidi("3335550199", r, ctx()).motivo)
        assertEquals(Azione.CONSENTI, Filtro.decidi("0255500123", r, ctx()).azione)
    }

    @Test fun `nascosti, esteri, sconosciuti, richiamate`() {
        assertEquals(Azione.CONSENTI, Filtro.decidi(null, RegoleSpam(), ctx()).azione)
        assertEquals(Decisione(Azione.SILENZIA, Motivo.NASCOSTO), Filtro.decidi("", RegoleSpam(nascosti = Azione.SILENZIA), ctx()))
        assertEquals(Motivo.ESTERO, Filtro.decidi("+442079460000", RegoleSpam(esteri = Azione.RIFIUTA), ctx()).motivo)
        assertEquals(Azione.CONSENTI, Filtro.decidi(num, RegoleSpam(esteri = Azione.RIFIUTA), ctx()).azione)
        val s = RegoleSpam(sconosciuti = Azione.RIFIUTA)
        assertEquals(Motivo.SCONOSCIUTO, Filtro.decidi(num, s, ctx()).motivo)
        assertEquals(Motivo.CHIAMATO_DI_RECENTE, Filtro.decidi(num, s, Contesto(chiamatoDiRecente = { it == num })).motivo)
    }

    @Test fun `liste nei due formati, mai più severe della scelta dell'utente`() {
        val it = ListaSpam.leggi("it", sequenceOf("numero,categoria,prima", "+390255500123,truffa,2026", "", "# nota", "112,x"))
        assertEquals(1, it.dimensione)
        assertEquals("truffa", it.cerca("+390255500123")!!.categoria)
        val t = ListaSpam.leggi("t", sequenceOf("number,severity,category", "+33162*,2,telemarketing", "+12025550123,3,robocall", "+3*,3,x"))
        assertEquals(2, t.dimensione)
        assertEquals(Azione.SEGNALA, t.cerca("+33162000000")!!.azione)
        val c = Contesto(lista = t::cerca)
        assertEquals(Azione.RIFIUTA, Filtro.decidi("+12025550123", RegoleSpam(liste = Azione.RIFIUTA), c).azione)
        assertEquals(Azione.SEGNALA, Filtro.decidi("+12025550123", RegoleSpam(liste = Azione.SEGNALA), c).azione)
        assertEquals(Azione.SEGNALA, Filtro.decidi("+33162000000", RegoleSpam(liste = Azione.RIFIUTA), c).azione)
        assertEquals(Azione.CONSENTI, Filtro.decidi("+12025550123", RegoleSpam(liste = Azione.CONSENTI), c).azione)
    }

    @Test fun `regole in conflitto fra dispositivi - vince la meno severa`() {
        val base = Doc()
        val a = base.scrivi("a", RegoleDoc.numero(num), RegoleDoc.valore(Regola(Azione.RIFIUTA))).scrivi("a", RegoleDoc.NASCOSTI, "rifiuta")
        val b = base.scrivi("b", RegoleDoc.numero(num), RegoleDoc.valore(Regola(Azione.SEGNALA))).scrivi("b", RegoleDoc.NASCOSTI, "silenzia")
        val r = RegoleDoc.regole(a.unisci(b))
        assertEquals(Azione.SEGNALA, r.numeri[num]!!.azione); assertEquals(Azione.SILENZIA, r.nascosti)
        assertEquals(a.unisci(b), RegoleDoc.leggi(RegoleDoc.scrivi(a.unisci(b))))
        val intero = RegoleDoc.scrivi(a)
        for (n in listOf(0, 1, intero.size / 2, intero.size - 3)) assertNull(RegoleDoc.leggi(intero.copyOf(n)))
    }
}
