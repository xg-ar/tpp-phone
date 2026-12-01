package ar.com.tpp.phone.logic

import ar.com.tpp.phone.prov.LineFlags
import ar.com.tpp.phone.prov.LineState
import ar.com.tpp.phone.prov.LineStatus
import org.junit.Assert.assertEquals
import org.junit.Test

class HolderPromptTest {
    private fun active(holder: Boolean, terms: Boolean) = LineState(LineStatus.ACTIVE, LineFlags(holder, terms))

    @Test
    fun holderMissingShowsHolder() =
        assertEquals(HolderPrompt.HOLDER, holderPrompt(active(holder = false, terms = true), false))

    @Test
    fun onlyTermsOldShowsTerms() =
        assertEquals(HolderPrompt.TERMS, holderPrompt(active(holder = true, terms = false), false))

    @Test
    fun bothMissingShowsHolder() =
        // "Tus datos" in update mode carries the terms box too.
        assertEquals(HolderPrompt.HOLDER, holderPrompt(active(holder = false, terms = false), false))

    @Test
    fun completeShowsNothing() =
        assertEquals(HolderPrompt.NONE, holderPrompt(active(holder = true, terms = true), false))

    @Test
    fun shownOnceThisProcess() {
        assertEquals(HolderPrompt.NONE, holderPrompt(active(holder = false, terms = false), true))
        assertEquals(HolderPrompt.NONE, holderPrompt(active(holder = true, terms = false), true))
    }

    @Test
    fun replacedLineShowsNothing() {
        val missing = LineFlags(holderComplete = false, termsAccepted = false)
        for (status in listOf(LineStatus.REPLACED, LineStatus.UNAUTHORIZED, LineStatus.UNKNOWN)) {
            assertEquals(HolderPrompt.NONE, holderPrompt(LineState(status, missing), false))
        }
    }
}
