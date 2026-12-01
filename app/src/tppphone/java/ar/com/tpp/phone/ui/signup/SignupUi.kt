// SPDX-License-Identifier: GPL-3.0-or-later
package ar.com.tpp.phone.ui.signup

import android.content.ActivityNotFoundException
import android.content.Intent
import android.view.View
import android.widget.EditText
import androidx.core.net.toUri
import androidx.core.os.bundleOf
import androidx.lifecycle.lifecycleScope
import androidx.fragment.app.Fragment
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.navigation.fragment.findNavController
import ar.com.tpp.phone.logic.extractCode
import ar.com.tpp.phone.logic.ConsentTarget
import ar.com.tpp.phone.logic.consentProblemTarget
import ar.com.tpp.phone.logic.errors
import ar.com.tpp.phone.logic.helpUrl
import ar.com.tpp.phone.logic.holderFieldsFromServer
import ar.com.tpp.phone.prov.ActivationResult
import ar.com.tpp.phone.prov.HelpKeyResult
import ar.com.tpp.phone.prov.InstallId
import ar.com.tpp.phone.prov.ProvClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.linphone.R
import org.linphone.core.tools.Log

// Navigation arguments shared by the signup screens.
const val ARG_E164 = "e164"
const val ARG_PREFILL_E164 = "prefillE164"
const val ARG_VERIFICATION_ID = "verificationId"
const val ARG_RESEND_AFTER = "resendAfterSec"
const val ARG_HELP_KEY = "helpKey"

/**
 * Opens the WhatsApp chat with "TPP Phone" and the help key, if any. With a key the bot links it
 * to the chat's number and this phone activates by itself; without one the bot asks the relative
 * to start from the app.
 */
fun Fragment.openHelpChat(key: String? = null) {
    try {
        startActivity(Intent(Intent.ACTION_VIEW, helpUrl(getString(R.string.tpp_whatsapp_help_url), key).toUri()))
    } catch (e: ActivityNotFoundException) {
        Log.e("[TPP Signup] No app can open the WhatsApp link: $e")
    }
}

/**
 * "Activar por WhatsApp": asks prov for a help key and goes to the waiting
 * screen, which opens WhatsApp. If prov can't be reached, opens the chat without a key.
 */
fun Fragment.askForHelp(button: View, from: Int, toWait: Int) {
    button.setUsable(false)
    val client = ProvClient(getString(R.string.tpp_prov_url))
    val installId = InstallId.get(requireContext().applicationContext)
    viewLifecycleOwner.lifecycleScope.launch {
        val result = withContext(Dispatchers.IO) { client.newHelpKey(installId) }
        button.setUsable(true)
        if (result is HelpKeyResult.Created) {
            navigateFrom(from, toWait, bundleOf(ARG_HELP_KEY to result.key))
        } else {
            openHelpChat()
        }
    }
}

/** A text button that looks off while it can't be used. */
fun View.setUsable(usable: Boolean) {
    isEnabled = usable
    alpha = if (usable) 1f else 0.4f
}

/** Navigates only if this fragment is still the current screen (a late result must not crash). */
fun Fragment.navigateFrom(destination: Int, action: Int, args: android.os.Bundle? = null) {
    val nav = findNavController()
    if (nav.currentDestination?.id == destination) nav.navigate(action, args)
}

/**
 * Back (system and the given buttons) does nothing while a request runs: leaving would drop
 * prov's answer. Call from onCreateView.
 */
fun Fragment.blockBackWhileBusy(vm: SignupViewModel, vararg backButtons: View) {
    val callback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {}
    }
    requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, callback)
    vm.busy.observe(viewLifecycleOwner) { callback.isEnabled = it }
    for (button in backButtons) {
        button.setOnClickListener { if (vm.busy.value != true) findNavController().popBackStack() }
    }
}

/**
 * Keeps a code field to its digits, so a pasted "3402 7880" (or the whole WhatsApp message)
 * becomes "34027880". Returns true if it rewrote the text: the watcher then runs again.
 */
fun EditText.normalizeCode(length: Int): Boolean {
    val raw = text.toString()
    val code = extractCode(raw, length) ?: raw.filter { it.isDigit() }.take(length)
    if (code == raw) return false
    setText(code)
    setSelection(code.length)
    return true
}

/** Back to "Tus datos", which keeps what was typed (it is always under the number in the stack). */
fun Fragment.backToHolder() {
    findNavController().popBackStack(R.id.holderFragment, false)
}

/** Back to the number screen, where the terms box is (it is always in the stack under the code screens). */
fun Fragment.backToNumber() {
    findNavController().popBackStack(R.id.numberFragment, false)
}

/** No consent to send: fix the form if it is wrong, else the terms box on the number screen. */
fun Fragment.backToFixConsent(vm: SignupViewModel) {
    if (vm.form?.errors()?.isEmpty() == true) backToNumber() else backToHolder()
}

/**
 * Answers about the holder data or the terms: bad fields go back to "Tus datos"
 * with them marked, a new terms version back to the number with the box unticked, and an app too old
 * for prov asks for the update. Returns false for any other result.
 */
fun Fragment.handleConsentProblem(vm: SignupViewModel, result: ActivationResult): Boolean {
    when (result) {
        is ActivationResult.InvalidData -> when (consentProblemTarget(result.fields)) {
            ConsentTarget.HOLDER -> {
                vm.invalidFields = holderFieldsFromServer(result.fields)
                backToHolder()
            }
            ConsentTarget.NUMBER -> {
                // Only the acceptance was rejected: load the version again and ask for a new tick.
                vm.termsVersion = null
                vm.accepted = false
                backToNumber()
            }
        }
        is ActivationResult.TermsOutdated -> {
            vm.termsVersion = result.version.ifEmpty { null }
            vm.accepted = false
            backToNumber()
        }
        ActivationResult.UpdateRequired -> showUpdateRequired()
        else -> return false
    }
    return true
}

/** 426 from prov: this version can't activate any more. */
fun Fragment.showUpdateRequired() {
    AlertDialog.Builder(requireContext())
        .setMessage(R.string.tpp_update_required)
        .setPositiveButton(R.string.tpp_update_open) { _, _ -> openPlayStore() }
        .setNegativeButton(R.string.tpp_cancel, null)
        .show()
}

private fun Fragment.openPlayStore() {
    val pkg = requireContext().packageName
    try {
        startActivity(Intent(Intent.ACTION_VIEW, "market://details?id=$pkg".toUri()))
    } catch (e: ActivityNotFoundException) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, "https://play.google.com/store/apps/details?id=$pkg".toUri()))
        } catch (e: ActivityNotFoundException) {
            Log.e("[TPP Signup] No app can open Google Play: $e")
        }
    }
}
