package com.paypercut.checkout

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class PaypercutAccountTest {

    private fun paypercut(account: String?) =
        Paypercut(publishableKey = "pk_test_1", account = account, amount = 1000, currency = "EUR")

    @Test fun `stores and passes on the trimmed account`() {
        val paypercut = paypercut(" acc_1\t")
        assertEquals("acc_1", paypercut.account)
        assertEquals("acc_1", paypercut.config.account)
    }

    @Test fun `keeps a blank account as empty`() {
        assertEquals("", paypercut("   ").config.account)
    }

    @Test fun `no account by default`() {
        assertNull(Paypercut(publishableKey = "pk_test_1", amount = 1000, currency = "EUR").config.account)
    }

    @Test fun `rejects a non-ASCII account with the exact message`() {
        listOf("acc_é", "acc_😀", " acc_1").forEach { value ->
            val error = assertThrows(IllegalArgumentException::class.java) { paypercut(value) }
            assertEquals("account must contain only printable ASCII characters", error.message)
        }
    }
}
