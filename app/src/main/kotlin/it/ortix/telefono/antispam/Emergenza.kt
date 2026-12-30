package it.ortix.telefono.antispam

import android.os.Build
import android.telephony.PhoneNumberUtils
import android.content.Context
import android.telephony.TelephonyManager
import it.ortix.telefono.nucleo.Numeri

object Emergenza {
    private const val ULTIMA = "ultima-emergenza"
    private const val FINESTRA = 60 * 60_000L

    /** L'elenco di Android dipende da SIM e rete; quello fisso vale anche se Android non risponde. */
    fun numero(contesto: Context, numero: String?): Boolean {
        if (numero.isNullOrBlank()) return false
        if (Numeri.emergenza(numero)) return true
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) contesto.getSystemService(TelephonyManager::class.java).isEmergencyNumber(Numeri.pulisci(numero))
            else @Suppress("DEPRECATION") PhoneNumberUtils.isEmergencyNumber(Numeri.pulisci(numero))
        }.getOrDefault(false)
    }

    fun segna(contesto: Context) = Antispam.prefs(contesto).edit().putLong(ULTIMA, System.currentTimeMillis()).apply()

    /** Dopo aver chiamato i soccorsi possono richiamare da qualunque numero: per un'ora non si blocca nulla. */
    fun recente(contesto: Context): Boolean {
        val quando = Antispam.prefs(contesto).getLong(ULTIMA, 0)
        // se l'orologio è tornato indietro nel dubbio si lascia passare
        return quando != 0L && System.currentTimeMillis() - quando < FINESTRA
    }
}
