package it.ortix.telefono.antispam

import androidx.core.app.NotificationCompat
import android.os.Build
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.telecom.Call
import android.telecom.CallScreeningService
import android.telecom.TelecomManager
import android.util.Log
import it.ortix.telefono.nucleo.*
import it.ortix.telefono.ui.SpamActivity
import org.fossify.phone.R
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Risponde ad Android prima che il telefono squilli. Nel dubbio la chiamata passa: errore, permesso mancante,
 * attesa oltre [ATTESA_MS]. Se il processo cade, Android stesso lascia squillare.
 */
class FiltroChiamate : CallScreeningService() {
    companion object {
        private const val ATTESA_MS = 3_000L
        private const val CANALE = "chiamate-bloccate"
        private const val TAG = "FiltroChiamate"
        private val esecutore = Executors.newCachedThreadPool()
        private val ultime = LinkedHashMap<String, Decisione>()

        /** Decisione appena presa per questo numero, da mostrare mentre squilla. */
        @Synchronized
        fun decisione(numero: String?): Decisione? = ultime[Numeri.chiave(numero) ?: ""]

        @Synchronized
        private fun ricorda(numero: String?, d: Decisione) {
            ultime[Numeri.chiave(numero) ?: ""] = d
            if (ultime.size > 20) ultime.remove(ultime.keys.first())
        }
    }

    override fun onScreenCall(chiamata: Call.Details) {
        // Sotto Android 10 non c'è il verso, e il sistema passa di qui solo le chiamate in arrivo.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && chiamata.callDirection != Call.Details.DIRECTION_INCOMING) {
            respondToCall(chiamata, CallResponse.Builder().build())
            return
        }
        val risposto = AtomicBoolean()
        fun rispondi(d: Decisione): Boolean {
            if (!risposto.compareAndSet(false, true)) return false
            respondToCall(chiamata, risposta(d.azione))
            return true
        }
        val principale = Handler(Looper.getMainLooper())
        val scadenza = Runnable { if (rispondi(Decisione.passa(Motivo.ERRORE))) Log.w(TAG, "controllo troppo lento: chiamata lasciata passare") }
        principale.postDelayed(scadenza, ATTESA_MS)
        try {
            esecutore.execute {
                val numero = numero(chiamata)
                val d = try {
                    Filtro.decidi(numero, Antispam.regole(this), Antispam.contesto(this))
                } catch (e: Throwable) {
                    Log.w(TAG, "controllo non riuscito: chiamata lasciata passare", e)
                    Decisione.passa(Motivo.ERRORE)
                }
                runCatching { ricorda(numero, d) }
                val applicata = runCatching { rispondi(d) }.getOrDefault(false)
                principale.removeCallbacks(scadenza)
                if (applicata && d.azione != Azione.CONSENTI) {
                    runCatching { RegistroBlocchi.aggiungi(this, numero, d) }
                    if (d.azione == Azione.RIFIUTA) runCatching { avvisa(numero, d) }
                }
            }
        } catch (e: Throwable) {
            Log.w(TAG, "controllo non avviato: chiamata lasciata passare", e)
            rispondi(Decisione.passa(Motivo.ERRORE))
        }
    }

    private fun numero(d: Call.Details): String? =
        d.handle?.takeIf { d.handlePresentation == TelecomManager.PRESENTATION_ALLOWED && it.scheme == "tel" }?.schemeSpecificPart

    private fun risposta(azione: Azione) = CallResponse.Builder().apply {
        when (azione) {
            // la chiamata rifiutata resta nel registro di Android: nulla sparisce di nascosto
            Azione.RIFIUTA -> { setDisallowCall(true); setRejectCall(true); setSkipNotification(true) }
            // sotto Android 10 non si può silenziare: la chiamata squilla, mai rifiutata al posto di silenziata
            Azione.SILENZIA -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) setSilenceCall(true)
            Azione.SEGNALA, Azione.CONSENTI -> Unit
        }
    }.build()

    private fun avvisa(numero: String?, d: Decisione) {
        val gestore = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) gestore.createNotificationChannel(NotificationChannel(CANALE, "Chiamate bloccate", NotificationManager.IMPORTANCE_LOW))
        val apri = PendingIntent.getActivity(this, 7, Intent(this, SpamActivity::class.java).putExtra(SpamActivity.REGISTRO, true),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        gestore.notify(700, NotificationCompat.Builder(this, CANALE).setSmallIcon(R.drawable.ic_phone_down_vector)
            .setContentTitle("Chiamata bloccata: ${numero ?: "numero nascosto"}")
            .setContentText(listOf(d.motivo.testo, d.dettaglio).filter { it.isNotBlank() }.joinToString(" · "))
            .setContentIntent(apri).setAutoCancel(true).build())
    }
}
