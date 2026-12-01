// SPDX-License-Identifier: GPL-3.0-or-later
package ar.com.tpp.phone.ui.signup

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import ar.com.tpp.phone.account.ProvCredentials
import ar.com.tpp.phone.account.TppAccount
import ar.com.tpp.phone.account.provCredentials
import ar.com.tpp.phone.logic.HolderField
import ar.com.tpp.phone.logic.HolderForm
import ar.com.tpp.phone.logic.RequestGate
import ar.com.tpp.phone.logic.errors
import ar.com.tpp.phone.logic.holderFormFromMap
import ar.com.tpp.phone.logic.toMap
import ar.com.tpp.phone.prov.ActivationResult
import ar.com.tpp.phone.prov.Consent
import ar.com.tpp.phone.prov.HolderSaveResult
import ar.com.tpp.phone.prov.InstallId
import ar.com.tpp.phone.prov.ProvClient
import ar.com.tpp.phone.work.ReRegisterWorker
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.linphone.BuildConfig
import org.linphone.LinphoneApplication.Companion.coreContext
import org.linphone.R
import org.linphone.core.Core

/**
 * Runs a signup screen's request outside its view, so a fold, rotation or tap during the
 * request can't drop prov's answer: an activated line is applied here, before the screen sees it.
 *
 * Shared by all signup screens (activityViewModels): it carries "Tus datos" and the accepted terms
 * version to the screen that activates. Those live in [state] so they survive Android closing the app
 * while the relative is in WhatsApp; nothing else of them is written on the phone.
 */
class SignupViewModel(application: Application, private val state: SavedStateHandle) : AndroidViewModel(application) {
    companion object {
        private const val KEY_FORM = "holderForm"
        private const val KEY_TERMS_VERSION = "termsVersion"
        private const val KEY_ACCEPTED = "accepted"
        private const val KEY_INVALID = "invalidFields"
    }

    private val gate = RequestGate()

    val client = ProvClient(application.getString(R.string.tpp_prov_url))
    val installId: String get() = InstallId.get(getApplication())

    val busy = MutableLiveData(false)

    /** The number a code was last requested for (survives a rotation with the request). */
    var sentTo: String? = null

    /** The current WhatsApp verification; a resend replaces it. */
    var verificationId: String? = null

    /** When the help wait screen started asking prov (survives a rotation). */
    var helpWaitStartedAtMs = 0L

    /** WhatsApp was already opened with the help key (only once, not again after a rotation). */
    var helpChatOpened = false

    /** "Tus datos" as typed so far; null until the screen first opens. */
    var form: HolderForm?
        get() = state.get<HashMap<String, String?>>(KEY_FORM)?.let(::holderFormFromMap)
        set(value) = state.set(KEY_FORM, value?.let { HashMap(it.toMap()) })

    /** Current version of the legal texts, from prov; null while unknown (nothing can be accepted). */
    var termsVersion: String?
        get() = state.get<String>(KEY_TERMS_VERSION)
        set(value) = state.set(KEY_TERMS_VERSION, value)

    /** The terms checkbox, for [termsVersion]. */
    var accepted: Boolean
        get() = state.get<Boolean>(KEY_ACCEPTED) ?: false
        set(value) = state.set(KEY_ACCEPTED, value)

    /** Fields prov rejected (422), shown as errors on "Tus datos" until edited. */
    var invalidFields: Set<HolderField>
        get() = state.get<ArrayList<String>>(KEY_INVALID).orEmpty()
            .mapNotNull { n -> HolderField.values().firstOrNull { it.name == n } }.toSet()
        set(value) = state.set(KEY_INVALID, ArrayList(value.map { it.name }))

    /** What an activation sends; null if the form is incomplete or the terms are not accepted. */
    fun consent(): Consent? {
        val f = form?.takeIf { it.errors().isEmpty() } ?: return null
        val version = termsVersion?.takeIf { accepted && it.isNotEmpty() } ?: return null
        return Consent(f, version, BuildConfig.VERSION_NAME)
    }

    /** Forgets the holder data and the acceptance: on activation and when leaving the signup. */
    fun clearHolder() {
        for (key in listOf(KEY_FORM, KEY_TERMS_VERSION, KEY_ACCEPTED, KEY_INVALID)) state.remove<Any>(key)
    }

    /** One-time result for the screen: a StartResult or an ActivationResult. Set back to null once handled. */
    val result = MutableLiveData<Any?>()

    /** Holds the gate (e.g. while a confirmation dialog is open); false if a request is already running. */
    fun begin(): Boolean {
        if (!gate.tryStart()) return false
        busy.value = true
        return true
    }

    fun cancel() {
        gate.finish()
        busy.value = false
    }

    /** Runs [request] after a successful [begin]. */
    fun launch(request: (ProvClient) -> Any) {
        viewModelScope.launch {
            var answer = withContext(Dispatchers.IO) { request(client) }
            if (answer is ActivationResult.Activated) {
                if (applyLine(answer)) clearHolder() else answer = ActivationResult.Failed
            }
            gate.finish()
            busy.value = false
            result.value = answer
        }
    }

    /**
     * "Tus datos" or the new terms for the active line, after a successful
     * [begin]: runs [request] with the line's credentials and answers a [LineSaveAnswer] in [result].
     * Nothing here touches the account: the line keeps working whatever prov answers.
     */
    fun launchForLine(request: (ProvClient, ProvCredentials) -> HolderSaveResult) {
        viewModelScope.launch {
            val credentials = onCore { provCredentials(it) }
            val answer = credentials?.let { c -> withContext(Dispatchers.IO) { request(client, c) } } ?: HolderSaveResult.Failed
            val offline = answer == HolderSaveResult.Failed && onCore { it.isNetworkReachable } != true
            gate.finish()
            busy.value = false
            result.value = LineSaveAnswer(answer, offline)
        }
    }

    /** Runs [block] on the core thread; null if it throws or the core does not answer in 5 s. */
    private suspend fun <T> onCore(block: (Core) -> T): T? {
        val answer = CompletableDeferred<T?>()
        coreContext.postOnCoreThread { core ->
            answer.complete(
                try {
                    block(core)
                } catch (e: Exception) {
                    null
                }
            )
        }
        return withTimeoutOrNull(5_000L) { answer.await() }
    }

    private suspend fun applyLine(activated: ActivationResult.Activated): Boolean = suspendCoroutine { cont ->
        coreContext.postOnCoreThread { core ->
            val ok = TppAccount.applyLine(core, activated.config)
            if (ok) ReRegisterWorker.schedule(getApplication())
            cont.resume(ok)
        }
    }
}

/** What [SignupViewModel.launchForLine] answers; [offline] only matters for a failure. */
data class LineSaveAnswer(val result: HolderSaveResult, val offline: Boolean)
