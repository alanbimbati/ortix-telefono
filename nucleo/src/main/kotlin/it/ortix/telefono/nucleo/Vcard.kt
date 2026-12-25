package it.ortix.telefono.nucleo

import java.security.MessageDigest

data class RigaVcard(val nome: String, val parametri: List<Pair<String, String>> = emptyList(), val valore: String) {
    fun parametro(n: String) = parametri.firstOrNull { it.first.equals(n, true) }?.second
    fun tipi() = parametri.filter { it.first.equals("TYPE", true) }.flatMap { it.second.uppercase().split(',') }.toSet()

    fun testo() = buildString {
        append(nome)
        for ((k, v) in parametri) {
            // virgolette e a capo non sono ammessi nei parametri
            val pulito = v.replace('"', '\'').replace(Regex("[\\r\\n]+"), " ")
            append(';').append(k).append('=')
            if (pulito.any { it in ";:," }) append('"').append(pulito).append('"') else append(pulito)
        }
        append(':').append(valore)
    }

    /** Campi unici per nome; quelli ripetibili hanno anche il valore normalizzato, così due aggiunte convivono. */
    fun chiave(): String = when (nome) {
        in UNICI -> nome
        "TEL" -> "TEL|" + (Numeri.chiave(Contatto.unesc(valore)) ?: valore.trim())
        "EMAIL" -> "EMAIL|" + valore.trim().lowercase()
        "CATEGORIES" -> "CATEGORIES|" + valore.trim()
        else -> "$nome|" + impronta(valore)
    }

    companion object {
        val UNICI = setOf("N", "NICKNAME", "ORG", "TITLE", "NOTE", "BDAY", "X-ANNIVERSARY", "PHOTO", "X-ORTIX-PREFERITO")

        fun impronta(s: String): String =
            MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).copyOf(6).esadecimale()

        fun leggi(riga: String): RigaVcard? {
            var virgolette = false
            var due = -1
            val tagli = ArrayList<Int>()
            for (i in riga.indices) {
                when (riga[i]) {
                    '"' -> virgolette = !virgolette
                    ';' -> if (!virgolette) tagli.add(i)
                    ':' -> if (!virgolette) { due = i; break }
                }
            }
            if (due <= 0) return null
            val pezzi = ArrayList<String>()
            var da = 0
            for (t in tagli) { pezzi.add(riga.substring(da, t)); da = t + 1 }
            pezzi.add(riga.substring(da, due))
            val parametri = pezzi.drop(1).filter { it.isNotEmpty() }.map {
                val u = it.indexOf('=')
                if (u < 0) "TYPE" to it else it.substring(0, u).uppercase() to it.substring(u + 1).trim('"')
            }
            return RigaVcard(pezzi[0].uppercase(), parametri, riga.substring(due + 1))
        }
    }
}

/**
 * Un contatto per file, vCard 3.0. Le proprietà standard restano leggibili da qualunque programma; le informazioni
 * per l'unione stanno in parametri e proprietà `X-ORTIX-*`. L'uscita è deterministica: due dispositivi con lo stesso
 * stato scrivono gli stessi byte, quindi non generano altri conflitti.
 */
object Vcard {
    private const val PUNTO = "X-ORTIX-P"
    private const val ALTRA = "X-ORTIX-ALT-"
    private val STRUTTURA = setOf("BEGIN", "END", "VERSION", "PRODID", "UID", "FN", "REV",
        "X-ORTIX-VISTI", "X-ORTIX-CANCELLATO", "X-ORTIX-CANCELLATO-IL", "X-ORTIX-SVUOTATO", "X-ABLABEL")

    fun scrivi(uid: String, doc: Doc): ByteArray {
        val out = StringBuilder()
        fun riga(s: String) = piega(s, out)
        riga("BEGIN:VCARD"); riga("VERSION:3.0"); riga("PRODID:-//Ortix//Ortix Telefono//IT"); riga("UID:" + Contatto.esc(uid))
        riga("FN:" + Contatto.esc(Contatto.da(doc.valori()).nomeVisibile().ifBlank { "Senza nome" }))
        for ((_, versioni) in doc.campi.toSortedMap()) {
            versioni.entries.sortedByDescending { it.key }.forEachIndexed { i, (p, testo) ->
                val r = RigaVcard.leggi(testo) ?: return@forEachIndexed
                val conPunto = r.copy(
                    nome = if (i == 0) r.nome else ALTRA + r.nome,
                    parametri = r.parametri + (PUNTO to "${p.dispositivo}.${p.n}.${RigaVcard.impronta(r.testo())}"),
                )
                riga(conPunto.testo())
            }
        }
        riga("X-ORTIX-VISTI:" + visti(doc.visti))
        if (doc.cancellato.isNotEmpty()) {
            riga("X-ORTIX-CANCELLATO:" + visti(doc.cancellato))
            riga("X-ORTIX-CANCELLATO-IL:" + doc.cancellatoIl)
        }
        if (doc.svuotato) riga("X-ORTIX-SVUOTATO:1")
        riga("END:VCARD")
        return out.toString().toByteArray()
    }

