// SPDX-License-Identifier: GPL-3.0-or-later
package ar.com.tpp.phone.ui.signup

import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import ar.com.tpp.phone.logic.ConsentTarget
import ar.com.tpp.phone.logic.consentProblemTarget
import ar.com.tpp.phone.prov.HolderSaveResult
import org.linphone.R

/**
 * Screens shown to an active line from home: "Tus datos" in update mode and
 * "Actualizamos los términos". They never touch the account: calls, push and voice messages keep
 * working whatever happens here, and "Más tarde" just goes back.
 */

/** HolderFragment argument: true when an active line completes its data from home. */
const val ARG_UPDATE = "update"

/** Back to home, the screen under every update screen. */
fun Fragment.backToHome() {
    findNavController().popBackStack(R.id.homeFragment, false)
}

/**
 * The common part of a [LineSaveAnswer]: saved → back home; a terms problem → [terms] unticks and
 * reloads; no answer → a toast, staying on the screen. Holder field errors go to [onFields].
 */
fun Fragment.handleLineSave(vm: SignupViewModel, answer: LineSaveAnswer, terms: TermsBox, onFields: (List<String>) -> Unit) {
    when (val r = answer.result) {
        HolderSaveResult.Ok -> {
            vm.clearHolder()
            Toast.makeText(requireContext(), R.string.tpp_update_saved, Toast.LENGTH_SHORT).show()
            backToHome()
        }
        is HolderSaveResult.TermsOutdated -> terms.refused(r.version)
        is HolderSaveResult.InvalidData -> when (consentProblemTarget(r.fields)) {
            ConsentTarget.HOLDER -> onFields(r.fields)
            // Only the acceptance was rejected: load the version again and ask for a new tick.
            ConsentTarget.NUMBER -> terms.refused(null)
        }
        HolderSaveResult.Failed -> {
            val text = if (answer.offline) R.string.tpp_voice_offline else R.string.tpp_signup_error_network
            Toast.makeText(requireContext(), text, Toast.LENGTH_SHORT).show()
        }
    }
}
