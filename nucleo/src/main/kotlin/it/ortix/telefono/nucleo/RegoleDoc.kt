package it.ortix.telefono.nucleo

import kotlinx.serialization.json.*

/** Regole antispam nello stesso documento unificabile dei contatti, scritto in JSON leggibile. */
object RegoleDoc {
    private val json = Json { prettyPrint = true }
    const val NASCOSTI = "impostazione:nascosti"
    const val ESTERI = "impostazione:esteri"
    const val SCONOSCIUTI = "impostazione:sconosciuti"
    const val LISTE = "impostazione:liste"
    fun numero(chiave: String) = "numero:$chiave"
    fun prefisso(chiave: String) = "prefisso:$chiave"
    fun eccezione(chiave: String) = "eccezione:$chiave"

    fun valore(r: Regola): String = buildJsonObject {
        put("azione", r.azione.codice)
        if (r.nota.isNotBlank()) put("nota", r.nota)
        if (r.ancheInRubrica) put("ancheInRubrica", true)
    }.toString()

    private fun regola(s: String): Regola? = runCatching {
        val o = Json.parseToJsonElement(s).jsonObject
        Regola(Azione.da(o["azione"]?.jsonPrimitive?.content), o["nota"]?.jsonPrimitive?.content.orEmpty(), o["ancheInRubrica"]?.jsonPrimitive?.booleanOrNull ?: false)
    }.getOrNull()

    /** Se due dispositivi hanno scelto azioni diverse vale la meno severa: nel dubbio il telefono squilla. */
    fun regole(doc: Doc): RegoleSpam {
        fun sotto(p: String) = doc.campi.filterKeys { it.startsWith(p) }.entries.mapNotNull { (k, v) ->
            v.values.mapNotNull(::regola).minByOrNull { it.azione }?.let { k.removePrefix(p) to it }
        }.toMap()
        fun impostazione(k: String, d: Azione) = doc.campi[k]?.values?.minOfOrNull { Azione.da(it) } ?: d
        val base = RegoleSpam()
        return RegoleSpam(
            sotto("numero:"), sotto("prefisso:"),
            doc.valori().filterKeys { it.startsWith("eccezione:") }.mapKeys { it.key.removePrefix("eccezione:") },
            impostazione(NASCOSTI, base.nascosti), impostazione(ESTERI, base.esteri),
            impostazione(SCONOSCIUTI, base.sconosciuti), impostazione(LISTE, base.liste),
        )
    }

    fun scrivi(doc: Doc): ByteArray = json.encodeToString(JsonObject.serializer(), buildJsonObject {
        put("formato", 1)
        putJsonObject("visti") { doc.visti.toSortedMap().forEach { (k, v) -> put(k, v) } }
        putJsonObject("campi") {
            doc.campi.toSortedMap().forEach { (k, versioni) ->
                putJsonObject(k) { versioni.toSortedMap().forEach { (p, v) -> put(p.toString(), v) } }
            }
        }
        put("fine", true)
    }).toByteArray()

    /** Null se il file è parziale o non valido. */
    fun leggi(byte: ByteArray): Doc? = runCatching {
        val o = Json.parseToJsonElement(byte.decodeToString()).jsonObject
        if (o["fine"]?.jsonPrimitive?.booleanOrNull != true) return null
        val visti = o.getValue("visti").jsonObject.mapValues { it.value.jsonPrimitive.long }
        val campi = o.getValue("campi").jsonObject.mapValues { (_, v) ->
            v.jsonObject.entries.associate { (p, s) -> Punto.da(p)!! to s.jsonPrimitive.content }
        }
        Doc(campi, visti)
    }.getOrNull()
}