    /** vCard per l'esportazione, senza le informazioni di unione. */
    fun semplice(c: Contatto): ByteArray {
        val out = StringBuilder()
        piega("BEGIN:VCARD", out); piega("VERSION:3.0", out); piega("FN:" + Contatto.esc(c.nomeVisibile()), out)
        if (c.nome.vuoto) piega("N:" + Contatto.esc(c.nomeVisibile()) + ";;;;", out)
        c.campi().toSortedMap().values.forEach { piega(it, out) }
        piega("END:VCARD", out)
        return out.toString().toByteArray()
    }

    private fun visti(v: Visti) = v.toSortedMap().entries.joinToString(",") { "${it.key}=${it.value}" }
    private fun leggiVisti(s: String): Visti = s.split(',').mapNotNull {
        val u = it.lastIndexOf('=')
        if (u <= 0) null else it.substring(u + 1).toLongOrNull()?.let { n -> it.substring(0, u) to n }
    }.toMap()

    /** Righe di al massimo 75 byte, senza spezzare i caratteri. */
    private fun piega(s: String, out: StringBuilder) {
        var byte = 0; var i = 0
        while (i < s.length) {
            val cp = s.codePointAt(i)
            val n = when { cp < 0x80 -> 1; cp < 0x800 -> 2; cp < 0x10000 -> 3; else -> 4 }
            if (byte + n > 75) { out.append("\r\n "); byte = 1 }
            out.appendCodePoint(cp); byte += n; i += Character.charCount(cp)
        }
        out.append("\r\n")
    }

    class Illeggibile(motivo: String) : Exception(motivo)

    data class Letto(val uid: String?, val doc: Doc)

    /** Lancia [Illeggibile] se il file è parziale o non è una singola vCard: chi chiama lo salta, non lo interpreta come cancellazione. */
    fun leggi(byte: ByteArray): Letto {
        val testo = try {
            Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(byte)).toString().removePrefix("\uFEFF")
        } catch (_: java.nio.charset.CharacterCodingException) { throw Illeggibile("non è UTF-8") }
        val righe = testo.replace("\r\n", "\n").replace("\n ", "").replace("\n\t", "").split('\n').filter { it.isNotBlank() }
        if (righe.isEmpty()) throw Illeggibile("vuoto")
        if (!righe.first().trim().equals("BEGIN:VCARD", true)) throw Illeggibile("inizio mancante")
        if (!righe.last().trim().equals("END:VCARD", true)) throw Illeggibile("file incompleto")
        if (righe.count { it.trim().equals("BEGIN:VCARD", true) } != 1) throw Illeggibile("più contatti in un file")

        val lette = righe.map { RigaVcard.leggi(it) ?: throw Illeggibile("riga non valida") }
        val gruppi = lette.filter { it.nome.endsWith(".X-ABLABEL") }.associate { it.nome.substringBefore('.') to it.valore.removePrefix("_\$!<").removeSuffix(">!\$_") }
        fun prima(n: String) = lette.firstOrNull { it.nome == n }?.valore
        val nostro = prima("X-ORTIX-VISTI") != null
        var visti = prima("X-ORTIX-VISTI")?.let(::leggiVisti).orEmpty()
        val campi = HashMap<String, HashMap<Punto, String>>()

        fun aggiungi(r: RigaVcard, punto: Punto?) {
            // riga scritta o cambiata da un altro programma: punto ricavato dal contenuto, uguale su ogni dispositivo
            val p = punto ?: Punto("est" + RigaVcard.impronta(r.testo()), 1)
            if (punto == null) visti = visti + (p.dispositivo to 1L)
            campi.getOrPut(r.chiave()) { HashMap() }[p] = r.testo()
        }

        for (r0 in lette) {
            val gruppo = r0.nome.substringBefore('.', "")
            val base = r0.nome.substringAfter('.').removePrefix(ALTRA)
            if (base in STRUTTURA) continue
            val segno = r0.parametro(PUNTO)
            var param = r0.parametri.filter { it.first != PUNTO }
            gruppi[gruppo]?.let { param = param + (Contatto.ETICHETTA to it) }
            val r = RigaVcard(base, param, r0.valore)
            val pezzi = segno?.split('.')
            val punto = if (pezzi?.size == 3 && pezzi[2] == RigaVcard.impronta(r.testo())) Punto.da("${pezzi[0]}:${pezzi[1]}") else null
            if (!nostro && base == "CATEGORIES") {
                Contatto.dividi(r.valore, ',').forEach { aggiungi(r.copy(valore = it.trim()), null) }
            } else aggiungi(r, punto)
        }
        if (!nostro && "N" !in campi) {
            prima("FN")?.takeIf { it.isNotBlank() }?.let { aggiungi(RigaVcard("N", valore = ";$it;;;"), null) }
        }
        val doc = Doc(campi, visti, prima("X-ORTIX-CANCELLATO")?.let(::leggiVisti).orEmpty(),
            prima("X-ORTIX-CANCELLATO-IL")?.toLongOrNull() ?: 0, prima("X-ORTIX-SVUOTATO") == "1")
        return Letto(prima("UID")?.let(Contatto::unesc)?.takeIf { it.isNotBlank() }, doc)
    }
}

/** Senza String.format, che su Android pesa quando i contatti sono migliaia. */
internal fun ByteArray.esadecimale(): String {
    val cifre = "0123456789abcdef"
    return buildString(size * 2) { for (b in this@esadecimale) { append(cifre[(b.toInt() shr 4) and 15]); append(cifre[b.toInt() and 15]) } }
}
