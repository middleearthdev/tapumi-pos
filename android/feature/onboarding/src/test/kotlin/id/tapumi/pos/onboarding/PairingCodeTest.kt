package id.tapumi.pos.onboarding

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PairingCodeTest {
    @Test
    fun readsOurQrOnly() {
        assertEquals("7NP6R3", PairingCode.fromQr("tapumipos-pair:7np6r3"))
        assertEquals("7NP6R3", PairingCode.fromQr("TAPUMIPOS-PAIR:7NP-6R3"))
        assertNull(PairingCode.fromQr("https://example.com/7NP6R3"))
        assertNull(PairingCode.fromQr("tapumipos-pair:7NP6R"))
    }

    @Test
    fun typedCodes() {
        assertEquals("7NP6R3", PairingCode.normalize(" 7np 6r3 "))
        assertTrue(PairingCode.isComplete("7NP6R3"))
        assertFalse(PairingCode.isComplete("7NP6R0"))
        assertFalse(PairingCode.isComplete("7NP6RI"))
    }
}
