// SPDX-License-Identifier: GPL-3.0-or-later
package ar.com.tpp.phone.logic

import java.text.Normalizer
import org.json.JSONObject

enum class DocType { DNI, OTRO }

enum class HolderField { NOMBRE, APELLIDO, DOC_NUMERO, DOC_PAIS, CALLE, PISO, LOCALIDAD, PROVINCIA, PAIS, CP }

/** The 24 Argentine jurisdictions; same list as prov. */
val AR_PROVINCES: List<String> = listOf(
    "Ciudad Autónoma de Buenos Aires", "Buenos Aires", "Catamarca", "Chaco", "Chubut", "Córdoba",
    "Corrientes", "Entre Ríos", "Formosa", "Jujuy", "La Pampa", "La Rioja", "Mendoza", "Misiones",
    "Neuquén", "Río Negro", "Salta", "San Juan", "San Luis", "Santa Cruz", "Santa Fe",
    "Santiago del Estero", "Tierra del Fuego", "Tucumán"
)

/** Holder data typed by the family member. Same rules as prov. */
data class HolderForm(
    val nombre: String = "",
    val apellido: String = "",
    val docTipo: DocType = DocType.DNI,
    val docNumero: String = "",
    val docPais: String? = null,
    val calle: String = "",
    val piso: String = "",
    val localidad: String = "",
    val provincia: String = "",
    val pais: String = "AR",
    val cp: String = ""
)

/**
 * prov's `[^\W\d_]+(?:[ '’-][^\W\d_]+)*`: runs of letters joined by one space, apostrophe or hyphen.
 * Python's `[^\W\d_]` is a letter or a non-decimal number (Nl, No: "Ⅻ", "²"); never a mark.
 */
private val NAME = Regex("^[\\p{L}\\p{Nl}\\p{No}]+(?:[ '’\\-][\\p{L}\\p{Nl}\\p{No}]+)*$")
// ASCII digits only, like prov's [0-9] (ICU's \d on Android also takes other scripts' digits).
private val DNI = Regex("^[0-9]{7,8}$")
private val OTHER_DOC = Regex("^[A-Z0-9]{4,20}$")
private val COUNTRY = Regex("^[A-Z]{2}$")

/** prov drops dots, hyphens and whitespace from either document number. */
private fun HolderForm.cleanDoc(): String = docNumero.filterNot {
    it == '.' || it == '-' || it.isWhitespace()
}.uppercase()

/** Unicode category Cc (ESC, NUL, newline, tab...): prov rejects them in every free-text field. */
private fun hasControl(s: String) = s.codePoints().anyMatch { Character.getType(it) == Character.CONTROL.toInt() }

/** Length as Python counts it: code points, not UTF-16 units. */
private fun String.points() = codePointCount(0, length)

/** prov's `" ".join(v.split())`: whitespace runs become one space, none at the ends. */
private fun collapse(s: String): String = s.split(WHITESPACE).filter { it.isNotEmpty() }.joinToString(" ")

// No embedded (?U): Android's ICU regex may not take it. \p{Z} adds the non-ASCII spaces; Cc is rejected before.
private val WHITESPACE = Regex("[\\s\\p{Z}]+")

private fun HolderForm.cleanPais(): String = pais.trim().uppercase()

private fun HolderForm.effectiveDocPais(): String? =
    if (docTipo == DocType.OTRO) docPais?.trim()?.uppercase()?.ifEmpty { null } else null

private fun nfc(s: String) = Normalizer.normalize(s, Normalizer.Form.NFC)

/** Same text in composed form (NFC), as prov does: a keyboard may type "é" as "e" + accent. */
private fun HolderForm.composed(): HolderForm = copy(
    nombre = nfc(nombre), apellido = nfc(apellido), docNumero = nfc(docNumero), docPais = docPais?.let(::nfc),
    calle = nfc(calle), piso = nfc(piso), localidad = nfc(localidad), provincia = nfc(provincia),
    pais = nfc(pais), cp = nfc(cp)
)

fun HolderForm.errors(): Set<HolderField> = composed().composedErrors()

private fun HolderForm.composedErrors(): Set<HolderField> {
    val bad = mutableSetOf<HolderField>()

    fun name(s: String) = !hasControl(s) && collapse(s).let { it.points() in 1..60 && NAME.matches(it) }

    fun text(s: String, range: IntRange) = !hasControl(s) && s.trim().points() in range
    if (!name(nombre)) bad += HolderField.NOMBRE
    if (!name(apellido)) bad += HolderField.APELLIDO
    val doc = cleanDoc()
    val docOk = if (docTipo == DocType.DNI) DNI.matches(doc) else OTHER_DOC.matches(doc)
    if (!docOk) bad += HolderField.DOC_NUMERO
    if (docTipo == DocType.OTRO && effectiveDocPais()?.let { COUNTRY.matches(it) } != true) {
        bad += HolderField.DOC_PAIS
    }
    if (!text(calle, 3..100)) bad += HolderField.CALLE
    if (!text(piso, 0..20)) bad += HolderField.PISO
    if (!text(localidad, 2..60)) bad += HolderField.LOCALIDAD
    val provOk = if (cleanPais() == "AR") provincia.trim() in AR_PROVINCES else text(provincia, 2..60)
    if (!provOk) bad += HolderField.PROVINCIA
    if (!COUNTRY.matches(cleanPais())) bad += HolderField.PAIS
    if (!text(cp, 0..10)) bad += HolderField.CP
    return bad
}

fun HolderForm.toJson(): JSONObject = composed().composedJson()

private fun HolderForm.composedJson(): JSONObject = JSONObject().apply {
    put("nombre", collapse(nombre))
    put("apellido", collapse(apellido))
    put("doc_tipo", docTipo.name)
    put("doc_numero", cleanDoc())
    put("doc_pais", effectiveDocPais() ?: JSONObject.NULL)
    put("calle", calle.trim())
    put("piso", piso.trim().ifEmpty { null } ?: JSONObject.NULL)
    put("localidad", localidad.trim())
    put("provincia", provincia.trim())
    put("pais", cleanPais())
    put("cp", cp.trim().ifEmpty { null } ?: JSONObject.NULL)
}

fun HolderForm.toMap(): Map<String, String?> = mapOf(
    "nombre" to nombre, "apellido" to apellido, "docTipo" to docTipo.name,
    "docNumero" to docNumero, "docPais" to docPais, "calle" to calle, "piso" to piso,
    "localidad" to localidad, "provincia" to provincia, "pais" to pais, "cp" to cp
)

fun holderFormFromMap(m: Map<String, String?>): HolderForm {
    val d = HolderForm()
    return HolderForm(
        nombre = m["nombre"] ?: d.nombre,
        apellido = m["apellido"] ?: d.apellido,
        docTipo = m["docTipo"]?.let { t -> DocType.values().firstOrNull { it.name == t } } ?: d.docTipo,
        docNumero = m["docNumero"] ?: d.docNumero,
        docPais = m["docPais"],
        calle = m["calle"] ?: d.calle,
        piso = m["piso"] ?: d.piso,
        localidad = m["localidad"] ?: d.localidad,
        provincia = m["provincia"] ?: d.provincia,
        pais = m["pais"] ?: d.pais,
        cp = m["cp"] ?: d.cp
    )
}
