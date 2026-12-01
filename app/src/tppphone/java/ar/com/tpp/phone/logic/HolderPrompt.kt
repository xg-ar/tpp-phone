// SPDX-License-Identifier: GPL-3.0-or-later
package ar.com.tpp.phone.logic

import ar.com.tpp.phone.prov.LineState
import ar.com.tpp.phone.prov.LineStatus

/** What an active line is asked for when the app opens. */
enum class HolderPrompt { NONE, HOLDER, TERMS }

/**
 * "Tus datos" when the holder data is missing, even if the terms are old too (that screen carries the
 * terms box); "Actualizamos los términos" when only the terms are old. Nothing for a line that is not
 * this phone's active one, or once already shown in this process. Never blocks the line.
 */
fun holderPrompt(state: LineState, alreadyShownThisProcess: Boolean): HolderPrompt = when {
    alreadyShownThisProcess || state.status != LineStatus.ACTIVE -> HolderPrompt.NONE
    !state.flags.holderComplete -> HolderPrompt.HOLDER
    !state.flags.termsAccepted -> HolderPrompt.TERMS
    else -> HolderPrompt.NONE
}
