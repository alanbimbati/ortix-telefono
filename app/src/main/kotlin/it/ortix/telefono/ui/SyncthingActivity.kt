package it.ortix.telefono.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import it.ortix.centro.CentroOrtix
import it.ortix.telefono.nucleo.*
import it.ortix.telefono.sync.Collegamento
import it.ortix.telefono.sync.Sincronia
import it.ortix.telefono.sync.Syncthing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.fossify.commons.activities.BaseComposeActivity
import org.fossify.commons.compose.extensions.enableEdgeToEdgeSimple
import org.fossify.commons.extensions.toast

/** Titolo e spiegazione dello stato. Il verde è riservato ad «Aggiornata su». */
@Composable
fun StatoCartella(v: Verdetto?, azioni: @Composable RowScope.() -> Unit) {
    val verde = v?.stato == StatoSyncthing.AGGIORNATA
    val buio = isSystemInDarkTheme()
    val fondo = if (!verde) MaterialTheme.colorScheme.surfaceVariant else if (buio) Color(0xFF1B4D2B) else Color(0xFFD3EFD9)
    val scritta = if (!verde) MaterialTheme.colorScheme.onSurfaceVariant else if (buio) Color(0xFFD3EFD9) else Color(0xFF0B3D1B)
    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), colors = CardDefaults.cardColors(containerColor = fondo, contentColor = scritta)) {
        Column(Modifier.padding(16.dp)) {
            Text(v?.titolo ?: "Controllo…", style = MaterialTheme.typography.titleMedium)
            v?.righe?.forEach { Text(it, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium) }
            Row(content = azioni)
        }
    }
}

