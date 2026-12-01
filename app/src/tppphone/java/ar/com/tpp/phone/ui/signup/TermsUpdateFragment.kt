// SPDX-License-Identifier: GPL-3.0-or-later
package ar.com.tpp.phone.ui.signup

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.OnBackPressedCallback
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import org.linphone.BuildConfig
import org.linphone.R
import org.linphone.databinding.TppTermsUpdateFragmentBinding

/**
 * "Actualizamos los términos": the line has its holder data but accepted an old
 * version of the texts. "Aceptar" sends the acceptance (POST /v1/linea/aceptacion); "Más tarde" and back
 * go home without sending anything. The line keeps working either way.
 */
class TermsUpdateFragment : Fragment() {
    private lateinit var binding: TppTermsUpdateFragmentBinding
    private val vm: SignupViewModel by activityViewModels()
    private var started = false

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        binding = TppTermsUpdateFragmentBinding.inflate(inflater, container, false)
        binding.header.title = getString(R.string.tpp_terms_update_header)
        binding.header.back.setOnClickListener { later() }
        requireActivity().onBackPressedDispatcher.addCallback(
            viewLifecycleOwner,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() = later()
            }
        )
        // Starts clean: a version or a tick left from a signup is not this acceptance.
        if (!started && savedInstanceState == null) {
            vm.clearHolder()
            if (vm.result.value is LineSaveAnswer) vm.result.value = null
        }
        started = true

        binding.later.setOnClickListener { later() }
        binding.accept.setOnClickListener { accept() }
        val box =
            TermsBox(this, vm, binding.termsBox, R.id.termsUpdateFragment, R.id.action_termsUpdate_to_terms, R.id.action_termsUpdate_to_privacy) {
            updateButton()
        }
        vm.busy.observe(viewLifecycleOwner) { busy ->
            binding.progress.visibility = if (busy) View.VISIBLE else View.GONE
            updateButton()
        }
        vm.result.observe(viewLifecycleOwner) { answer ->
            if (answer !is LineSaveAnswer) return@observe
            vm.result.value = null
            // No holder fields are sent here; any 422 is about the acceptance.
            handleLineSave(vm, answer, box) { box.refused(null) }
        }
        return binding.root
    }

    private fun version(): String? = vm.termsVersion?.takeIf { vm.accepted && it.isNotEmpty() }

    private fun updateButton() {
        if (!::binding.isInitialized) return
        binding.accept.setUsable(version() != null && vm.busy.value != true)
    }

    private fun accept() {
        val version = version() ?: return
        if (!vm.begin()) return
        vm.launchForLine { client, c -> client.acceptTerms(c.user, c.secret, version, BuildConfig.VERSION_NAME) }
    }

    /** "Más tarde": nothing is sent; the screen comes back the next time the app opens. */
    private fun later() {
        vm.clearHolder()
        backToHome()
    }
}
