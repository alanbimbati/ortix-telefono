package it.ortix.telefono.antispam

import android.content.Context
import it.ortix.telefono.nucleo.Azione
import org.fossify.commons.extensions.isDefaultDialer
import org.fossify.commons.models.contacts.Contact

// Un contatto si blocca solo così, con una scelta esplicita: le regole generali non lo toccano mai.
fun Context.isContactBlocked(contact: Contact, callback: (Boolean) -> Unit) =
    callback(contact.phoneNumbers.isNotEmpty() && contact.phoneNumbers.all { Antispam.bloccato(this, it.value) })

fun Context.blockContact(contact: Contact): Boolean = contact.phoneNumbers.isNotEmpty() && isDefaultDialer() &&
    contact.phoneNumbers.map { Antispam.blocca(this, it.value, Azione.RIFIUTA, contact.getNameToDisplay(), ancheInRubrica = true) }.any { it }

fun Context.unblockContact(contact: Contact): Boolean {
    contact.phoneNumbers.forEach { Antispam.sblocca(this, it.value) }
    return true
}
