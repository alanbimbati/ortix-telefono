package it.ortix.telefono.nucleo

import com.google.i18n.phonenumbers.NumberParseException
import com.google.i18n.phonenumbers.PhoneNumberUtil

/**
 * Normalizzazione dei numeri. La chiave è E.164 (`+390212345678`) quando il numero si riconosce,
 * altrimenti le sole cifre (numeri brevi come 187). In Italia lo zero dei fissi resta.
 */
object Numeri {
    private val util: PhoneNumberUtil by lazy { PhoneNumberUtil.getInstance() }

    /** Numeri di emergenza noti per l'Italia e internazionali: ultima rete di sicurezza, oltre a quella di Android. */
    val EMERGENZA_BASE = setOf("112", "113", "114", "115", "117", "118", "1515", "1530", "116000", "911", "999")

    fun pulisci(grezzo: String): String {
        val decodificato = grezzo.trim().removePrefix("tel:").substringBefore(';')
        val out = StringBuilder()
        for (c in decodificato) {
            when {
                c == '+' && out.isEmpty() -> out.append('+')
                c.isDigit() -> out.append(Character.digit(c, 10))
                c == '*' || c == '#' -> out.append(c)
            }
        }
        return out.toString()
    }

    fun chiave(grezzo: String?, regione: String = "IT"): String? {
        if (grezzo.isNullOrBlank()) return null
        val pulito = pulisci(grezzo)
        if (pulito.none { it.isDigit() }) return null
        if ('*' in pulito || '#' in pulito) return pulito
        val conPiu = if (pulito.startsWith("00") && pulito.length > 6) "+" + pulito.drop(2) else pulito
        if (!conPiu.startsWith("+") && conPiu.length <= 6) return conPiu

        val diretto = analizza(conPiu, regione)
        if (diretto != null && util.isValidNumber(diretto)) return e164(diretto)
        // alcuni operatori consegnano "393331234567" senza il più
        if (!conPiu.startsWith("+")) {
            val conPrefisso = analizza("+$conPiu", regione)
            if (conPrefisso != null && util.isValidNumber(conPrefisso)) return e164(conPrefisso)
        }
        return if (diretto != null) e164(diretto) else conPiu
    }

    private fun analizza(numero: String, regione: String) = try {
        util.parse(numero, regione)
    } catch (_: NumberParseException) {
        null
    }

    private fun e164(n: com.google.i18n.phonenumbers.Phonenumber.PhoneNumber) =
        util.format(n, PhoneNumberUtil.PhoneNumberFormat.E164)

    /** `0844` -> `+390844`, `0044` -> `+44`, `+39 02` -> `+3902`. */
    fun chiavePrefisso(grezzo: String, regione: String = "IT"): String? {
        val pulito = pulisci(grezzo).filter { it == '+' || it.isDigit() }
        val cifre = pulito.filter { it.isDigit() }
        if (cifre.isEmpty()) return null
        return when {
            pulito.startsWith("+") -> pulito
            pulito.startsWith("00") -> if (cifre.length > 2) "+" + pulito.drop(2) else null
            else -> "+" + util.getCountryCodeForRegion(regione) + pulito
        }
    }

    fun estero(chiave: String, regione: String = "IT"): Boolean {
        if (!chiave.startsWith("+")) return false
        // San Marino e Vaticano usano anche numerazioni italiane, ma con il proprio prefisso sono esteri
        return !chiave.startsWith("+" + util.getCountryCodeForRegion(regione))
    }

    fun uguali(a: String?, b: String?, regione: String = "IT"): Boolean {
        val ka = chiave(a, regione) ?: return false
        return ka == chiave(b, regione)
    }

    fun emergenza(grezzo: String?): Boolean {
        val cifre = pulisci(grezzo ?: return false)
        return cifre in EMERGENZA_BASE || (cifre.startsWith("+39") && cifre.drop(3) in EMERGENZA_BASE)
    }
}

/** Ricerca sul tastierino: `222` trova "Abate", `39` trova anche i numeri che contengono 39. */
object T9 {
    private val mappa = buildMap {
        listOf("abc" to '2', "def" to '3', "ghi" to '4', "jkl" to '5', "mno" to '6', "pqrs" to '7', "tuv" to '8', "wxyz" to '9')
            .forEach { (lettere, cifra) -> lettere.forEach { put(it, cifra) } }
    }

    fun cifre(testo: String): String =
        java.text.Normalizer.normalize(testo.lowercase(), java.text.Normalizer.Form.NFD)
            .mapNotNull { c -> mappa[c] ?: c.takeIf { it.isDigit() } }
            .joinToString("")

    fun corrisponde(nome: String, digitato: String): Boolean {
        if (digitato.isEmpty()) return true
        val parole = nome.split(' ', '-', '\'', '.').filter { it.isNotBlank() }
        return parole.indices.any { i -> cifre(parole.drop(i).joinToString("")).startsWith(digitato) }
    }
}
