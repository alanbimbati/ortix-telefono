package it.ortix.telefono.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import ezvcard.Ezvcard
import ezvcard.VCardVersion
import ezvcard.io.text.VCardReader
import it.ortix.telefono.nucleo.*
import it.ortix.telefono.sync.Conto
import it.ortix.telefono.sync.Doppioni
import it.ortix.telefono.sync.RubricaAndroid
import it.ortix.telefono.sync.Sincronia
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.fossify.commons.activities.BaseComposeActivity
import org.fossify.commons.compose.extensions.enableEdgeToEdgeSimple
import org.fossify.commons.extensions.toast
import org.fossify.commons.helpers.ContactsHelper
import org.fossify.commons.models.contacts.Group
import org.fossify.contacts.activities.GroupContactsActivity
import org.fossify.contacts.helpers.GROUP

class OrganizzaActivity : BaseComposeActivity() {
    companion object {
        const val UNISCI = "unisci"
    }

    private var chiedi = false
    private data class Dati(val nostri: List<RigaRubrica>, val altri: List<Contatto>, val gruppi: List<Group>, val doppioni: Doppioni.Trovati, val nascosti: Int, val condivisa: Boolean)
    private var dati by mutableStateOf<Dati?>(null)
    private var occupato by mutableStateOf(false)
    private var avanzamento by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdgeSimple()
        chiedi = savedInstanceState == null && intent.getBooleanExtra(UNISCI, false)
        setContent { Contenuto() }
    }

    override fun onResume() { super.onResume(); fai { null } }

    private fun fai(azione: () -> String?) {
        lifecycleScope.launch {
            occupato = true
            dati = withContext(Dispatchers.IO) {
                val c = this@OrganizzaActivity
                val esito = runCatching { Sincronia.preparaConto(c); azione() }
                withContext(Dispatchers.Main) { esito.exceptionOrNull()?.let { toast(it.message ?: "Operazione non riuscita") } ?: esito.getOrNull()?.let { toast(it) } }
                val rubrica = RubricaAndroid(c)
                val nostri = rubrica.leggi().orEmpty().filter { !it.eliminato }
                Dati(nostri, rubrica.altri(), ContactsHelper(c).getStoredGroupsSync().sortedBy { it.title },
                    Doppioni.cerca(c), Doppioni.nascosti(c).size, Sincronia.cartella(c) != null)
            }
            occupato = false
            avanzamento = 0
        }
    }

    /** Gli originali restano: Android mostra le due copie come un contatto solo. */
    private fun copia() = fai {
        val rubrica = RubricaAndroid(this)
        val presenti = rubrica.leggi().orEmpty().filter { !it.eliminato }.map { impronta(it.contatto) }.toMutableSet()
        val nuovi = rubrica.altri().filter { presenti.add(impronta(it)) }
        val fatti = rubrica.inserisciTutti(nuovi.asSequence()) { avanzamento = it }
        Sincronia.richiedi(this)
        if (nuovi.isEmpty()) "Erano già tutti nell'account Ortix" else "$fatti contatti copiati"
    }

    private fun impronta(c: Contatto) = c.nomeVisibile().lowercase() + c.telefoni.mapNotNull { Numeri.chiave(it.valore) }.sorted() + c.email.map { it.valore.lowercase() }.sorted()

    private fun unisci(gruppo: Doppioni.Gruppo) = fai {
        if (!Doppioni.unisci(this, gruppo)) error("Il contatto è cambiato nel frattempo: riprova")
        Sincronia.richiedi(this)
        "Contatti uniti"
    }

    private fun unisciTutti(gruppi: List<Doppioni.Gruppo>) = fai {
        var fatti = 0
        gruppi.forEachIndexed { i, g ->
            if (runCatching { Doppioni.unisci(this, g) }.getOrDefault(false)) fatti++
            if (i % 20 == 19) avanzamento = i + 1
        }
        Sincronia.richiedi(this)
        if (fatti == gruppi.size) "Doppioni uniti: ${gruppi.sumOf { it.righe.size }} contatti in $fatti" else "Uniti $fatti gruppi su ${gruppi.size}: per gli altri riprova"
    }

    private fun mostraOriginali() = fai {
        Doppioni.mostra(this)
        "Originali di nuovo in elenco"
    }

    private fun importa(uri: Uri) = fai {
        var letti = 0
        val fatti = contentResolver.openInputStream(uri)!!.use { flusso ->
            val lettore = VCardReader(flusso.buffered())
            val contatti = generateSequence { lettore.readNext() }.mapNotNull { scheda ->
                letti++
                runCatching { Contatto.da(Vcard.leggi(Ezvcard.write(scheda).version(VCardVersion.V3_0).prodId(false).go().toByteArray()).doc.valori()) }.getOrNull()
            }
            RubricaAndroid(this).inserisciTutti(contatti) { avanzamento = it }
        }
        Sincronia.richiedi(this)
        if (fatti == letti) "$fatti contatti importati" else "$fatti contatti importati su $letti"
    }

    private fun esporta(uri: Uri) = fai {
        val rubrica = RubricaAndroid(this)
        val tutti = rubrica.leggi().orEmpty().filter { !it.eliminato }.map { it.contatto }.toMutableList()
        val presenti = tutti.map(::impronta).toMutableSet()
        rubrica.altri().forEach { if (presenti.add(impronta(it))) tutti += it }
        contentResolver.openOutputStream(uri, "wt")!!.use { out -> tutti.forEach { out.write(Vcard.semplice(it)) } }
        "${tutti.size} contatti esportati"
    }

    @Composable
    private fun Contenuto() {
        val apri = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(::importa) }
        val salva = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/x-vcard")) { it?.let(::esporta) }
        var daUnire by remember { mutableStateOf<Doppioni.Gruppo?>(null) }
        var gruppo by remember { mutableStateOf(false) }
        var tutti by remember { mutableStateOf<List<Doppioni.Gruppo>?>(null) }
        val d = dati
        Schermata("Organizza contatti", this) {
            item { Box(Modifier.fillMaxWidth().height(4.dp)) { if (occupato) LinearProgressIndicator(Modifier.fillMaxWidth()) } }
            if (avanzamento > 0) testo("Contatti scritti finora: $avanzamento")
            if (d == null) { testo("Cerco i doppioni…"); return@Schermata }
            val sicuri = d.doppioni.sicuri
            titolo("Doppioni")
            item { Button({ tutti = sicuri }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), enabled = !occupato && sicuri.isNotEmpty()) { Text("Unisci tutti i doppioni (${sicuri.sumOf { it.righe.size }})") } }
            if (sicuri.isEmpty() && d.doppioni.dubbi.isEmpty()) testo("Nessun doppione: ho guardato i contatti di tutti gli account del telefono.")
            else if (sicuri.isEmpty()) testo("Niente da unire in un colpo solo: guarda qui sotto.")
            items(sicuri) { g -> Riga(g.titolo, "${g.righe.size} contatti") { TextButton({ daUnire = g }, enabled = !occupato) { Text("Unisci") } } }
            if (d.doppioni.dubbi.isNotEmpty()) {
                titolo("Da controllare")
                testo("Hanno un numero o un'email in comune ma nomi diversi: forse sono due persone.")
                items(d.doppioni.dubbi) { g -> Riga(g.titolo, "${g.righe.size} contatti") { TextButton({ daUnire = g }, enabled = !occupato) { Text("Unisci") } } }
            }
            if (d.nascosti > 0) item { Riga("Originali nascosti", "${d.nascosti} contatti di altri account, non toccati: nell'elenco vedi quello unito.") { TextButton(::mostraOriginali, enabled = !occupato) { Text("Mostra") } } }
            titolo("Dove stanno i contatti")
            item { Riga("Account Ortix", "${d.nostri.size} contatti. Sono nella rubrica di sistema, visibili alle altre app, e sono quelli che si sincronizzano.") }
            if (d.altri.isNotEmpty()) item { Riga("Altri account e memoria del telefono", "${d.altri.size} contatti. La copia lascia gli originali al loro posto.") { TextButton(::copia, enabled = !occupato) { Text("Copia in Ortix") } } }
            testo("Se disinstalli l'app, Android toglie anche i contatti dell'account Ortix: prima esportali o usa la cartella sincronizzata.")
            titolo("Gruppi")
            items(d.gruppi) { g -> Riga(g.title, "", { startActivity(Intent(this@OrganizzaActivity, GroupContactsActivity::class.java).putExtra(GROUP, g)) }) }
            item { TextButton({ gruppo = true }, Modifier.padding(horizontal = 4.dp)) { Text("Nuovo gruppo") } }
            titolo("File vCard")
            item { Row(Modifier.padding(horizontal = 4.dp)) { TextButton({ apri.launch(arrayOf("text/x-vcard", "text/vcard", "text/directory", "application/octet-stream")) }) { Text("Importa") }; TextButton({ salva.launch("contatti.vcf") }) { Text("Esporta tutti") } } }
        }
        val doveVa = "\n\nIl contatto unito sta nell'account Ortix" + (if (d?.condivisa == true) ", quindi anche nella cartella condivisa" else "") +
            ". Numeri, email e note si conservano. I contatti degli altri account non si cancellano: li nascondo dall'elenco e puoi rivederli."
        LaunchedEffect(d != null) {
            if (chiedi && d != null) { chiedi = false; if (d.doppioni.sicuri.isNotEmpty()) tutti = d.doppioni.sicuri }
        }
        daUnire?.let { g ->
            Conferma("Unire ${g.righe.size} contatti in 1?", g.righe.joinToString("\n") { r -> "• " + (listOf(r.contatto.nomeVisibile()) + r.contatto.telefoni.map { it.valore } + r.contatto.email.map { it.valore }).distinct().joinToString(", ") } +
                doveVa, "Unisci", { daUnire = null }) { unisci(g) }
        }
        tutti?.let { g ->
            Conferma("Unire ${g.sumOf { it.righe.size }} contatti in ${g.size}?", g.take(30).joinToString("\n") { "• " + it.righe.joinToString(" + ") { r -> r.contatto.nomeVisibile() } } +
                (if (g.size > 30) "\n… e altri ${g.size - 30} gruppi" else "") + doveVa, "Unisci tutti", { tutti = null }) { unisciTutti(g) }
        }
        if (gruppo) {
            var nome by remember { mutableStateOf("") }
            AlertDialog({ gruppo = false }, title = { Text("Nuovo gruppo") }, text = { OutlinedTextField(nome, { nome = it }, singleLine = true, label = { Text("Nome") }) },
                confirmButton = { TextButton({ gruppo = false; val n = nome.trim(); if (n.isNotEmpty()) fai { ContactsHelper(this).createNewGroup(n, Conto.NOME, Conto.tipo(this)); null } }) { Text("Crea") } },
                dismissButton = { TextButton({ gruppo = false }) { Text("Annulla") } })
        }
    }
}
