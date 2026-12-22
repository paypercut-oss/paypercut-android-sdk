package com.paypercut.checkout.core.transport

import com.paypercut.checkout.core.threeds.ThreeDSSessionStartFailure
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ThreeDSVersionTest {

    @Test fun `a rejected 2_1_0 message version is detected`() {
        val error = IllegalArgumentException("invalidInput(Unsupported message version: 2.1.0)")
        assertEquals("2.1.0", ThreeDSSessionStartFailure.unsupportedVersionOf(error))
    }

    @Test fun `the version is found in a wrapped cause`() {
        val error = RuntimeException("session failed", IllegalStateException("Invalid messageVersion 2.1.0"))
        assertEquals("2.1.0", ThreeDSSessionStartFailure.unsupportedVersionOf(error))
    }

    @Test fun `2_2_0 and newer are not unsupported`() {
        assertNull(ThreeDSSessionStartFailure.unsupportedVersionOf(IllegalStateException("message version 2.2.0 failed")))
        assertNull(ThreeDSSessionStartFailure.unsupportedVersionOf(IllegalStateException("message version 2.3.1 failed")))
    }

    @Test fun `errors without a version are not unsupported`() {
        assertNull(ThreeDSSessionStartFailure.unsupportedVersionOf(IllegalStateException("network unreachable 10.0.2.2")))
        assertNull(ThreeDSSessionStartFailure.unsupportedVersionOf(IllegalStateException("timeout")))
    }

    @Test fun `versions compare by component`() {
        assertTrue(ThreeDSSessionStartFailure.isBelowMinimum("2.1.0"))
        assertTrue(ThreeDSSessionStartFailure.isBelowMinimum("1.0.2"))
        assertFalse(ThreeDSSessionStartFailure.isBelowMinimum("2.2.0"))
        assertFalse(ThreeDSSessionStartFailure.isBelowMinimum("2.10.0"))
        assertFalse(ThreeDSSessionStartFailure.isBelowMinimum("x.y.z"))
    }
}
