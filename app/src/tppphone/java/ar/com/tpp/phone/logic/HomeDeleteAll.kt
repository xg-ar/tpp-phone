// SPDX-License-Identifier: GPL-3.0-or-later
package ar.com.tpp.phone.logic

import ar.com.tpp.phone.prov.VoiceMessage

/** What to tell the relative after "Borrar todo". */
enum class DeleteAllNotice { NONE, OFFLINE, FAILED }

/**
 * What the list looks like after "Borrar todo": it only empties when prov confirmed.
 * Returns the new list and the notice: "Sin conexión" without internet, a retry hint when prov said no.
 */
fun afterDeleteAll(ok: Boolean, online: Boolean, current: List<VoiceMessage>): Pair<List<VoiceMessage>, DeleteAllNotice> =
    when {
        ok -> emptyList<VoiceMessage>() to DeleteAllNotice.NONE
        online -> current to DeleteAllNotice.FAILED
        else -> current to DeleteAllNotice.OFFLINE
    }
