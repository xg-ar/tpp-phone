package ar.com.tpp.phone.logic

import ar.com.tpp.phone.prov.VoiceMessage
import org.junit.Assert.assertEquals
import org.junit.Test

class HomeDeleteAllTest {
    private val current = listOf(
        VoiceMessage("a", 1L, 10, "5491100000000", emptyList(), false, 30)
    )

    @Test
    fun okEmptiesList() =
        assertEquals(emptyList<VoiceMessage>() to DeleteAllNotice.NONE, afterDeleteAll(true, true, current))

    @Test
    fun failedOfflineKeepsListAndWarns() =
        assertEquals(current to DeleteAllNotice.OFFLINE, afterDeleteAll(false, false, current))

    @Test
    fun failedOnlineKeepsListAndSaysSo() =
        assertEquals(current to DeleteAllNotice.FAILED, afterDeleteAll(false, true, current))
}
