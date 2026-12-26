package dev.xgimitv.home.core.ha

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

/** home-assistant AC-14 (send side) and AC-7: what S4a remembers across a process restart. */
class DiagnosisTest {
    @Test
    fun theRecordSurvivesARoundTripWithoutAnyUrlTokenOrText() {
        val record = Diagnosis(
            sentAtMs = 1_000,
            errorAtMs = 2_000,
            error = HaReason.CERTIFICATE,
            route = HaRoute.NABU_CASA,
            cleartext = false,
        )
        val stored = record.encode()
        assertEquals(record, Diagnosis.decode(stored))
        assertFalse("http" in stored)
        assertFalse(HaReason.CERTIFICATE.text in stored, "a code is stored, not the wording")
        assertEquals(Diagnosis(), Diagnosis.decode(Diagnosis().encode()))
        assertEquals(Diagnosis(), Diagnosis.decode("not a record"))
    }

    @Test
    fun theHttpWarningStaysWhileTheRouteIsHttp() {
        val http = Diagnosis(sentAtMs = 1_000, route = HaRoute.OWN_ADDRESS, cleartext = true)
        assertEquals("Без https ключ связи виден в домашней сети.", http.warning)
        assertEquals(http.warning, Diagnosis.decode(http.encode()).warning)
        assertNull(http.copy(cleartext = false).warning)
    }
}
