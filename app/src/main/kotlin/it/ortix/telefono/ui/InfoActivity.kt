package it.ortix.telefono.ui

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.compose.setContent
import org.fossify.commons.activities.BaseComposeActivity
import org.fossify.commons.compose.extensions.enableEdgeToEdgeSimple
import org.fossify.phone.BuildConfig

class InfoActivity : BaseComposeActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdgeSimple()
        val licenza = assets.open("LICENSE.txt").bufferedReader().use { it.readText() }
        setContent {
            Schermata("Informazioni", this) {
                item { Riga("Ortix Telefono", "Versione ${BuildConfig.VERSION_NAME}") }
                titolo("I tuoi dati")
                testo("L'app non si collega a Internet e non contiene servizi Google. Ha il permesso Internet perché Android lo richiede anche per parlare con Syncthing su questo stesso telefono, e lo usa solo se le dai la chiave. Numeri, contatti e registro escono dal telefono solo se scegli una cartella da sincronizzare con un'altra app.")
                titolo("Tornare indietro")
                item { Riga("Scegli l'app Telefono predefinita", "Apri «App Telefono» e seleziona quella che usavi prima.", { startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)) }) }
                titolo("Opera modificata")
                testo("Ortix Telefono è un'opera derivata e modificata nel 2026 da Fossify Phone, Fossify Contacts e Fossify Commons (© Fossify e contributori), a loro volta derivati da Simple Mobile Tools (© Tibor Kaputa e contributori). Non è un prodotto Fossify e Fossify non risponde di questa versione.")
                testo("Licenza: GNU GPL versione 3. Hai diritto di ricevere il codice sorgente, modificarlo e ridistribuirlo alle stesse condizioni. Nessuna garanzia.")
                testo("Altre parti: AndroidX, Material Components, Kotlin, Glide, Gson, libphonenumber, EventBus, IndicatorFastScroll, AutoFitTextView, RecyclerView-FastScroller, Joda-Time (Apache 2.0); ez-vcard (BSD).")
                titolo("Testo della licenza")
                testo(licenza)
            }
        }
    }
}
