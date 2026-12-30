package it.ortix.telefono

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import it.ortix.telefono.sync.Doppioni
import org.fossify.commons.helpers.ContactsHelper
import it.ortix.telefono.sync.Sincronia
import org.fossify.commons.FossifyApp
import org.fossify.commons.helpers.MyContextWrapper

class OrtixApp : FossifyApp() {
    // Il contesto di base resta quello di Android: se lo si sostituisce, Android non riesce più ad avviare
    // i ricevitori del manifest (i pulsanti Rispondi e Rifiuta dell'avviso di chiamata) e l'app si chiude.
    // I testi in italiano si ottengono cambiando soltanto le risorse.
    @Volatile private var italiano: Context? = null

    override fun getResources(): Resources {
        val base = baseContext ?: return super.getResources()
        val c = italiano ?: MyContextWrapper(base).wrap(base, "it").also { italiano = it }
        return c.resources
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        italiano = null // tema chiaro o scuro, dimensione dei caratteri: si ricalcola
        super.onConfigurationChanged(newConfig)
    }

    override fun onCreate() {
        super.onCreate()
        ContactsHelper.nascosti = { runCatching { Doppioni.nascosti(it) }.getOrDefault(emptySet()) }
        // la sincronizzazione non deve mai impedire di telefonare
        runCatching { Sincronia.programma(this) }
    }
}
