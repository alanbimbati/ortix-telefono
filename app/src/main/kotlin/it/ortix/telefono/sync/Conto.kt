package it.ortix.telefono.sync

import android.accounts.*
import android.app.Service
import android.content.*
import android.os.Bundle
import android.os.IBinder
import android.provider.ContactsContract
import org.fossify.phone.R

/**
 * Account locale "Ortix": non ha password né server. Serve perché Android segni le cancellazioni invece di eseguirle
 * subito e perché le altre app vedano i contatti nella rubrica di sistema.
 */
object Conto {
    const val NOME = "Ortix"
    fun tipo(c: Context): String = c.getString(R.string.tipo_conto)
    fun conto(c: Context) = Account(NOME, tipo(c))
    fun esiste(c: Context) = AccountManager.get(c).getAccountsByType(tipo(c)).isNotEmpty()

    fun crea(c: Context) {
        if (!esiste(c)) AccountManager.get(c).addAccountExplicitly(conto(c), null, null)
        ContentResolver.setIsSyncable(conto(c), ContactsContract.AUTHORITY, 1)
        ContentResolver.setSyncAutomatically(conto(c), ContactsContract.AUTHORITY, true)
        c.contentResolver.insert(
            RubricaAndroid.comeSync(c, ContactsContract.Settings.CONTENT_URI),
            ContentValues().apply {
                put(ContactsContract.Settings.ACCOUNT_NAME, NOME); put(ContactsContract.Settings.ACCOUNT_TYPE, tipo(c))
                put(ContactsContract.Settings.UNGROUPED_VISIBLE, 1)
            },
        )
    }
}

class ServizioConto : Service() {
    override fun onBind(intent: Intent?): IBinder = object : AbstractAccountAuthenticator(this) {
        override fun editProperties(r: AccountAuthenticatorResponse?, t: String?): Bundle? = null
        override fun addAccount(r: AccountAuthenticatorResponse?, t: String?, a: String?, f: Array<out String>?, o: Bundle?): Bundle? {
            Conto.crea(this@ServizioConto)
            return Bundle().apply { putString(AccountManager.KEY_ACCOUNT_NAME, Conto.NOME); putString(AccountManager.KEY_ACCOUNT_TYPE, Conto.tipo(this@ServizioConto)) }
        }
        override fun confirmCredentials(r: AccountAuthenticatorResponse?, a: Account?, o: Bundle?): Bundle? = null
        override fun getAuthToken(r: AccountAuthenticatorResponse?, a: Account?, t: String?, o: Bundle?): Bundle? = null
        override fun getAuthTokenLabel(t: String?): String? = null
        override fun updateCredentials(r: AccountAuthenticatorResponse?, a: Account?, t: String?, o: Bundle?): Bundle? = null
        override fun hasFeatures(r: AccountAuthenticatorResponse?, a: Account?, f: Array<out String>?) = Bundle().apply { putBoolean(AccountManager.KEY_BOOLEAN_RESULT, false) }
    }.iBinder
}

class ServizioSync : Service() {
    override fun onBind(intent: Intent?): IBinder = object : AbstractThreadedSyncAdapter(this, true) {
        override fun onPerformSync(a: Account?, e: Bundle?, autorita: String?, p: ContentProviderClient?, r: SyncResult?) {
            runCatching { Sincronia.esegui(this@ServizioSync) }
        }
    }.syncAdapterBinder
}
