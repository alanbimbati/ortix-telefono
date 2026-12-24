package it.ortix.telefono

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.telecom.TelecomManager
import it.ortix.telefono.antispam.Emergenza

object Uscita {
    /** Chiamata di emergenza: niente conferme, scelta SIM o blocchi. Se Android la rifiuta si apre il tastierino di sistema. */
    @SuppressLint("MissingPermission")
    fun emergenza(c: Context, numero: String): Boolean {
        if (!Emergenza.numero(c, numero)) return false
        runCatching { Emergenza.segna(c) }
        val uri = Uri.fromParts("tel", numero, null)
        try {
            c.getSystemService(TelecomManager::class.java).placeCall(uri, null)
        } catch (_: Exception) {
            for (azione in listOf("com.android.phone.EmergencyDialer.DIAL", Intent.ACTION_DIAL)) {
                if (runCatching { c.startActivity(Intent(azione, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) break
            }
        }
        return true
    }

    @SuppressLint("MissingPermission")
    fun segreteria(c: Context): Boolean {
        val telecom = c.getSystemService(TelecomManager::class.java)
        val pronta = runCatching { telecom.getVoiceMailNumber(telecom.getDefaultOutgoingPhoneAccount("tel")) }.getOrNull()
        if (pronta.isNullOrEmpty()) return false
        return runCatching { telecom.placeCall(Uri.fromParts("voicemail", "", null), null) }.isSuccess
    }
}
