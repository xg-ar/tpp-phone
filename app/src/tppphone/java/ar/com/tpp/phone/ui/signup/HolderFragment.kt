// SPDX-License-Identifier: GPL-3.0-or-later
package ar.com.tpp.phone.ui.signup

import android.os.Bundle
import android.telephony.TelephonyManager
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.core.os.bundleOf
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.navigation.fragment.findNavController
import ar.com.tpp.phone.logic.AR_PROVINCES
import ar.com.tpp.phone.logic.Country
import ar.com.tpp.phone.logic.DocType
import ar.com.tpp.phone.logic.HolderField
import ar.com.tpp.phone.logic.HolderForm
import ar.com.tpp.phone.logic.defaultRegion
import ar.com.tpp.phone.logic.errors
import ar.com.tpp.phone.logic.holderFieldsFromServer
import ar.com.tpp.phone.logic.orderedCountries
import java.util.Locale
import org.linphone.R
import org.linphone.databinding.TppHolderFragmentBinding

/**
 * "Tus datos": the holder's data for the service contract, before the number.
 * What is typed lives only in the shared [SignupViewModel]; leaving the signup from here forgets it.
 *
 * With [ARG_UPDATE] (§3.2) it is an active line completing its data from home: the terms box goes at
 * the end, "Guardar" sends it to prov and "Más tarde" goes back home. The line works either way.
 */
class HolderFragment : Fragment() {
    private lateinit var binding: TppHolderFragmentBinding
    private lateinit var countries: List<Country>
    private val vm: SignupViewModel by activityViewModels()

    /** Fields the relative already left: their errors show from then on. */
    private val touched = mutableSetOf<HolderField>()

    private val update: Boolean get() = arguments?.getBoolean(ARG_UPDATE) == true

    /** This instance already set up its form (it outlives its view while the terms are read). */
    private var started = false
    private var terms: TermsBox? = null

