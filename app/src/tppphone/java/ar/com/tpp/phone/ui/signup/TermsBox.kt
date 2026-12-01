// SPDX-License-Identifier: GPL-3.0-or-later
package ar.com.tpp.phone.ui.signup

import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.method.LinkMovementMethod
import android.text.style.ClickableSpan
import android.text.style.URLSpan
import android.view.View
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.linphone.R
import org.linphone.databinding.TppTermsBoxBinding

/**
 * The D46 terms box (tpp_terms_box.xml): its two links open the same terms and privacy screens as
 * "Acerca de", the tick lives in [vm] for the version it loads from prov, and without that version the
 * box stays off with a retry. Shared by the number screen and the update screens.
 * Build it in onCreateView; [onChange] runs whenever the tick or the version changes.
 */
class TermsBox(
    private val fragment: Fragment,
    private val vm: SignupViewModel,
    private val views: TppTermsBoxBinding,
    private val destination: Int,
    private val termsAction: Int,
    private val privacyAction: Int,
    private val onChange: () -> Unit
) {
    private var loading = false

    init {
        val text = SpannableStringBuilder(fragment.getText(R.string.tpp_number_accept))
        for (span in text.getSpans(0, text.length, URLSpan::class.java)) {
            val action = if (span.url == "privacidad") privacyAction else termsAction
            val start = text.getSpanStart(span)
            val end = text.getSpanEnd(span)
            text.removeSpan(span)
            text.setSpan(
                object : ClickableSpan() {
                    override fun onClick(widget: View) {
                        if (vm.busy.value != true) fragment.navigateFrom(destination, action)
                    }
                },
                start,
                end,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
        views.acceptText.text = text
        views.acceptText.movementMethod = LinkMovementMethod.getInstance()
        views.accept.isChecked = vm.accepted
        views.accept.setOnCheckedChangeListener { _, checked ->
            vm.accepted = checked
            onChange()
        }
        views.termsRetry.setOnClickListener { load() }
        if (vm.termsVersion == null) load() else showState()
    }

    /** Asks prov for the current version again (also after prov said the one sent is old). */
    fun load() {
        if (loading) return
        loading = true
        views.termsFailed.visibility = View.GONE
        showState()
        val client = vm.client
        fragment.viewLifecycleOwner.lifecycleScope.launch {
            val version = try {
                withContext(Dispatchers.IO) { client.legalVersion() }
            } finally {
                // Also when the view goes away mid-request: the next view asks again.
                loading = false
            }
            if (version != null && version != vm.termsVersion) {
                // A new version needs a new tick.
                if (vm.termsVersion != null) vm.accepted = false
                vm.termsVersion = version
            }
            views.accept.isChecked = vm.accepted
            views.termsFailed.visibility = if (vm.termsVersion == null) View.VISIBLE else View.GONE
            showState()
        }
    }

    /** prov rejected the acceptance: untick, and load the version again if prov didn't send it. */
    fun refused(newVersion: String?) {
        vm.termsVersion = newVersion?.ifEmpty { null }
        vm.accepted = false
        views.accept.isChecked = false
        if (vm.termsVersion == null) load() else showState()
    }

    /** Without the version nothing can be accepted: the box stays off until it loads. */
    private fun showState() {
        views.accept.isEnabled = vm.termsVersion != null
        if (vm.termsVersion == null) views.accept.isChecked = false
        onChange()
    }
}