class SyncthingActivity : BaseComposeActivity() {
    private var quadro by mutableStateOf<Syncthing.Quadro?>(null)
    private var occupato by mutableStateOf(false)
    private var messaggio by mutableStateOf<String?>(null)
    private var chiave by mutableStateOf("")
    private var senzaTls by mutableStateOf<Pair<String, String>?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // la chiave non deve finire in schermate né nell'elenco delle app recenti
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        enableEdgeToEdgeSimple()
        setContent { Contenuto() }
    }

    private val centro by lazy { CentroOrtix(this) }
    private var osservatore: Any? = null

    override fun onResume() {
        super.onResume()
        osservatore = centro.osserva { fai {} }
        fai {}
    }

    override fun onPause() {
        centro.smetti(osservatore)
        osservatore = null
        super.onPause()
    }

    private fun fai(azione: suspend () -> Unit) {
        if (occupato) return
        occupato = true
        lifecycleScope.launch {
            messaggio = try { withContext(Dispatchers.IO) { azione() }; null } catch (e: ErroreSyncthing) { e.problema.testo } catch (_: Exception) { "Operazione non riuscita." }
            quadro = withContext(Dispatchers.IO) { Syncthing.quadro(this@SyncthingActivity) }
            occupato = false
        }
    }

    private fun collega(testo: String) {
        val k = testo.trim()
        fai {
            if (!ChiaveSyncthing.plausibile(k)) throw ErroreSyncthing(ProblemaSyncthing.CHIAVE_ERRATA)
            val (indirizzo, impronta) = ClienteSyncthing.trova(Syncthing.INDIRIZZO)
            if (impronta == null) { senzaTls = indirizzo to k; return@fai }
            salva(indirizzo, impronta, k)
        }
    }

    private suspend fun salva(indirizzo: String, impronta: String?, k: String) {
        Collegamento.collega(this, indirizzo, impronta, k)
        withContext(Dispatchers.Main) {
            chiave = ""
            // la chiave non resta negli appunti, dove altre app potrebbero leggerla
            appunti().run { if (primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()?.trim() == k) clearPrimaryClip() }
        }
    }

    private fun appunti() = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager

    private fun apri(i: Intent) = try { startActivity(i) } catch (_: ActivityNotFoundException) { toast("Nessuna app può aprirlo") }

    @Composable
    private fun Contenuto() {
        var esporta by remember { mutableStateOf<Uri?>(null) }
        var cancella by remember { mutableStateOf(false) }
        val sopra = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { u ->
            if (u != null) { if (Syncthing.guardaSopra(this, u)) fai {} else toast("Questa cartella non contiene quella dei dati") }
        }
        val scegliFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { esporta = it }
        val scegliOrtix = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
            val u = r.data?.data
            if (u != null) fai { Sincronia.scegliCartella(this, u); Sincronia.esegui(this) }
        }
        var avanzate by rememberSaveable { mutableStateOf(false) }
        val q = quadro
        Schermata("Syncthing", this) {
            item { Box(Modifier.fillMaxWidth().height(4.dp)) { if (occupato) LinearProgressIndicator(Modifier.fillMaxWidth()) } }
            item { StatoCartella(q?.verdetto) { TextButton({ fai {} }, enabled = !occupato) { Text("Ricontrolla") } } }
            // senza chiave il messaggio riguarda la chiave: sta sotto il campo, dove si guarda dopo «Collega»
            if (q?.conChiave != false || !avanzate) messaggio?.let { m -> avviso(m) }
            if (q == null) return@Schermata

            val o = q.ortix
            if (o != null) {
                titolo("Con l'app Ortix")
                if (!o.assegnata) {
                    testo("Ortix può tenere questa cartella uguale sugli altri dispositivi e dirlo qui, senza chiavi da copiare.")
                    item { Pulsante("Chiedi la cartella a Ortix") { if (!centro.richiediCartella(this@SyncthingActivity)) toast("Apri Ortix e riprova") } }
                } else if (!ViaOrtix.stessaCartella(o.percorso, q.percorso)) {
                    testo("Ortix ha assegnato al Telefono la cartella ${o.percorso}. Usala per la sincronizzazione dei contatti e lo stato arriva da Ortix.")
                    item { Pulsante("Usa la cartella di Ortix") { scegliOrtix.launch(centro.scelta(o)) } }
                } else {
                    testo("Lo stato di questa cartella arriva da Ortix: la chiave non serve.")
                    item { Pulsante("Condividi la cartella in Ortix") { if (!centro.richiediCondivisione(this@SyncthingActivity)) toast("Questa versione di Ortix non lo sa fare: aprila e condividi da lì") } }
                }
            }
            if (!q.viaOrtix) {
                if (q.installata) item { Pulsante("Apri Syncthing") { Syncthing.app(this@SyncthingActivity)?.let(::apri) } }
                else {
                    titolo("Syncthing non risulta installato")
                    testo("Syncthing copia le cartelle fra i tuoi dispositivi, senza passare da un servizio in rete. Su Android l'app si chiama Syncthing-Fork. Ortix Telefono funziona anche senza.")
                    item { Pulsante("Apri la pagina di Syncthing-Fork") { apri(Intent(Intent.ACTION_VIEW, Uri.parse(Syncthing.PAGINA))) } }
                }

                if (q.verdetto.stato == StatoSyncthing.NON_COLLEGATA && q.verdetto.problema == null) {
                    titolo("Come collegare la cartella")
                    testo("1. Copia il percorso qui sotto.\n2. Apri Syncthing-Fork, scheda Cartelle, e tocca in alto a destra la cartella con il +.\n3. In «Directory» scegli la stessa cartella.\n4. In «Dispositivi» accendi quelli con cui condividerla, poi tocca «Crea».\n5. Accetta la cartella sull'altro dispositivo, poi torna qui e tocca «Ricontrolla».")
                    if (!q.segnale) {
                        testo("Hai già aggiunto a Syncthing una cartella più grande che contiene questa? Android non mi lascia guardare lì senza il tuo consenso.")
                        item { Pulsante("Guarda in una cartella superiore") { sopra.launch(Sincronia.cartella(this@SyncthingActivity)) } }
                    }
                }
            }
            q.percorso?.let { p ->
                item { Riga("Percorso della cartella", p) { TextButton({ appunti().setPrimaryClip(ClipData.newPlainText("Percorso", p)); toast("Percorso copiato") }) { Text("Copia") } } }
            }

            item { TextButton({ avanzate = !avanzate }, Modifier.padding(horizontal = 4.dp)) { Text(if (avanzate) "Avanzate ▴" else "Avanzate ▾") } }
            if (!avanzate) return@Schermata
            titolo("Conferma con la chiave API (facoltativa)")
            if (q.conChiave) {
                testo("Chiave salvata, cifrata su questo telefono. L'app legge soltanto: non cambia nulla in Syncthing.")
                item { TextButton({ cancella = true }, Modifier.padding(horizontal = 4.dp)) { Text("Cancella la chiave") } }
            } else {
                testo("Con la chiave l'app chiede a Syncthing, su questo telefono, se i dati sono arrivati agli altri dispositivi. Ogni installazione ha una chiave diversa.")
                testo("1. Apri Syncthing-Fork. Dev'essere in esecuzione: se è fermo, la scheda Stato dice perché.\n2. Vai in Impostazioni → Opzioni di Syncthing → Chiave API di Syncthing: un tocco la copia.\n3. Torna qui e incollala.")
                item {
                    OutlinedTextField(chiave, { chiave = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), label = { Text("Chiave API") }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password))
                }
                item {
                    Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton({ chiave = appunti().primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()?.trim().orEmpty().take(256) }) { Text("Incolla") }
                        Button({ collega(chiave) }, enabled = !occupato && chiave.isNotBlank()) { Text("Collega") }
                    }
                }
                messaggio?.let { m -> avviso(m) }
                item { TextButton({ scegliFile.launch(arrayOf("application/zip", "text/xml", "application/xml", "application/octet-stream")) }, Modifier.padding(horizontal = 4.dp)) { Text("Ho già un'esportazione di Syncthing") } }
            }
        }
        esporta?.let { u ->
            Conferma("Leggere la chiave da questo file?", "Prendo solo la chiave API e non copio altro. Il file contiene anche l'identità del tuo dispositivo: se non ti serve più, eliminalo o proteggilo con una password.", "Leggi la chiave", { esporta = null }) {
                fai {
                    val k = runCatching { contentResolver.openInputStream(u)?.use(ChiaveSyncthing::daEsportazione) }.getOrNull()
                    withContext(Dispatchers.Main) {
                        if (k == null) toast("Qui non trovo la chiave. Se il file ha una password, copiala da Syncthing-Fork.") else { chiave = k; toast("Chiave trovata: tocca «Collega»") }
                    }
                }
            }
        }
        senzaTls?.let { (indirizzo, k) ->
            Conferma("Collegamento non protetto", "Questo Syncthing non usa HTTPS: un'altra app del telefono potrebbe fingersi Syncthing e leggere la chiave.", "Collega lo stesso", { senzaTls = null }) { fai { salva(indirizzo, null, k) } }
        }
        if (cancella) Conferma("Cancellare la chiave?", "L'app non potrà più confermare se i dati sono arrivati. La sincronizzazione continua.", "Cancella", { cancella = false }) { fai { Collegamento.cancella(this) } }
    }

    @Composable
    private fun Pulsante(testo: String, tocca: () -> Unit) = OutlinedButton(tocca, Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) { Text(testo) }
}
