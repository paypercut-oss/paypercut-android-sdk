package com.paypercut.checkout.elements

import com.paypercut.checkout.core.BuildConfig
import com.paypercut.checkout.core.api.PaypercutApiException
import com.paypercut.checkout.core.api.PaypercutHeaders
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

class WalletConfigFetcherAccountTest {

    private lateinit var server: MockWebServer

    @Before fun setUp() {
        server = MockWebServer().apply { start() }
    }

    @After fun tearDown() {
        server.shutdown()
    }

    private fun session(accountId: String? = "acc_merchant_A", publicKey: String = "key_acct"): String {
        val account = accountId?.let { """"account_id":"$it",""" } ?: ""
        return """{$account"payment_domain":{"wallet_provider":{"public_key":"$publicKey","tenant_id":"tenant_acct"}}}"""
    }

    private fun fetch(account: String?, response: MockResponse): WalletConfig {
        server.enqueue(response)
        return runBlocking {
            WalletConfigFetcher.fetch(
                apiBaseUrl = server.url("/").toString(),
                publishableKey = "pk_test_1",
                account = account,
                currency = "EUR",
                amountMinor = 1000,
                referrerHost = "example.test",
            )
        }
    }

    private fun fetch(account: String?, body: String): WalletConfig = fetch(account, MockResponse().setBody(body))

    private fun lastRequest(): RecordedRequest = server.takeRequest(5, TimeUnit.SECONDS)!!

    private fun assertFailsWithCode(code: String, block: () -> Unit) {
        val error = assertThrows(PaypercutApiException::class.java) { block() }
        assertEquals(code, error.code)
    }

    @Test fun `sends the account and SDK headers when an account is set`() {
        val config = fetch("acc_merchant_A", session())
        val request = lastRequest()
        assertEquals("acc_merchant_A", request.getHeader(PaypercutHeaders.ACCOUNT))
        assertEquals(BuildConfig.SDK_VERSION, request.getHeader(PaypercutHeaders.SDK_VERSION))
        assertEquals("android", request.getHeader(PaypercutHeaders.SDK_PLATFORM))
        assertEquals("key_acct", config.btPublicKey)
        assertEquals("acc_merchant_A", config.accountId)
    }

    @Test fun `omits the account header but sends SDK headers when no account is set`() {
        fetch(null, session())
        val request = lastRequest()
        assertNull(request.getHeader(PaypercutHeaders.ACCOUNT))
        assertEquals("android", request.getHeader(PaypercutHeaders.SDK_PLATFORM))
    }

    @Test fun `keeps the account out of the query string`() {
        fetch("acc_merchant_A", session())
        assertFalse(lastRequest().path!!.contains("acc_merchant_A"))
    }

    @Test fun `fails with account_mismatch when the session belongs to another account`() {
        val error = assertThrows(PaypercutApiException::class.java) { fetch("acc_merchant_A", session(accountId = "acc_other")) }
        assertEquals(WalletConfigFetcher.ACCOUNT_MISMATCH_CODE, error.code)
        assertEquals("account_mismatch", error.code)
        assertEquals("The payment session belongs to a different account.", error.serverMessage)
        assertEquals("The payment session belongs to a different account.", error.message)
    }

    @Test fun `fails with account_mismatch when the session has no account id`() {
        assertFailsWithCode("account_mismatch") { fetch("acc_merchant_A", session(accountId = null)) }
    }

    @Test fun `fails with account_mismatch when the session account id is null`() {
        val body = """{"account_id":null,"payment_domain":{"wallet_provider":{"public_key":"k","tenant_id":"t"}}}"""
        assertFailsWithCode("account_mismatch") { fetch("acc_merchant_A", body) }
    }

    @Test fun `compares the account exactly`() {
        assertFailsWithCode("account_mismatch") { fetch("acc_merchant_a", session(accountId = "acc_merchant_A")) }
    }

    @Test fun `does not check the account when none is configured`() {
        assertEquals("acc_other", fetch(null, session(accountId = "acc_other")).accountId)
        assertNull(fetch(null, session(accountId = null)).accountId)
    }

    @Test fun `maps an error response to its API code`() {
        val response = MockResponse().setResponseCode(403).setBody("""{"code":"account_invalid","message":"No access to that account."}""")
        val error = assertThrows(PaypercutApiException::class.java) { fetch("acc_merchant_A", response) }
        assertEquals("account_invalid", error.code)
        assertEquals("No access to that account.", error.serverMessage)
        assertEquals(403, error.httpStatus)
    }

    @Test fun `fails when the session has no tokenization key`() {
        assertThrows(IllegalStateException::class.java) { fetch(null, session(publicKey = "")) }
    }

    @Test fun `reads the merchant name for the wallet sheets`() {
        val body = """{"account_id":"acc_merchant_A","merchant":{"name":"Grocera"},"payment_domain":{"wallet_provider":{"public_key":"key_acct","tenant_id":"tenant_acct"}}}"""
        assertEquals("Grocera", fetch("acc_merchant_A", body).merchantName)
        assertEquals(null, fetch("acc_merchant_A", session()).merchantName)
    }
}
