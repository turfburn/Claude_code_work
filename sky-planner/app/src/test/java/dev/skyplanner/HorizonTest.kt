package dev.skyplanner

import dev.skyplanner.data.HorizonPresets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HorizonTest {
    @Test fun southBlockedRaisesSeSSw() {
        val p = HorizonPresets.build(25.0, setOf("S"))
        assertEquals(listOf(25.0, 25.0, 25.0, 40.0, 40.0, 40.0, 25.0, 25.0), p)
    }

    @Test fun detectRoundTrips() {
        val p = HorizonPresets.build(15.0, setOf("N", "E"))
        assertEquals(15.0 to setOf("N", "E"), HorizonPresets.detect(p))
        assertNull(HorizonPresets.detect(listOf(25.0, 26.0, 25.0, 25.0, 25.0, 25.0, 25.0, 25.0)))
    }
}
