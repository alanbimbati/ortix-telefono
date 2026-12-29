package org.fossify.commons.helpers

/** Regole del tema comune Ortix. */
object OrtixTema {
    /** Vale solo se l'utente non ha mai salvato il tema: chi ha già colori suoi li conserva. */
    fun predefinitoDiSistema(testo: Boolean, sfondo: Boolean, principale: Boolean) = !testo && !sfondo && !principale
}
