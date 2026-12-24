package it.ortix.telefono.antispam

import android.content.Context
import it.ortix.telefono.nucleo.Azione
import it.ortix.telefono.nucleo.Decisione
import kotlinx.serialization.json.*
import java.io.File

data class Fermata(val quando: Long, val numero: String?, val azione: Azione, val motivo: String, val dettaglio: String)

/** Chiamate segnalate, silenziate o rifiutate, con il motivo. Resta su questo telefono. */
object RegistroBlocchi {
    private const val MASSIMO = 500
    private fun file(c: Context) = File(c.filesDir, "antispam/registro.jsonl").apply { parentFile!!.mkdirs() }

    @Synchronized
    fun aggiungi(c: Context, numero: String?, d: Decisione) {
        val f = file(c)
        val riga = buildJsonObject {
            put("quando", System.currentTimeMillis()); put("numero", numero); put("azione", d.azione.codice)
            put("motivo", d.motivo.testo); put("dettaglio", d.dettaglio)
        }.toString()
        val righe = if (f.exists()) f.readLines() else emptyList()
        if (righe.size >= MASSIMO) f.writeText((righe.takeLast(MASSIMO - 1) + riga).joinToString("\n") + "\n") else f.appendText(riga + "\n")
    }

    @Synchronized
    fun tutte(c: Context): List<Fermata> = file(c).takeIf { it.exists() }?.readLines().orEmpty().mapNotNull { r ->
        runCatching {
            val o = Json.parseToJsonElement(r).jsonObject
            fun s(k: String) = o[k]?.jsonPrimitive?.contentOrNull
            Fermata(o.getValue("quando").jsonPrimitive.long, s("numero"), Azione.da(s("azione")), s("motivo").orEmpty(), s("dettaglio").orEmpty())
        }.getOrNull()
    }.asReversed()

    @Synchronized
    fun svuota(c: Context) { file(c).delete() }
}
