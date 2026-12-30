package it.ortix.telefono.nucleo

/** Contatti che sembrano la stessa persona. È solo una proposta: l'unione la conferma l'utente. */
object Duplicati {
    /** Gruppi di indici con almeno un numero, un'email o un nome completo in comune. */
    fun trova(contatti: List<Contatto>, regione: String = "IT"): List<List<Int>> {
        val padre = IntArray(contatti.size) { it }
        fun radice(i: Int): Int { var r = i; while (padre[r] != r) r = padre[r]; padre[i] = r; return r }
        val visti = HashMap<String, Int>()
        contatti.forEachIndexed { i, c ->
            val chiavi = c.telefoni.mapNotNull { t -> Numeri.chiave(t.valore, regione)?.let { "t:$it" } } +
                c.email.map { "e:" + it.valore.trim().lowercase() } +
                listOfNotNull(nome(c)?.let { "n:$it" })
            for (k in chiavi) visti.put(k, i)?.let { padre[radice(i)] = radice(it) }
        }
        return contatti.indices.groupBy(::radice).values.filter { it.size > 1 }
    }

    /**
     * Vero se i nomi del gruppo possono essere della stessa persona ("A. Prova", "Ada Prova", nome tagliato dalla SIM, nessun nome).
     * Falso se sono chiaramente due (numero di casa in comune): quel gruppo non si unisce senza guardarlo.
     */
    fun sicuro(gruppo: List<Contatto>): Boolean {
        val nomi = gruppo.filter { !it.nome.vuoto }.map { parole(it) }.filter { it.isNotEmpty() }
        return nomi.indices.all { i -> (i + 1 until nomi.size).all { compatibili(nomi[i], nomi[it]) } }
    }

    private fun compatibili(a: List<String>, b: List<String>): Boolean {
        if (a.sorted().joinToString("") == b.sorted().joinToString("") || a.joinToString("") == b.joinToString("")) return true
        val (corto, lungo) = if (a.size <= b.size) a to b else b to a
        val liberi = lungo.toMutableList()
        return corto.sortedByDescending { it.length }.all { p ->
            val trovata = liberi.firstOrNull { it == p } ?: liberi.firstOrNull { it.startsWith(p) || p.startsWith(it) }
            trovata != null && liberi.remove(trovata)
        }
    }

    private fun parole(c: Contatto): List<String> =
        java.text.Normalizer.normalize(c.nomeVisibile().lowercase(), java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "").split(Regex("[^\\p{L}\\d]+")).filter { it.isNotEmpty() }

    /** Un nome di una sola parola ("Marco") è troppo comune per proporre l'unione. */
    private fun nome(c: Contatto): String? {
        val parole = parole(c)
        return if (c.nome.vuoto || parole.size < 2) null else parole.sorted().joinToString(" ")
    }

    /** Unisce senza perdere dati: i valori singoli in contrasto finiscono nelle note. */
    fun unisci(contatti: List<Contatto>, regione: String = "IT"): Contatto {
        val primo = contatti.first()
        val note = LinkedHashSet<String>()
        fun uno(nome: String, scelta: (Contatto) -> String): String {
            val valori = contatti.map(scelta).filter { it.isNotBlank() }.distinct()
            valori.drop(1).forEach { note += "$nome: $it" }
            return valori.firstOrNull().orEmpty()
        }
        val nome = contatti.map { it.nome }.maxBy { it.toString().length }
        contatti.map { it.nome.toString() }.filter { it.isNotBlank() && it != nome.toString() }.forEach { note += "Altro nome: $it" }
        val soprannome = uno("Soprannome") { it.soprannome }
        val azienda = uno("Azienda") { it.azienda }
        val ruolo = uno("Ruolo") { it.ruolo }
        val eventi = contatti.flatMap { it.eventi }.distinct()
        val compleanni = eventi.filter { it.tipo == 3 }
        compleanni.drop(1).forEach { note += "Compleanno: ${it.valore}" }
        val anniversari = eventi.filter { it.tipo == 1 }
        anniversari.drop(1).forEach { note += "Anniversario: ${it.valore}" }
        val testi = contatti.map { it.note.trim() }.filter { it.isNotEmpty() }.distinct()
        return primo.copy(
            nome = nome, soprannome = soprannome, azienda = azienda, ruolo = ruolo,
            // unire di nuovo lo stesso contatto non ripete le righe già scritte
            note = (testi.filter { t -> testi.none { it != t && "\n$t\n" in "\n$it\n" } } + note.filter { n -> testi.none { n in it.lines() } }).joinToString("\n"),
            telefoni = contatti.flatMap { it.telefoni }.distinctBy { Numeri.chiave(it.valore, regione) ?: it.valore },
            email = contatti.flatMap { it.email }.distinctBy { it.valore.trim().lowercase() },
            indirizzi = contatti.flatMap { it.indirizzi }.distinctBy { listOf(it.testo, it.via, it.citta, it.cap) },
            siti = contatti.flatMap { it.siti }.distinct(),
            eventi = compleanni.take(1) + anniversari.take(1) + eventi.filter { it.tipo != 3 && it.tipo != 1 },
            messaggistica = contatti.flatMap { it.messaggistica }.distinctBy { it.tipo to it.valore },
            gruppi = contatti.flatMap { it.gruppi }.toSet(),
            preferito = contatti.any { it.preferito },
            foto = contatti.firstOrNull { it.foto.isNotEmpty() }?.foto.orEmpty(),
        )
    }
}
