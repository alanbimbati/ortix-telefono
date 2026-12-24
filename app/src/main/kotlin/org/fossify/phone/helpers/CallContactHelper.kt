package org.fossify.phone.helpers

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract.PhoneLookup
import android.telecom.Call
import org.fossify.commons.extensions.formatPhoneNumber
import org.fossify.commons.extensions.getPhoneNumberTypeText
import org.fossify.commons.helpers.ContactsHelper
import org.fossify.commons.helpers.ensureBackgroundThread
import org.fossify.phone.R
import org.fossify.phone.extensions.config
import org.fossify.phone.extensions.isConference
import org.fossify.phone.models.CallContact
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Ortix: chi chiama si cerca con una domanda mirata al sistema, e solo se non basta leggendo tutta la rubrica.
 * Se la rubrica tarda o dà errore, [callback] riceve subito il numero (e poi il nome, se arriva):
 * una chiamata non deve mai restare senza schermata o con il nome di quella precedente.
 */
fun getCallContact(context: Context, call: Call?, callback: (CallContact) -> Unit) {
    if (call.isConference()) {
        callback(CallContact(context.getString(R.string.conference), "", "", ""))
        return
    }

    val number = numeroDi(call)
    if (number == null) {
        ensureBackgroundThread { callback(CallContact("", "", "", "")) }
        return
    }

    val soloNumero = soloNumero(context, number)
    ensureBackgroundThread {
        val trovato = cercaVeloce(context, number, soloNumero.number)
        if (trovato != null) {
            callback(trovato)
            return@ensureBackgroundThread
        }

        val finito = AtomicBoolean(false)
        Handler(Looper.getMainLooper()).postDelayed({
            if (!finito.get()) ensureBackgroundThread { if (!finito.get()) callback(soloNumero) }
        }, ATTESA_RUBRICA_MS)

        try {
            cercaInTuttaLaRubrica(context, number, soloNumero) {
                finito.set(true)
                callback(it)
            }
        } catch (e: Exception) {
            finito.set(true)
            callback(soloNumero)
        }
    }
}

private const val ATTESA_RUBRICA_MS = 1000L

fun numeroDi(call: Call?): String? = try {
    call?.details?.handle?.toString()?.let(Uri::decode)?.takeIf { it.startsWith("tel:") }?.substringAfter("tel:")?.ifEmpty { null }
} catch (e: NullPointerException) {
    null
}

fun soloNumero(context: Context, number: String): CallContact {
    val scritto = if (context.config.formatPhoneNumbers) number.formatPhoneNumber() else number
    return CallContact(scritto, "", scritto, "")
}

private fun cercaVeloce(context: Context, number: String, scritto: String): CallContact? = try {
    val uri = Uri.withAppendedPath(PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number))
    val nome = if (context.config.startNameWithSurname) PhoneLookup.DISPLAY_NAME_ALTERNATIVE else PhoneLookup.DISPLAY_NAME
    context.contentResolver.query(uri, arrayOf(nome, PhoneLookup.PHOTO_URI, PhoneLookup.TYPE, PhoneLookup.LABEL), null, null, null)?.use {
        if (it.moveToFirst() && !it.getString(0).isNullOrBlank()) {
            CallContact(it.getString(0), it.getString(1).orEmpty(), scritto, context.getPhoneNumberTypeText(it.getInt(2), it.getString(3).orEmpty()))
        } else {
            null
        }
    }
} catch (e: Exception) {
    null
}

private fun cercaInTuttaLaRubrica(context: Context, number: String, soloNumero: CallContact, callback: (CallContact) -> Unit) {
    ContactsHelper(context).getContacts(getAll = true, showOnlyContactsWithNumbers = true) { contacts ->
        val contact = contacts.firstOrNull { it.doesHavePhoneNumber(number) }
        if (contact == null) {
            callback(soloNumero)
            return@getContacts
        }
        val specifico = contact.phoneNumbers.firstOrNull { it.value == number }
        callback(
            CallContact(
                name = contact.getNameToDisplay(),
                photoUri = contact.photoUri,
                number = soloNumero.number,
                numberLabel = specifico?.let { context.getPhoneNumberTypeText(it.type, it.label) }.orEmpty()
            )
        )
    }
}
