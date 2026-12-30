package it.ortix.telefono.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import it.ortix.centro.CentroOrtix
import it.ortix.telefono.nucleo.Esito
import it.ortix.telefono.nucleo.SceltaMassa
import it.ortix.telefono.nucleo.StatoSyncthing
import it.ortix.telefono.nucleo.ViaOrtix
import it.ortix.telefono.sync.CartellaOrtix
import it.ortix.telefono.nucleo.Verdetto
import it.ortix.telefono.sync.ChiamataAltrove
import it.ortix.telefono.sync.RubricaAndroid
import it.ortix.telefono.sync.Sincronia
import it.ortix.telefono.sync.Syncthing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.fossify.commons.activities.BaseComposeActivity
import org.fossify.commons.compose.extensions.enableEdgeToEdgeSimple
import org.fossify.commons.extensions.toast

class SincroniaActivity : BaseComposeActivity() {
    companion object { const val PROPONI_ORTIX = "proponi-ortix" }
    private data class Dati(val cartella: String?, val ultimo: Sincronia.Ultimo?, val conflitti: List<Sincronia.Conflitto>, val cestino: List<Sincronia.Cestinato>,
        val altri: Int, val registro: Boolean, val altrove: List<ChiamataAltrove>)
    private var dati by mutableStateOf<Dati?>(null)
    private var occupato by mutableStateOf(false)
    private var verdetto by mutableStateOf<Verdetto?>(null)
    private val centro by lazy { CentroOrtix(this) }
    private var ortix by mutableStateOf<CentroOrtix.Stato?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdgeSimple()
        setContent { Contenuto() }
    }

    override fun onResume() {
        super.onResume()
        lifecycleScope.launch { ortix = withContext(Dispatchers.IO) { centro.stato().takeIf { it.disponibile } } }
        fai { Sincronia.esegui(this) }
    }

    private fun fai(azione: () -> Unit) {
        lifecycleScope.launch {
            occupato = true
            // il primo giro con molti contatti dura minuti: intanto si mostra quello che già si sa
            if (dati == null) dati = Dati(Sincronia.nomeCartella(this@SincroniaActivity), Sincronia.ultimo(this@SincroniaActivity), emptyList(), emptyList(), 0, Sincronia.registroAttivo(this@SincroniaActivity), emptyList())
            dati = withContext(Dispatchers.IO) {
                val c = this@SincroniaActivity
                runCatching(azione).onFailure { e -> withContext(Dispatchers.Main) { toast(e.message ?: "Operazione non riuscita") } }
                Dati(Sincronia.nomeCartella(c), Sincronia.ultimo(c), Sincronia.conflitti(c), Sincronia.cestino(c), runCatching { RubricaAndroid(c).altri().size }.getOrDefault(0),
                    Sincronia.registroAttivo(c), if (Sincronia.registroAttivo(c)) Sincronia.chiamateAltrove(c) else emptyList())
            }
            occupato = false
            // dopo il giro: così si guardano anche i file appena scritti
            verdetto = withContext(Dispatchers.IO) { Syncthing.quadro(this@SincroniaActivity).verdetto }
        }
    }

    /** Con Ortix si apre la sua scelta dei dispositivi; altrimenti la guida di Syncthing. */
    private fun condividi() {
        val o = ortix
        if (o != null && o.assegnata && ViaOrtix.stessaCartella(o.percorso, Syncthing.percorso(this)) && centro.richiediCondivisione(this)) return
        startActivity(Intent(this, SyncthingActivity::class.java))
    }

    @Composable
    private fun Contenuto() {
        val scegli = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { u ->
            if (u != null) fai {
                Sincronia.scegliCartella(this, CartellaOrtix.accetta(this, u))
                // si vede subito la cartella scelta, prima di un giro che può durare minuti
                dati = dati?.copy(cartella = Sincronia.nomeCartella(this), ultimo = null)
                Sincronia.esegui(this)
            }
        }
        val scegliOrtix = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
            val u = r.data?.data
            if (u != null) fai { Sincronia.scegliCartella(this, u); Sincronia.esegui(this) }
        }
        var proposta by rememberSaveable { mutableStateOf(intent.getBooleanExtra(PROPONI_ORTIX, false)) }
        LaunchedEffect(Unit) { if (proposta && Sincronia.cartella(this@SincroniaActivity) == null) { proposta = false; scegli.launch(CartellaOrtix.suggerita()) } }
        var scollega by remember { mutableStateOf(false) }
        var registro by remember { mutableStateOf(false) }
        val d = dati
        Schermata("Sincronizzazione", this) {
            item { Box(Modifier.fillMaxWidth().height(4.dp)) { if (occupato) LinearProgressIndicator(Modifier.fillMaxWidth()) } }
            avviso("La cartella non è cifrata da noi: chi può aprirla legge contatti e regole. Proteggi i dispositivi e, se serve, usa le cartelle cifrate di Syncthing.")
            if (d == null) return@Schermata
            if (d.cartella == null) {
                testo("La rubrica va nella cartella Ortix, in Ortix/Telefono. Nella finestra di Android apri «Ortix» (se non c'è, creala) e tocca «Usa questa cartella».")
                item { Button({ scegli.launch(CartellaOrtix.suggerita()) }, Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) { Text("Usa la cartella Ortix") } }
                testo("I contatti dell'account Ortix diventano file vCard, uno per contatto; le regole antispam un file JSON. Se nella cartella ci sono già dei contatti, vengono uniti.")
                ortix?.let { o ->
                    if (o.assegnata) {
                        testo("Ortix ha assegnato al Telefono la cartella ${o.percorso}: usandola lo stato di sincronizzazione arriva da Ortix, senza chiavi.")
                        item { Button({ scegliOrtix.launch(centro.scelta(o)) }, Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) { Text("Usa la cartella di Ortix") } }
                    } else item { OutlinedButton({ if (!centro.richiediCartella(this@SincroniaActivity)) toast("Apri Ortix e riprova") }, Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) { Text("Chiedi la cartella a Ortix") } }
                }
                item { TextButton({ scegli.launch(null) }, Modifier.padding(horizontal = 8.dp)) { Text("Scegli un'altra cartella") } }
                return@Schermata
            }
            item { Riga("Cartella", d.cartella) { TextButton({ scegli.launch(null) }) { Text("Cambia") } } }
            if (occupato) testo("Sto aggiornando la cartella. Con migliaia di contatti la prima volta può durare diversi minuti; puoi uscire, riprende da dove è arrivata.")
            item {
                StatoCartella(verdetto) { TextButton({ startActivity(Intent(this@SincroniaActivity, SyncthingActivity::class.java)) }) { Text(if (verdetto?.stato == StatoSyncthing.NON_COLLEGATA) "Come collegarla" else "Dettagli") } }
            }
            item { Button({ condividi() }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) { Text("Condividi la rubrica") } }
            testo("Scegli con quali dispositivi Syncthing tenere uguale la rubrica. Chi la riceve può leggere e modificare i contatti.")
            titolo("Conflitti")
            if (d.conflitti.isEmpty()) testo("Nessun contatto da scegliere.")
            else testo("Modificati in modo diverso su due dispositivi: tocca la versione da tenere.")
            items(d.conflitti) { x ->
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Text("${x.nome}: ${Sincronia.nomeCampo(x.campo)}", style = MaterialTheme.typography.titleMedium)
                    x.versioni.forEach { v -> OutlinedButton({ fai { Sincronia.risolvi(this@SincroniaActivity, x, v) } }, Modifier.fillMaxWidth().padding(top = 4.dp)) { Text(Sincronia.leggibile(v)) } }
                }
            }
            d.ultimo?.let { u ->
                item { Riga(if (u.esito == Esito.FATTO) "Contatti scritti nella cartella" else "Da controllare", "${u.contatti} contatti · ${quando(u.quando)}") { TextButton({ fai { Sincronia.esegui(this@SincroniaActivity) } }, enabled = !occupato) { Text("Adesso") } } }
                when (u.esito) {
                    Esito.CARTELLA_SVUOTATA -> avviso("La cartella risulta svuotata. Non ho cancellato nulla dalla rubrica. Se l'hai scollegata per errore, rimettila; altrimenti posso riempirla di nuovo con i contatti di questo telefono.") {
                        TextButton({ fai { Sincronia.esegui(this@SincroniaActivity, riempi = true) } }) { Text("Riempi di nuovo") }
                    }
                    Esito.CARTELLA_NON_RAGGIUNGIBILE -> avviso("Non riesco a usare la cartella (${u.dettaglio}). La rubrica non è stata toccata. Controlla che esista ancora oppure sceglila di nuovo.")
                    Esito.RUBRICA_NON_LEGGIBILE -> avviso("Manca il permesso per i contatti: la sincronizzazione è ferma.")
                    Esito.FORMATO_PIU_RECENTE -> avviso("La cartella è stata scritta da una versione più recente dell'app: aggiorna questo telefono.")
                    Esito.FATTO -> Unit
                }
                if (u.attesa > 0) avviso("Stanno per sparire ${u.attesa} contatti in una volta sola: sembra un incidente, quindi mi sono fermato.") {
                    TextButton({ fai { Sincronia.esegui(this@SincroniaActivity, massa = SceltaMassa.RIPRISTINA) } }) { Text("Tienili") }
                    TextButton({ fai { Sincronia.esegui(this@SincroniaActivity, massa = SceltaMassa.CONFERMA) } }) { Text("Cancellali") }
                }
                if (u.illeggibili.isNotEmpty()) testo("File incompleti o illeggibili, lasciati dove sono: ${u.illeggibili.joinToString(", ")}. Di solito Syncthing li sta ancora copiando.")
            }
            if (d.altri > 0) testo("${d.altri} contatti stanno in altri account o nella memoria del telefono e non vengono sincronizzati. Puoi copiarli da «Organizza contatti».")
            if (d.cestino.isNotEmpty()) titolo("Cestino (90 giorni)")
            items(d.cestino) { x -> Riga(x.nome, "Cancellato il ${quando(x.quando)}") { TextButton({ fai { Sincronia.ripristina(this@SincroniaActivity, x.uid) } }) { Text("Ripristina") } } }
            titolo("Registro chiamate")
            item {
                Riga("Condividi il registro chiamate", "Spento all'inizio: dice con chi e quando parli. Se lo accendi, gli ultimi 90 giorni finiscono in chiaro nella cartella.") {
                    Switch(d.registro, { si -> if (si) registro = true else fai { Sincronia.attivaRegistro(this@SincroniaActivity, false) } })
                }
            }
            if (d.altrove.isNotEmpty()) titolo("Chiamate degli altri dispositivi")
            items(d.altrove.take(200)) { x -> Riga(x.numero.ifBlank { "Numero nascosto" }, "${when (x.tipo) { 1 -> "Ricevuta"; 2 -> "Effettuata"; 3 -> "Persa"; 5 -> "Rifiutata"; 6 -> "Bloccata"; else -> "Altro" }} · ${quando(x.quando)} · dispositivo ${x.dispositivo}") }
            item { TextButton({ scollega = true }, Modifier.padding(4.dp)) { Text("Smetti di sincronizzare") } }
        }
        if (scollega) Conferma("Smettere di sincronizzare?", "I contatti restano nel telefono e i file restano nella cartella.", "Smetti", { scollega = false }) { fai { Sincronia.scollega(this) } }
        if (registro) Conferma("Condividere il registro chiamate?", "Numeri, date e durate saranno leggibili da chiunque apra la cartella.", "Condividi", { registro = false }) { fai { Sincronia.attivaRegistro(this, true) } }
    }
}
