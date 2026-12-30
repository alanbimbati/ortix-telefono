package it.ortix.telefono.nucleo

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object Registrazione {
    /** «2026-12-29 20-15-03 +390000000001.m4a»: in ordine di data e senza caratteri che una cartella rifiuta. */
    fun nome(quando: Long, numero: String?, fuso: TimeZone = TimeZone.getDefault()): String {
        val data = SimpleDateFormat("yyyy-MM-dd HH-mm-ss", Locale.ROOT).apply { timeZone = fuso }.format(Date(quando))
        val n = numero.orEmpty().filter { it.isDigit() || it == '+' }.take(20).ifEmpty { "nascosto" }
        return "$data $n.m4a"
    }
}
