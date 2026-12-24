package it.ortix.telefono.nucleo

import java.util.Base64

/** [tipo] ed [etichetta] seguono i codici di ContactsContract (0 = etichetta libera). */
data class Voce(val valore: String, val tipo: Int = 0, val etichetta: String = "")

data class Nome(val prefisso: String = "", val nome: String = "", val secondo: String = "", val cognome: String = "", val suffisso: String = "") {
    val vuoto get() = listOf(prefisso, nome, secondo, cognome, suffisso).all { it.isBlank() }
    override fun toString() = listOf(prefisso, nome, secondo, cognome, suffisso).filter { it.isNotBlank() }.joinToString(" ")
}

data class Indirizzo(
    val testo: String, val via: String = "", val casella: String = "", val quartiere: String = "",
    val citta: String = "", val regione: String = "", val cap: String = "", val paese: String = "",
    val tipo: Int = 1, val etichetta: String = "",
)

data class Contatto(
    val nome: Nome = Nome(),
    val soprannome: String = "",
    val azienda: String = "",
    val ruolo: String = "",
    val note: String = "",
    val telefoni: List<Voce> = emptyList(),
    val email: List<Voce> = emptyList(),
    val indirizzi: List<Indirizzo> = emptyList(),
    val siti: List<String> = emptyList(),
    val eventi: List<Voce> = emptyList(),
    val messaggistica: List<Voce> = emptyList(),
    val gruppi: Set<String> = emptySet(),
    val preferito: Boolean = false,
    /** JPEG o PNG in base64. */
    val foto: String = "",
) {
    fun nomeVisibile() = nome.toString().ifBlank { soprannome }.ifBlank { azienda }
        .ifBlank { telefoni.firstOrNull()?.valore.orEmpty() }.ifBlank { email.firstOrNull()?.valore.orEmpty() }

    /** I campi come righe vCard, ciascuna con la sua chiave di unione: più telefoni aggiunti altrove convivono. */
    fun campi(): Map<String, String> {
        val m = LinkedHashMap<String, String>()
        fun metti(r: RigaVcard) { m[r.chiave()] = r.testo() }
        if (!nome.vuoto) metti(RigaVcard("N", valore = listOf(nome.cognome, nome.nome, nome.secondo, nome.prefisso, nome.suffisso).joinToString(";") { esc(it) }))
        if (soprannome.isNotBlank()) metti(RigaVcard("NICKNAME", valore = esc(soprannome)))
        if (azienda.isNotBlank()) metti(RigaVcard("ORG", valore = esc(azienda)))
        if (ruolo.isNotBlank()) metti(RigaVcard("TITLE", valore = esc(ruolo)))
        if (note.isNotBlank()) metti(RigaVcard("NOTE", valore = esc(note)))
        telefoni.filter { it.valore.isNotBlank() }.forEach { metti(RigaVcard("TEL", TEL.parametri(it.tipo, it.etichetta), it.valore.trim())) }
        email.filter { it.valore.isNotBlank() }.forEach { metti(RigaVcard("EMAIL", EMAIL.parametri(it.tipo, it.etichetta), it.valore.trim())) }
        indirizzi.forEach {
            val strutturato = listOf(it.casella, it.quartiere, it.via, it.citta, it.regione, it.cap, it.paese)
            val pezzi = if (strutturato.all(String::isBlank)) listOf("", "", it.testo, "", "", "", "") else strutturato
            if (pezzi.any(String::isNotBlank)) metti(RigaVcard("ADR", ADR.parametri(it.tipo, it.etichetta), pezzi.joinToString(";") { p -> esc(p) }))
        }
        siti.filter { it.isNotBlank() }.forEach { metti(RigaVcard("URL", valore = it.trim())) }
        eventi.filter { it.valore.isNotBlank() }.forEach {
            when (it.tipo) {
                3 -> metti(RigaVcard("BDAY", valore = it.valore))
                1 -> metti(RigaVcard("X-ANNIVERSARY", valore = it.valore))
                else -> metti(RigaVcard("X-EVENTO", if (it.etichetta.isBlank()) emptyList() else listOf(ETICHETTA to it.etichetta), it.valore))
            }
        }
        messaggistica.filter { it.valore.isNotBlank() }.forEach {
            val p = ArrayList<Pair<String, String>>().apply { add("X-PROTOCOLLO" to it.tipo.toString()); if (it.etichetta.isNotBlank()) add(ETICHETTA to it.etichetta) }
            metti(RigaVcard("X-ORTIX-IM", p, esc(it.valore)))
        }
        gruppi.filter { it.isNotBlank() }.forEach { metti(RigaVcard("CATEGORIES", valore = esc(it))) }
        if (preferito) metti(RigaVcard("X-ORTIX-PREFERITO", valore = "1"))
        if (foto.isNotEmpty()) metti(RigaVcard("PHOTO", listOf("ENCODING" to "b", "TYPE" to tipoFoto(foto)), foto))
        return m
    }

    companion object {
        const val ETICHETTA = "X-ETICHETTA"
        private val TEL = Tipi(1 to "HOME", 2 to "CELL", 3 to "WORK", 4 to "WORK,FAX", 5 to "HOME,FAX", 6 to "PAGER", 7 to "VOICE", 12 to "MAIN")
        private val EMAIL = Tipi(1 to "HOME", 2 to "WORK", 3 to "INTERNET", 4 to "CELL")
        private val ADR = Tipi(1 to "HOME", 2 to "WORK", 3 to "POSTAL")

        private fun tipoFoto(b64: String) = if (b64.startsWith("iVBOR")) "PNG" else "JPEG"
        fun esc(s: String) = s.replace("\\", "\\\\").replace("\r\n", "\n").replace("\n", "\\n").replace(";", "\\;").replace(",", "\\,")

        fun unesc(s: String): String {
            val b = StringBuilder(); var i = 0
            while (i < s.length) {
                if (s[i] == '\\' && i + 1 < s.length) { i++; b.append(if (s[i] == 'n' || s[i] == 'N') '\n' else s[i]) } else b.append(s[i])
                i++
            }
            return b.toString()
        }

        fun dividi(s: String, sep: Char): List<String> {
            val out = ArrayList<String>(); val b = StringBuilder(); var i = 0
            while (i < s.length) {
                when {
                    s[i] == '\\' && i + 1 < s.length -> { b.append(s[i]).append(s[i + 1]); i++ }
                    s[i] == sep -> { out.add(b.toString()); b.clear() }
                    else -> b.append(s[i])
                }
                i++
            }
            return out.apply { add(b.toString()) }
        }

        fun da(campi: Map<String, String>): Contatto {
            var c = Contatto()
            for ((_, testo) in campi.toSortedMap()) {
                val r = RigaVcard.leggi(testo) ?: continue
                val tipi = r.tipi()
                val etichetta = r.parametro(ETICHETTA).orEmpty()
                when (r.nome) {
                    "N" -> {
                        val p = dividi(r.valore, ';').map { unesc(it).trim() }
                        c = c.copy(nome = Nome(p.getOrElse(3) { "" }, p.getOrElse(1) { "" }, p.getOrElse(2) { "" }, p.getOrElse(0) { "" }, p.getOrElse(4) { "" }))
                    }
                    "NICKNAME" -> c = c.copy(soprannome = unesc(r.valore))
                    "ORG" -> c = c.copy(azienda = dividi(r.valore, ';').map(::unesc).filter { it.isNotBlank() }.joinToString(", "))
                    "TITLE" -> c = c.copy(ruolo = unesc(r.valore))
                    "NOTE" -> c = c.copy(note = unesc(r.valore))
                    "TEL" -> c = c.copy(telefoni = c.telefoni + Voce(unesc(r.valore).removePrefix("tel:"), TEL.codice(tipi, etichetta, r, 2), etichetta))
                    "EMAIL" -> c = c.copy(email = c.email + Voce(unesc(r.valore), EMAIL.codice(tipi, etichetta, r, 1), etichetta))
                    "ADR" -> {
                        val p = dividi(r.valore, ';').map { unesc(it).trim() }
                        fun g(i: Int) = p.getOrElse(i) { "" }
                        val testo = listOf(g(2), g(1), listOf(g(5), g(3), g(4)).filter(String::isNotBlank).joinToString(" "), g(6), g(0)).filter(String::isNotBlank).joinToString("\n")
                        c = c.copy(indirizzi = c.indirizzi + Indirizzo(testo, g(2), g(0), g(1), g(3), g(4), g(5), g(6), ADR.codice(tipi, etichetta, r, 1), etichetta))
                    }
                    "URL" -> c = c.copy(siti = c.siti + r.valore)
                    "BDAY" -> c = c.copy(eventi = c.eventi + Voce(data(r.valore), 3))
                    "X-ANNIVERSARY", "ANNIVERSARY" -> c = c.copy(eventi = c.eventi + Voce(data(r.valore), 1))
                    "X-EVENTO" -> c = c.copy(eventi = c.eventi + Voce(r.valore, if (etichetta.isEmpty()) 2 else 0, etichetta))
                    "X-ORTIX-IM" -> c = c.copy(messaggistica = c.messaggistica + Voce(unesc(r.valore), r.parametro("X-PROTOCOLLO")?.toIntOrNull() ?: -1, etichetta))
                    "CATEGORIES" -> c = c.copy(gruppi = c.gruppi + dividi(r.valore, ',').map { unesc(it).trim() }.filter { it.isNotEmpty() })
                    "X-ORTIX-PREFERITO" -> c = c.copy(preferito = r.valore == "1")
                    "PHOTO" -> fotoDa(r)?.let { c = c.copy(foto = it) }
                }
            }
            return c
        }

        /** 19800115 -> 1980-01-15; toglie l'ora. */
        private fun data(v: String): String {
            val d = v.substringBefore('T')
            return if (Regex("\\d{8}").matches(d)) "${d.take(4)}-${d.substring(4, 6)}-${d.drop(6)}" else d
        }

        private fun fotoDa(r: RigaVcard): String? {
            val b64 = r.valore.substringAfter("base64,").filterNot { it.isWhitespace() }
            return b64.takeIf { it.isNotEmpty() && runCatching { Base64.getDecoder().decode(it) }.isSuccess }
        }
    }

    private class Tipi(vararg coppie: Pair<Int, String>) {
        private val nomi = coppie.toMap()

        fun parametri(tipo: Int, etichetta: String): List<Pair<String, String>> = when {
            tipo == 0 && etichetta.isNotBlank() -> listOf(ETICHETTA to etichetta)
            tipo in nomi -> nomi.getValue(tipo).split(',').map { "TYPE" to it }
            else -> listOf("X-ANDROID-TIPO" to tipo.toString())
        }

        fun codice(tipi: Set<String>, etichetta: String, r: RigaVcard, predefinito: Int): Int {
            if (etichetta.isNotBlank()) return 0
            r.parametro("X-ANDROID-TIPO")?.toIntOrNull()?.let { return it }
            return nomi.entries.sortedByDescending { it.value.length }.firstOrNull { tipi.containsAll(it.value.split(',')) }?.key ?: predefinito
        }
    }
}
