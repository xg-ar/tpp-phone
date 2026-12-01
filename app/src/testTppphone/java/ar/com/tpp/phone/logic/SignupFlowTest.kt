package ar.com.tpp.phone.logic

import ar.com.tpp.phone.prov.ActivationResult
import ar.com.tpp.phone.prov.StartResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SignupFlowTest {
    @Test
    fun gateLetsOneRequestThrough() {
        val gate = RequestGate()
        assertTrue(gate.tryStart())
        assertFalse(gate.tryStart())
        gate.finish()
        assertTrue(gate.tryStart())
    }

    @Test
    fun helpOfferedWhenTheUserCannotFixItAlone() {
        assertTrue(offersHelp(StartResult.Failed))
        assertTrue(offersHelp(StartResult.RateLimited))
        assertTrue(offersHelp(ActivationResult.Failed))
        assertTrue(offersHelp(ActivationResult.ActivationFailed))
        assertTrue(offersHelp(ActivationResult.Expired))
        assertTrue(offersHelp(ActivationResult.RateLimited))
    }

    @Test
    fun noHelpForATypo() {
        assertFalse(offersHelp(StartResult.InvalidNumber))
        assertFalse(offersHelp(ActivationResult.InvalidNumber))
        assertFalse(offersHelp(ActivationResult.WrongCode(3)))
    }

    @Test
    fun canSendCodeNeedsAllThree() {
        assertTrue(canSendCode(numberValid = true, accepted = true, termsVersion = "2026-11-26"))
        assertFalse(canSendCode(numberValid = false, accepted = true, termsVersion = "2026-11-26"))
        assertFalse(canSendCode(numberValid = true, accepted = false, termsVersion = "2026-11-26"))
        assertFalse(canSendCode(numberValid = true, accepted = true, termsVersion = null))
        assertFalse(canSendCode(numberValid = true, accepted = true, termsVersion = ""))
    }

    @Test
    fun serverFieldNamesMapToFormFields() {
        assertEquals(
            setOf(HolderField.DOC_NUMERO, HolderField.CALLE),
            holderFieldsFromServer(listOf("doc_numero", "calle", "aceptacion", "titular", "body", "x"))
        )
        assertEquals(setOf(HolderField.DOC_NUMERO), holderFieldsFromServer(listOf("doc_tipo")))
        assertEquals(emptySet<HolderField>(), holderFieldsFromServer(listOf("aceptacion")))
    }

    @Test
    fun consentProblemGoesWhereItCanBeFixed() {
        assertEquals(ConsentTarget.HOLDER, consentProblemTarget(listOf("doc_numero")))
        assertEquals(ConsentTarget.HOLDER, consentProblemTarget(listOf("doc_numero", "aceptacion")))
        assertEquals(ConsentTarget.HOLDER, consentProblemTarget(listOf("titular")))
        assertEquals(ConsentTarget.HOLDER, consentProblemTarget(listOf("body")))
        assertEquals(ConsentTarget.NUMBER, consentProblemTarget(listOf("aceptacion")))
    }
}
