package it.ortix.telefono

import android.content.Context
import it.ortix.telefono.sync.Sincronia
import org.fossify.commons.FossifyApp
import org.fossify.commons.helpers.MyContextWrapper

class OrtixApp : FossifyApp() {
    override fun attachBaseContext(base: Context) = super.attachBaseContext(MyContextWrapper(base).wrap(base, "it"))

    override fun onCreate() {
        super.onCreate()
        // la sincronizzazione non deve mai impedire di telefonare
        runCatching { Sincronia.programma(this) }
    }
}
