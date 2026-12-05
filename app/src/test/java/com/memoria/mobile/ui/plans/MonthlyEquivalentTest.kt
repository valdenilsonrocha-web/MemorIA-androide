package com.memoria.mobile.ui.plans

import org.junit.Assert.assertEquals
import org.junit.Test

class MonthlyEquivalentTest {
    /** NumberFormat puts a non-breaking space after "R$"; compare with a plain one. */
    private fun format(micros: Long) = monthlyEquivalent(micros, "BRL")?.replace(' ', ' ')

    @Test fun `annual 154,80 is 12,90 per month`() {
        assertEquals("R$ 12,90", format(154_800_000L))
    }

    @Test fun `uneven prices round to the cent`() {
        assertEquals("R$ 8,33", format(99_990_000L))
    }
}
