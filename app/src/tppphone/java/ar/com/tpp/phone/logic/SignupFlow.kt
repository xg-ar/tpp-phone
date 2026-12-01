// SPDX-License-Identifier: GPL-3.0-or-later
package ar.com.tpp.phone.logic

import ar.com.tpp.phone.prov.ActivationResult
import ar.com.tpp.phone.prov.StartResult

/** One signup request at a time: a double tap must not send two codes (or burn one). */
class RequestGate {
    private var busy = false

    @Synchronized
    fun tryStart(): Boolean {
        if (busy) return false
        busy = true
        return true
    }

    @Synchronized
    fun finish() {
        busy = false
    }
}

/** The WhatsApp help button shows whenever the relative can't fix the problem by retyping. */
fun offersHelp(result: StartResult): Boolean = result is StartResult.Failed || result is StartResult.RateLimited

fun offersHelp(result: ActivationResult): Boolean = when (result) {
    is ActivationResult.Activated, is ActivationResult.WrongCode, ActivationResult.InvalidNumber -> false
    else -> true
}

/**
 * "Enviar código" and "Pedir ayuda por WhatsApp" need a valid number, the terms box checked and
 * the terms version from prov: without the version nothing can be accepted.
 */
fun canSendCode(numberValid: Boolean, accepted: Boolean, termsVersion: String?): Boolean =
    numberValid && accepted && !termsVersion.isNullOrEmpty()

private val SERVER_FIELDS = mapOf(
    "nombre" to HolderField.NOMBRE,
    "apellido" to HolderField.APELLIDO,
    "doc_tipo" to HolderField.DOC_NUMERO,
    "doc_numero" to HolderField.DOC_NUMERO,
    "doc_pais" to HolderField.DOC_PAIS,
    "calle" to HolderField.CALLE,
    "piso" to HolderField.PISO,
    "localidad" to HolderField.LOCALIDAD,
    "provincia" to HolderField.PROVINCIA,
    "pais" to HolderField.PAIS,
    "cp" to HolderField.CP
)

/** prov's 422 names fields by their plain JSON key ("doc_numero"); other names are dropped. */
fun holderFieldsFromServer(names: List<String>): Set<HolderField> = names.mapNotNull { SERVER_FIELDS[it] }.toSet()

/** Where a 422 datos_invalidos can be fixed. */
enum class ConsentTarget { HOLDER, NUMBER }

/**
 * Any holder field, or the whole "titular" (or "body") object, goes back to "Tus datos"; a problem only
 * with "aceptacion" goes back to the number, to load the version again and tick the box anew.
 */
fun consentProblemTarget(fields: List<String>): ConsentTarget =
    if (fields.any {
        it in SERVER_FIELDS || it == "titular" || it == "body"
    }
    ) {
        ConsentTarget.HOLDER
    } else {
        ConsentTarget.NUMBER
    }