    private var form: HolderForm
        get() = vm.form ?: HolderForm()
        set(value) {
            vm.form = value
        }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        binding = TppHolderFragmentBinding.inflate(inflater, container, false)
        binding.header.title = getString(R.string.tpp_holder_header)
        binding.header.back.setOnClickListener { leave() }
        requireActivity().onBackPressedDispatcher.addCallback(
            viewLifecycleOwner,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() = leave()
            }
        )

        val spanish = Locale.forLanguageTag("es-AR")
        countries = orderedCountries { Locale("", it).getDisplayCountry(spanish) }
        // Update mode starts clean: nothing left over from a signup, nor an old answer.
        if (update && !started && savedInstanceState == null) {
            vm.clearHolder()
            if (vm.result.value is LineSaveAnswer) vm.result.value = null
        }
        started = true
        if (vm.form == null) form = HolderForm(pais = simRegion())
        // Fields prov rejected show their error at once.
        touched += vm.invalidFields

        fill()
        listen()
        if (update) setUpUpdate()
        binding.next.setOnClickListener {
            if (form.errors().isNotEmpty()) return@setOnClickListener
            if (update) return@setOnClickListener save()
            // Only while still on this screen: a double tap must not navigate twice.
            navigateFrom(
                R.id.holderFragment,
                R.id.action_holder_to_number,
                bundleOf(ARG_PREFILL_E164 to arguments?.getString(ARG_PREFILL_E164))
            )
        }
        refresh()
        return binding.root
    }

    private fun setUpUpdate() {
        binding.next.setText(R.string.tpp_update_save)
        binding.later.visibility = View.VISIBLE
        binding.updateNote.visibility = View.VISIBLE
        binding.later.setOnClickListener { leave() }
        binding.termsBox.root.visibility = View.VISIBLE
        terms = TermsBox(this, vm, binding.termsBox, R.id.holderFragment, R.id.action_holder_to_terms, R.id.action_holder_to_privacy) {
            refresh()
        }
        vm.busy.observe(viewLifecycleOwner) { busy ->
            binding.progress.visibility = if (busy) View.VISIBLE else View.GONE
            refresh()
        }
        vm.result.observe(viewLifecycleOwner) { answer ->
            if (answer !is LineSaveAnswer) return@observe
            vm.result.value = null
            val box = terms ?: return@observe
            handleLineSave(vm, answer, box) { fields ->
                vm.invalidFields = holderFieldsFromServer(fields)
                touched += vm.invalidFields
                refresh()
            }
        }
    }

    /** "Guardar": the data and the acceptance, with the line's credentials (POST /v1/linea/titular). */
    private fun save() {
        val consent = vm.consent() ?: return
        if (!vm.begin()) return
        vm.launchForLine { client, c -> client.putHolder(c.user, c.secret, consent) }
    }

    /**
     * Back from the first signup step: the signup is over, so the data goes. In update mode
     * this is also "Más tarde": back home, nothing sent, asked again the next time the app opens.
     * Does nothing while a request runs.
     */
    private fun leave() {
        // While "Guardar" runs, leaving would drop prov's answer (same rule as blockBackWhileBusy).
        if (vm.busy.value == true) return
        vm.clearHolder()
        findNavController().popBackStack()
    }

    override fun onDestroyView() {
        terms = null
        super.onDestroyView()
    }

    private fun simRegion(): String {
        val tm = requireContext().getSystemService(TelephonyManager::class.java)
        return defaultRegion(tm?.simCountryIso, tm?.networkCountryIso)
    }

    private fun edits(): Map<HolderField, EditText> = mapOf(
        HolderField.NOMBRE to binding.nombre,
        HolderField.APELLIDO to binding.apellido,
        HolderField.DOC_NUMERO to binding.docNumero,
        HolderField.CALLE to binding.calle,
        HolderField.PISO to binding.piso,
        HolderField.LOCALIDAD to binding.localidad,
        HolderField.PROVINCIA to binding.provinciaText,
        HolderField.CP to binding.cp
    )

    private fun errorViews(): Map<HolderField, TextView> = mapOf(
        HolderField.NOMBRE to binding.nombreError,
        HolderField.APELLIDO to binding.apellidoError,
        HolderField.DOC_NUMERO to binding.docNumeroError,
        HolderField.DOC_PAIS to binding.docPaisError,
        HolderField.CALLE to binding.calleError,
        HolderField.PISO to binding.pisoError,
        HolderField.LOCALIDAD to binding.localidadError,
        HolderField.PROVINCIA to binding.provinciaError,
        HolderField.PAIS to binding.paisError,
        HolderField.CP to binding.cpError
    )

    private fun HolderForm.text(field: HolderField): String = when (field) {
        HolderField.NOMBRE -> nombre
        HolderField.APELLIDO -> apellido
        HolderField.DOC_NUMERO -> docNumero
        HolderField.CALLE -> calle
        HolderField.PISO -> piso
        HolderField.LOCALIDAD -> localidad
        HolderField.PROVINCIA -> provincia
        HolderField.CP -> cp
        else -> ""
    }

    private fun HolderForm.withText(field: HolderField, value: String): HolderForm = when (field) {
        HolderField.NOMBRE -> copy(nombre = value)
        HolderField.APELLIDO -> copy(apellido = value)
        HolderField.DOC_NUMERO -> copy(docNumero = value)
        HolderField.CALLE -> copy(calle = value)
        HolderField.PISO -> copy(piso = value)
        HolderField.LOCALIDAD -> copy(localidad = value)
        HolderField.PROVINCIA -> copy(provincia = value)
        HolderField.CP -> copy(cp = value)
        else -> this
    }

    /** Puts the saved form on screen; called before the listeners exist. */
    private fun fill() {
        val f = form
        for ((field, edit) in edits()) edit.setText(f.text(field))
        binding.docTipo.check(if (f.docTipo == DocType.DNI) R.id.docDni else R.id.docOther)
        showDocType(f.docTipo)
        showCountries()
    }

    private fun listen() {
        for ((field, edit) in edits()) {
            edit.doAfterTextChanged {
                val value = it.toString()
                if (value == form.text(field)) return@doAfterTextChanged
                form = form.withText(field, value)
                forgetServerError(field)
                refresh()
            }
            edit.setOnFocusChangeListener { _, hasFocus ->
                if (!hasFocus) {
                    touched += field
                    refresh()
                }
            }
        }
        binding.docTipo.setOnCheckedChangeListener { _, id ->
            val type = if (id == R.id.docOther) DocType.OTRO else DocType.DNI
            if (type == form.docTipo) return@setOnCheckedChangeListener
            form = form.copy(docTipo = type)
            showDocType(type)
            refresh()
        }
        binding.docPais.setOnClickListener {
            CountryPickerDialog.show(requireContext(), countries) {
                form = form.copy(docPais = it.region)
                touched += HolderField.DOC_PAIS
                forgetServerError(HolderField.DOC_PAIS)
                showCountries()
                refresh()
            }
        }
        binding.pais.setOnClickListener {
            CountryPickerDialog.show(requireContext(), countries) { picked ->
                var f = form.copy(pais = picked.region)
                // A province typed for another country rarely fits the Argentine list, and the other way round.
                if ((picked.region == "AR") != (form.pais == "AR")) f = f.copy(provincia = "")
                form = f
                binding.provinciaText.setText(f.provincia)
                forgetServerError(HolderField.PAIS)
                showCountries()
                refresh()
            }
        }
        binding.provinciaPick.setOnClickListener {
            AlertDialog.Builder(requireContext())
                .setTitle(R.string.tpp_holder_provincia)
                .setItems(AR_PROVINCES.toTypedArray()) { _, i ->
                    form = form.copy(provincia = AR_PROVINCES[i])
                    touched += HolderField.PROVINCIA
                    forgetServerError(HolderField.PROVINCIA)
                    showCountries()
                    refresh()
                }
                .setNegativeButton(R.string.tpp_cancel, null)
                .show()
        }
    }

    private fun forgetServerError(field: HolderField) {
        if (field in vm.invalidFields) vm.invalidFields = vm.invalidFields - field
    }

    private fun showDocType(type: DocType) {
        val other = type == DocType.OTRO
        binding.docPaisGroup.visibility = if (other) View.VISIBLE else View.GONE
        // Numeric keyboard for a DNI; letters and digits for a passport or a foreign ID.
        binding.docNumero.inputType = if (other) {
            android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
        } else {
            android.text.InputType.TYPE_CLASS_NUMBER
        }
    }

    private fun countryLabel(region: String?): String =
        countries.firstOrNull { it.region == region }?.let { "${it.flag}  ${it.name}" } ?: ""

    /** Country pickers and the province field, which is a list only in Argentina. */
    private fun showCountries() {
        val f = form
        binding.docPais.text = countryLabel(f.docPais)
        binding.pais.text = countryLabel(f.pais)
        val argentina = f.pais.uppercase() == "AR"
        binding.provinciaPick.visibility = if (argentina) View.VISIBLE else View.GONE
        binding.provinciaText.visibility = if (argentina) View.GONE else View.VISIBLE
        binding.provinciaPick.text = if (argentina) f.provincia else ""
    }

    private fun refresh() {
        val f = form
        val bad = f.errors()
        val serverBad = vm.invalidFields
        for ((field, view) in errorViews()) {
            val show = field in serverBad || (field in bad && field in touched)
            view.visibility = if (show) View.VISIBLE else View.GONE
        }
        val ready = if (update) vm.consent() != null && vm.busy.value != true else bad.isEmpty()
        binding.next.setUsable(ready)
    }
}
