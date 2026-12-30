package it.ortix.telefono.sync

import android.content.Context
import android.provider.ContactsContract.RawContacts
import it.ortix.telefono.nucleo.Contatto
import it.ortix.telefono.nucleo.Duplicati
import it.ortix.telefono.nucleo.RigaRubrica
import org.fossify.commons.extensions.baseConfig

/**
 * Doppioni fra tutti gli account. Il contatto unito sta nell'account Ortix; gli originali degli altri account
 * non si toccano: si ricordano come «id:uid» e si nascondono finché il contatto unito esiste.
 */
object Doppioni {
    data class Gruppo(val righe: List<RubricaAndroid.Leggero>) {
        val titolo get() = righe.map { it.contatto.nomeVisibile().ifBlank { "Senza nome" } }.distinct().joinToString(" · ")
    }
    data class Trovati(val sicuri: List<Gruppo>, val dubbi: List<Gruppo>)
    data class Quanti(val sicuri: Int, val dubbi: Int)

    private val GRUPPI_DI_SISTEMA = setOf("My Contacts", "Starred in Android")

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("doppioni", Context.MODE_PRIVATE)
    private fun segnati(c: Context): Map<Int, String> = prefs(c).getStringSet("nascosti", emptySet()).orEmpty()
        .associate { it.substringBefore(':').toInt() to it.substringAfter(':') }
    private fun salva(c: Context, m: Map<Int, String>) = prefs(c).edit().putStringSet("nascosti", m.map { "${it.key}:${it.value}" }.toSet()).commit()

    /** Se il contatto unito sparisce, o l'account Ortix è filtrato via, gli originali tornano in vista. */
    @Synchronized
    fun nascosti(c: Context): Set<Int> {
        val segnati = segnati(c)
        val tipo = Conto.tipo(c)
        if (segnati.isEmpty() || "${Conto.NOME}:$tipo" in c.baseConfig.ignoredContactSources) return emptySet()
        val vivi = HashSet<String>()
        c.contentResolver.query(RawContacts.CONTENT_URI, arrayOf(RawContacts.SOURCE_ID), "${RawContacts.DELETED}=0 AND ${RawContacts.ACCOUNT_TYPE}=? AND ${RawContacts.ACCOUNT_NAME}=?",
            arrayOf(tipo, Conto.NOME), null)?.use { q -> while (q.moveToNext()) q.getString(0)?.let(vivi::add) }
        return segnati.filterValues { it in vivi }.keys
    }

    fun mostra(c: Context) { salva(c, emptyMap()) }

    fun cerca(c: Context): Trovati {
        val via = nascosti(c)
        val tutti = RubricaAndroid(c).leggeri().filter { it.id.toInt() !in via }
        val gruppi = Duplicati.trova(tutti.map { it.contatto }).map { g -> Gruppo(g.map { tutti[it] }.sortedByDescending { it.nostro }) }
            .sortedBy { it.titolo.lowercase() }
        val (sicuri, dubbi) = gruppi.partition { g -> Duplicati.sicuro(g.righe.map { it.contatto }) }
        return Trovati(sicuri, dubbi)
    }

    fun conta(c: Context) = cerca(c).let { t -> Quanti(t.sicuri.sumOf { it.righe.size }, t.dubbi.sumOf { it.righe.size }) }

    /** Falso se qualcosa è cambiato nel frattempo: non si tocca niente e si riprova. */
    fun unisci(c: Context, gruppo: Gruppo): Boolean {
        val rubrica = RubricaAndroid(c)
        val intere = rubrica.interi(gruppo.righe.map { it.id }).associateBy { it.id }
        val righe: List<RigaRubrica> = gruppo.righe.mapNotNull { intere[it.id] }
        if (righe.size != gruppo.righe.size) return false
        val nostri = gruppo.righe.filter { it.nostro }.map { intere.getValue(it.id) }
        val altri = gruppo.righe.filter { !it.nostro }.map { it.id.toInt() }
        val unito: Contatto = Duplicati.unisci(righe.map { it.contatto }).let { it.copy(gruppi = it.gruppi - GRUPPI_DI_SISTEMA) }
        val uid: String
        val primo = nostri.firstOrNull()
        if (primo == null) {
            uid = java.util.UUID.randomUUID().toString()
            rubrica.inserisci(uid, unito)
        } else {
            uid = primo.uid ?: java.util.UUID.randomUUID().toString().also { rubrica.assegnaUid(primo.id, it) }
            val adesso = rubrica.rileggi(primo.id) ?: return false
            if (!rubrica.aggiorna(adesso, unito)) return false
        }
        val persi = nostri.drop(1).mapNotNull { it.uid }.toSet()
        synchronized(this) {
            // chi era nascosto dietro un contatto che sparisce passa dietro quello che resta
            salva(c, segnati(c).mapValues { if (it.value in persi) uid else it.value } + altri.associateWith { uid })
        }
        nostri.drop(1).forEach { rubrica.eliminaDaUtente(it.id) }
        return true
    }
}
