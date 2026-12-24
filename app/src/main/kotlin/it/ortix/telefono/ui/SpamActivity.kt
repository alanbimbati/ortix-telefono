package it.ortix.telefono.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import it.ortix.telefono.antispam.Antispam
import it.ortix.telefono.antispam.Fermata
import it.ortix.telefono.antispam.RegistroBlocchi
import it.ortix.telefono.nucleo.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.fossify.commons.activities.BaseComposeActivity
import org.fossify.commons.compose.extensions.enableEdgeToEdgeSimple
import org.fossify.commons.extensions.isDefaultDialer
import org.fossify.commons.extensions.toast

class SpamActivity : BaseComposeActivity() {
    companion object {
        const val REGISTRO = "registro"
        val AZIONI = listOf(Azione.CONSENTI to "Lascia passare", Azione.SEGNALA to "Squilla e segnala", Azione.SILENZIA to "Silenzia", Azione.RIFIUTA to "Rifiuta")
        fun nome(a: Azione) = AZIONI.first { it.first == a }.second
        const val LISTA_ITALIA = "https://github.com/thesqual87/blocklist-telefonica-italia"
    }

    private data class Dati(val regole: RegoleSpam, val registro: List<Fermata>, val liste: List<ListaSpam>, val android: Int, val attiva: Boolean)
    private var dati by mutableStateOf<Dati?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdgeSimple()
        val apriRegistro = intent.getBooleanExtra(REGISTRO, false)
        setContent { Contenuto(apriRegistro) }
    }

    override fun onResume() { super.onResume(); aggiorna() }

    private fun aggiorna(prima: () -> Unit = {}) {
        lifecycleScope.launch {
            dati = withContext(Dispatchers.IO) {
                runCatching(prima).onFailure { e -> withContext(Dispatchers.Main) { toast(e.message ?: "Operazione non riuscita") } }
                Dati(Antispam.regole(this@SpamActivity), RegistroBlocchi.tutte(this@SpamActivity), Antispam.liste(this@SpamActivity),
                    Antispam.bloccatiDaAndroid(this@SpamActivity).size, isDefaultDialer())
            }
        }
    }

    private fun imposta(chiave: String, a: Azione) = aggiorna { Antispam.scrivi(this, chiave, a.codice) }

    private fun importa(uri: Uri) = aggiorna {
        val nome = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "lista.csv"
        val byte = contentResolver.openInputStream(uri)!!.use { it.readBytes() }
        val n = Antispam.importaLista(this, nome, byte)
        runOnUiThread { toast("Lista importata: $n voci") }
    }

    @Composable
    private fun Contenuto(apriRegistro: Boolean) {
        var scheda by remember { mutableIntStateOf(if (apriRegistro) 1 else 0) }
        var generale by remember { mutableStateOf<Triple<String, String, Azione>?>(null) }
        var nuovo by remember { mutableStateOf<String?>(null) }
        var modifica by remember { mutableStateOf<Pair<String, String>?>(null) }
        val file = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(::importa) }
        val d = dati

        Schermata("Blocco spam", this) {
            item {
                PrimaryTabRow(scheda) { listOf("Regole", "Registro", "Liste").forEachIndexed { i, t -> Tab(scheda == i, { scheda = i }, text = { Text(t) }) } }
            }
            if (d == null) return@Schermata
            if (!d.attiva) avviso("Il blocco funziona solo quando questa è l'app Telefono predefinita.")
            when (scheda) {
                0 -> {
                    testo("I contatti in rubrica e i numeri di emergenza passano sempre. Se qualcosa non funziona, il telefono squilla.")
                    if (d.android > 0) avviso("${d.android} numeri sono bloccati da Android, che non tiene conto delle eccezioni.") {
                        TextButton({ aggiorna { Antispam.spostaDaAndroid(this@SpamActivity) } }) { Text("Spostali qui") }
                    }
                    titolo("Chiamate da")
                    item { Riga("Numeri nascosti", nome(d.regole.nascosti), { generale = Triple(RegoleDoc.NASCOSTI, "Numeri nascosti", d.regole.nascosti) }) }
                    item { Riga("Numeri esteri", nome(d.regole.esteri), { generale = Triple(RegoleDoc.ESTERI, "Numeri esteri", d.regole.esteri) }) }
                    item { Riga("Numeri fuori dalla rubrica", nome(d.regole.sconosciuti), { generale = Triple(RegoleDoc.SCONOSCIUTI, "Numeri fuori dalla rubrica", d.regole.sconosciuti) }) }
                    titolo("Numeri bloccati")
                    items(d.regole.numeri.entries.sortedBy { it.key }) { (k, r) ->
                        Riga(k, listOf(nome(r.azione), r.nota, if (r.ancheInRubrica) "in rubrica" else "").filter { it.isNotBlank() }.joinToString(" · "), { modifica = RegoleDoc.numero(k) to k }) {
                            TextButton({ aggiorna { Antispam.sblocca(this@SpamActivity, k) } }) { Text("Sblocca") }
                        }
                    }
                    item { TextButton({ nuovo = "numero" }, Modifier.padding(horizontal = 4.dp)) { Text("Aggiungi un numero") } }
                    titolo("Prefissi bloccati")
                    items(d.regole.prefissi.entries.sortedBy { it.key }) { (k, r) ->
                        Riga("$k…", nome(r.azione), { modifica = RegoleDoc.prefisso(k) to k }) {
                            TextButton({ aggiorna { Antispam.scrivi(this@SpamActivity, RegoleDoc.prefisso(k), null) } }) { Text("Togli") }
                        }
                    }
                    item { TextButton({ nuovo = "prefisso" }, Modifier.padding(horizontal = 4.dp)) { Text("Aggiungi un prefisso") } }
                    items(SUGGERIMENTI_ITALIA.filter { Numeri.chiavePrefisso(it.prefisso) !in d.regole.prefissi }) { s ->
                        Riga(s.titolo, s.spiegazione) { TextButton({ aggiorna { Antispam.bloccaPrefisso(this@SpamActivity, s.prefisso, Azione.RIFIUTA, s.titolo) } }) { Text("Blocca") } }
                    }
                    titolo("Eccezioni: passano sempre")
                    items(d.regole.eccezioni.keys.sorted()) { k ->
                        Riga(k) { TextButton({ aggiorna { Antispam.scrivi(this@SpamActivity, RegoleDoc.eccezione(k), null) } }) { Text("Togli") } }
                    }
                    item { TextButton({ nuovo = "eccezione" }, Modifier.padding(horizontal = 4.dp)) { Text("Aggiungi un'eccezione") } }
                }
                1 -> {
                    if (d.registro.isEmpty()) testo("Nessuna chiamata segnalata, silenziata o rifiutata.")
                    items(d.registro) { f ->
                        val esito = when (f.azione) { Azione.RIFIUTA -> "Rifiutata"; Azione.SILENZIA -> "Silenziata"; else -> "Segnalata" }
                        Riga(f.numero ?: "Numero nascosto", "$esito · ${f.motivo}${if (f.dettaglio.isBlank()) "" else " (${f.dettaglio})"}\n${quando(f.quando)}") {
                            val n = f.numero
                            if (n != null && Numeri.chiave(n) !in d.regole.eccezioni) TextButton({ aggiorna { Antispam.consentiSempre(this@SpamActivity, n) } }) { Text("Consenti") }
                        }
                    }
                    if (d.registro.isNotEmpty()) item { TextButton({ aggiorna { RegistroBlocchi.svuota(this@SpamActivity) } }, Modifier.padding(horizontal = 4.dp)) { Text("Svuota il registro") } }
                }
                else -> {
                    testo("Il controllo avviene sul telefono: il numero di chi chiama non esce mai. L'app non ha il permesso di usare Internet, quindi le liste si scaricano intere dal browser e si importano da qui.")
                    avviso("Non esiste oggi una lista aperta valida per l'Italia: quella italiana trovata contiene pochissimi numeri. Non aspettarti una protezione misurabile dalle liste; contano di più le tue regole.")
                    item { Riga("Che cosa fare con i numeri in lista", nome(d.regole.liste), { generale = Triple(RegoleDoc.LISTE, "Numeri in una lista spam", d.regole.liste) }) }
                    titolo("Liste importate")
                    items(d.liste) { l -> Riga(l.nome, "${l.dimensione} voci") { TextButton({ aggiorna { Antispam.eliminaLista(this@SpamActivity, l.nome) } }) { Text("Elimina") } } }
                    item {
                        Row(Modifier.padding(horizontal = 4.dp)) {
                            TextButton({ file.launch(arrayOf("text/*", "application/octet-stream")) }) { Text("Importa un file CSV") }
                            TextButton({ runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(LISTA_ITALIA))) } }) { Text("Apri la fonte") }
                        }
                    }
                    testo("Fonte: Blocklist telefonica Italia, licenza CC BY-SA 4.0. Formato: numero, gravità, categoria; un asterisco finale indica un prefisso.")
                }
            }
        }

        generale?.let { (k, t, a) -> Scelta(t, AZIONI, a, { generale = null }) { imposta(k, it) } }
        modifica?.let { (k, n) ->
            val r = if (k.startsWith("numero:")) d?.regole?.numeri?.get(n) else d?.regole?.prefissi?.get(n)
            Scelta(n, AZIONI.drop(1), r?.azione, { modifica = null }) { a -> aggiorna { Antispam.scrivi(this, k, RegoleDoc.valore((r ?: Regola(a)).copy(azione = a))) } }
        }
        nuovo?.let { tipo ->
            var testo by remember { mutableStateOf("") }
            AlertDialog({ nuovo = null }, title = { Text(when (tipo) { "numero" -> "Blocca un numero"; "prefisso" -> "Blocca un prefisso"; else -> "Numero sempre consentito" }) },
                text = { OutlinedTextField(testo, { testo = it }, singleLine = true, label = { Text(if (tipo == "prefisso") "Per esempio 0844 o +44" else "Numero") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone)) },
                confirmButton = {
                    TextButton({
                        val t = testo; nuovo = null
                        aggiorna {
                            val fatto = when (tipo) {
                                "numero" -> Antispam.blocca(this, t)
                                "prefisso" -> Antispam.bloccaPrefisso(this, t, Azione.RIFIUTA)
                                else -> { Antispam.consentiSempre(this, t); Numeri.chiave(t) != null }
                            }
                            if (!fatto) error("Questo numero non si può aggiungere")
                        }
                    }) { Text("Aggiungi") }
                }, dismissButton = { TextButton({ nuovo = null }) { Text("Annulla") } })
        }
    }
}
