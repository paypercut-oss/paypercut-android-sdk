package com.paypercut.checkout.core.models

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class PaypercutConfigAccountTest {

    private val nonAsciiMessage = "account must contain only printable ASCII characters"

    private fun normalize(value: String?) = PaypercutConfig.normalizeAccount(value)

    private fun assertRejected(value: String) {
        val error = assertThrows(IllegalArgumentException::class.java) { normalize(value) }
        assertEquals(nonAsciiMessage, error.message)
    }

    @Test fun `null stays null`() {
        assertNull(normalize(null))
    }

    @Test fun `trims surrounding ASCII whitespace`() {
        assertEquals("acc_1", normalize(" acc_1 "))
        assertEquals("acc_1", normalize("\tacc_1\n"))
        assertEquals("acc_1", normalize("\r\u000B\u000Cacc_1\u000C\u000B\r"))
    }

    @Test fun `keeps empty and blank values as empty`() {
        assertEquals("", normalize(""))
        assertEquals("", normalize("   "))
        assertEquals("", normalize("\t\n"))
    }

    @Test fun `keeps punctuation, inner spaces and long values verbatim`() {
        assertEquals("acct_Platform-Merchant.01/x+y=z", normalize("acct_Platform-Merchant.01/x+y=z"))
        assertEquals("acc 1", normalize("acc 1"))
        val long = "a".repeat(1000)
        assertEquals(long, normalize(long))
    }

    @Test fun `rejects non-ASCII characters with the exact message`() {
        assertRejected("acc_é")
        assertRejected("acc_😀")
    }

    @Test fun `rejects Unicode spaces instead of trimming them`() {
        assertRejected(" acc_1")
        assertRejected("acc_1 ")
    }

    @Test fun `rejects control characters inside the value`() {
        assertRejected("acc\t1")
        assertRejected("acc\u00001")
    }

    @Test fun `config defaults to no account`() {
        assertNull(PaypercutConfig(publishableKey = "pk_test_1", amount = 1000, currency = "EUR").account)
    }

    @Test fun `config accepts a normalized account`() {
        assertEquals("acc_1", PaypercutConfig(publishableKey = "pk_test_1", account = "acc_1", amount = 1000, currency = "EUR").account)
    }

    @Test fun `config rejects non-ASCII and untrimmed accounts`() {
        val nonAscii = assertThrows(IllegalArgumentException::class.java) {
            PaypercutConfig(publishableKey = "pk_test_1", account = "acc_é", amount = 1000, currency = "EUR")
        }
        assertEquals(nonAsciiMessage, nonAscii.message)
        assertThrows(IllegalArgumentException::class.java) {
            PaypercutConfig(publishableKey = "pk_test_1", account = " acc_1 ", amount = 1000, currency = "EUR")
        }
    }
}
