package it.ortix.telefono.ui

import android.Manifest
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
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
import it.ortix.telefono.registra.Registratore
import it.ortix.telefono.sync.CartellaOrtix
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.fossify.commons.activities.BaseComposeActivity
import org.fossify.commons.compose.extensions.enableEdgeToEdgeSimple
import org.fossify.commons.extensions.toast

class RegistrazioniActivity : BaseComposeActivity() {
    private data class Dati(val attiva: Boolean, val vivavoce: Boolean, val microfono: Boolean, val servizio: Boolean, val cartella: Boolean, val voci: List<Registratore.Voce>)
    private var dati by mutableStateOf<Dati?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdgeSimple()
        setContent { Contenuto() }
    }

    override fun onResume() { super.onResume(); aggiorna() }

    private fun aggiorna(azione: () -> Unit = {}) {
        lifecycleScope.launch {
            dati = withContext(Dispatchers.IO) {
                val c = this@RegistrazioniActivity
                azione()
                val voci = Registratore.elenco(c)
                Dati(Registratore.attiva(c), Registratore.vivavoce(c), Registratore.microfono(c), Registratore.servizioAcceso(c), CartellaOrtix.albero(c) != null, voci)
            }
        }
    }

    @Composable
    private fun Contenuto() {
        val permesso = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { aggiorna() }
        val cartella = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { u ->
            if (u != null) aggiorna { CartellaOrtix.accetta(this, u) }
        }
        var accendi by remember { mutableStateOf(false) }
        var cancella by remember { mutableStateOf<Registratore.Voce?>(null) }
        val d = dati
        Schermata("Registrazione chiamate", this) {
            if (d == null) return@Schermata
            avviso("Android non lascia registrare la linea: si registra dal microfono. L'altra persona si sente col vivavoce, e su alcuni telefoni può non sentirsi per niente. Fai una prova prima di contarci.")
            item { Riga("Registra le chiamate", "Parte quando la chiamata è attiva. Avvisa chi è dall'altra parte.") { Switch(d.attiva, { si -> if (si) accendi = true else aggiorna { Registratore.imposta(this@RegistrazioniActivity, "attiva", false) } }) } }
            if (d.attiva) {
                item { Riga("Vivavoce automatico", "Senza, di solito si sente solo la tua voce.") { Switch(d.vivavoce, { si -> aggiorna { Registratore.imposta(this@RegistrazioniActivity, "vivavoce", si) } }) } }
                titolo("Cosa serve")
                item { Riga("Microfono", if (d.microfono) "Consentito" else "Manca il permesso") { if (!d.microfono) TextButton({ permesso.launch(Manifest.permission.RECORD_AUDIO) }) { Text("Consenti") } } }
                item { Riga("Servizio di accessibilità", if (d.servizio) "Acceso" else "In Accessibilità accendi «Ortix Telefono». Se Android lo blocca: Impostazioni → App → Ortix Telefono → menu in alto → «Consenti impostazioni con restrizioni».") { if (!d.servizio) TextButton({ startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }) { Text("Apri") } } }
            }
            item { Riga("Cartella Ortix", if (d.cartella) "I file vanno in Ortix/Registrazioni, fuori dalla rubrica condivisa." else "Apri «Ortix» (se non c'è, creala) e tocca «Usa questa cartella». Fino ad allora le registrazioni restano nell'app.") { if (!d.cartella) TextButton({ cartella.launch(CartellaOrtix.suggerita()) }) { Text("Scegli") } } }
            titolo("Registrazioni")
            if (d.voci.isEmpty()) testo("Nessuna registrazione nella cartella Ortix.")
            items(d.voci) { v ->
                Riga(v.nome.removeSuffix(".m4a"), "${v.byte / 1024} kB · tocca per ascoltare", {
                    runCatching { startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(v.uri, "audio/mp4").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) }.onFailure { toast("Nessuna app può aprirla") }
                }) { TextButton({ cancella = v }) { Text("Elimina") } }
            }
        }
        if (accendi) Conferma("Registrare le chiamate?", "Registrare una conversazione a cui partecipi è consentito in Italia; diffonderla senza consenso no. Informa chi è dall'altra parte.", "Accendi", { accendi = false }) {
            aggiorna { Registratore.imposta(this, "attiva", true) }
            if (!Registratore.microfono(this)) permesso.launch(Manifest.permission.RECORD_AUDIO)
        }
        cancella?.let { v -> Conferma("Eliminare la registrazione?", v.nome, "Elimina", { cancella = null }) { aggiorna { Registratore.elimina(this, v) } } }
    }
}
