package it.ortix.telefono.ui

import android.app.Activity
import android.content.Context
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import it.ortix.centro.CentroOrtix
import it.ortix.telefono.nucleo.TestiOrtix
import it.ortix.telefono.nucleo.ViaOrtix
import it.ortix.telefono.sync.Sincronia
import it.ortix.telefono.sync.Syncthing
import org.fossify.commons.extensions.toast

/** Quello che l'app Ortix dice adesso. [stato] è null se manca, non risponde o non riconosce il Telefono. */
data class DatiOrtix(val installato: Boolean, val stato: CentroOrtix.Stato?, val stessaCartella: Boolean, val senzaCartella: Boolean,
    val dispositivi: List<CentroOrtix.Dispositivo>, val conflitti: List<CentroOrtix.Conflitto>) {
    /** Il riquadro parla della cartella della rubrica: lo stato letto direttamente non serve ripeterlo. */
    val parlaDiQuesta get() = stato != null && stato.assegnata && stessaCartella

    companion object {
        /** Mai sul thread principale: parla con un altro processo. */
        fun leggi(c: Context): DatiOrtix {
            val centro = CentroOrtix(c)
            val installato = CentroOrtix.impronta(c, CentroOrtix.PACCHETTO) != null
            val stato = centro.stato().takeIf { centro.contratto() > 0 && it.disponibile }
            val stessa = stato != null && ViaOrtix.stessaCartella(stato.percorso, Syncthing.percorso(c))
            if (stessa && Syncthing.diOrtix(c)) centro.accesso(stato!!) // a ogni lettura: così l'accesso resta dopo un riavvio
            return DatiOrtix(installato, stato, stessa, Sincronia.cartella(c) == null, if (stessa) centro.dispositivi() else emptyList(), if (stessa) centro.conflitti() else emptyList())
        }
    }
}

/** La richiesta di cartella a Ortix, ricordata finché si torna: la schermata può anche essere ricreata. */
object RichiestaOrtix {
    private const val CHIAVE = "richiesta-ortix"

    /** Chiede a Ortix la cartella del Telefono: quella di adesso se c'è, altrimenti Ortix propone Ortix/Telefono. */
    fun chiedi(activity: Activity, assegnata: String?): Boolean {
        Sincronia.prefs(activity).edit().putString(CHIAVE, assegnata.orEmpty()).commit()
        return CentroOrtix(activity).richiediCartella(activity, Syncthing.percorso(activity))
    }

    /** Al ritorno, con lo stato appena letto: la cartella da prendere subito, o null. */
    fun daPrendere(c: Context, d: DatiOrtix): CentroOrtix.Stato? {
        val prima = Sincronia.prefs(c).getString(CHIAVE, null) ?: return null
        Sincronia.prefs(c).edit().remove(CHIAVE).commit()
        val o = d.stato?.takeIf { it.assegnata } ?: return null
        return o.takeIf { ViaOrtix.daPrendere(prima.ifEmpty { null }, it.percorso, Syncthing.percorso(c), Syncthing.diOrtix(c)) }
    }
}

/** La sezione «Sincronizzazione» comune alle app Ortix. [usa] porta la rubrica nella cartella già assegnata. */
fun LazyListScope.riquadroOrtix(d: DatiOrtix?, activity: Activity, usa: (CentroOrtix.Stato) -> Unit) {
    if (d == null) return
    val centro = CentroOrtix(activity)
    fun nonAperto(ok: Boolean) { if (!ok) activity.toast(TestiOrtix.NON_APERTO, android.widget.Toast.LENGTH_LONG) }
    fun apriOrtix() {
        val i = activity.packageManager.getLaunchIntentForPackage(CentroOrtix.PACCHETTO)
        if (i != null) activity.startActivity(i) else nonAperto(false)
    }
    titolo(TestiOrtix.SEZIONE)
    val o = d.stato
    item {
        val verde = d.parlaDiQuesta && o!!.aggiornata
        val buio = isSystemInDarkTheme()
        val fondo = if (!verde) MaterialTheme.colorScheme.surfaceVariant else if (buio) Color(0xFF1B4D2B) else Color(0xFFD3EFD9)
        val scritta = if (!verde) MaterialTheme.colorScheme.onSurfaceVariant else if (buio) Color(0xFFD3EFD9) else Color(0xFF0B3D1B)
        Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), colors = CardDefaults.cardColors(containerColor = fondo, contentColor = scritta)) {
            Column(Modifier.padding(16.dp)) {
                when {
                    !d.installato -> Text(TestiOrtix.MANCA)
                    o == null -> { Text(TestiOrtix.MUTO); TextButton(::apriOrtix) { Text("Apri Ortix") } }
                    !o.assegnata -> {
                        Text(TestiOrtix.titolo(o.codice), style = MaterialTheme.typography.titleMedium)
                        TestiOrtix.sotto(o.codice, o.spiegazione)?.let { Text(it, Modifier.padding(top = 4.dp)) }
                        TextButton({ nonAperto(RichiestaOrtix.chiedi(activity, null)) }) { Text("Usa la cartella di Ortix") }
                    }
                    !d.stessaCartella -> {
                        Text("Ortix ha assegnato al Telefono la cartella ${o.percorso}" + if (d.senzaCartella) "." else ", diversa da quella della rubrica.")
                        TextButton({ usa(o) }) { Text("Usa la cartella di Ortix") }
                    }
                    else -> {
                        Text(TestiOrtix.titolo(o.codice), style = MaterialTheme.typography.titleMedium)
                        TestiOrtix.sotto(o.codice, o.spiegazione)?.let { Text(it, Modifier.padding(top = 4.dp)) }
                        d.dispositivi.forEach { Text("${it.nome}: ${TestiOrtix.dispositivo(it.collegato, it.aggiornato)}", Modifier.padding(top = 4.dp)) }
                        TestiOrtix.conflitti(o.conflitti)?.let { Text(it, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleSmall) }
                        d.conflitti.forEach { Text("${it.copia} – ${it.originale}", style = MaterialTheme.typography.bodySmall) }
                        Row {
                            TextButton({ nonAperto(centro.richiediCondivisione(activity)) }) { Text("Condividi") }
                            if (o.codice != CentroOrtix.Codici.NON_COLLEGATA) TextButton({ nonAperto(centro.richiediRevoca(activity)) }) { Text("Smetti di condividere") }
                        }
                    }
                }
            }
        }
    }
    if (d.parlaDiQuesta) testo(TestiOrtix.COPIA)
}
