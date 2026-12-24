package it.ortix.telefono.ui

import android.app.Activity
import android.widget.EditText
import com.google.android.material.dialog.MaterialAlertDialogBuilder

object RisposteSms {
    private val pronte = arrayOf(
        "Non posso rispondere, ti richiamo più tardi.", "Sono in riunione. È urgente?", "Sto arrivando.", "Scrivimi un messaggio, per favore.",
    )

    /** Android rifiuta la chiamata e invia l'SMS: può avere il costo previsto dall'operatore. */
    fun scegli(activity: Activity, invia: (String) -> Unit) {
        MaterialAlertDialogBuilder(activity).setTitle("Rifiuta e rispondi con un SMS")
            .setItems(pronte + "Scrivi un messaggio…") { _, i -> if (i < pronte.size) invia(pronte[i]) else scrivi(activity, invia) }.show()
    }

    private fun scrivi(activity: Activity, invia: (String) -> Unit) {
        val testo = EditText(activity).apply { hint = "Messaggio" }
        MaterialAlertDialogBuilder(activity).setTitle("Messaggio").setView(testo)
            .setPositiveButton("Rifiuta e invia") { _, _ -> testo.text.toString().trim().takeIf { it.isNotEmpty() }?.let(invia) }
            .setNegativeButton("Annulla", null).show()
    }
}
