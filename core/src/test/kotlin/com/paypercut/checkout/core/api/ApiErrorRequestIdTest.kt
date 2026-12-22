package com.paypercut.checkout.core.api

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response

class ApiErrorRequestIdTest {

    @Test fun `the request id is read from the response headers`() {
        val body = """{"code":"invalid_request","message":"bad"}"""
        val response = Response.error<Unit>(
            400,
            okhttp3.ResponseBody.create(null, body),
        ).let { error ->
            Response.error<Unit>(
                error.errorBody()!!,
                okhttp3.Response.Builder()
                    .code(400).message("Bad Request").protocol(okhttp3.Protocol.HTTP_1_1)
                    .request(okhttp3.Request.Builder().url("http://localhost/").build())
                    .header("x-request-id", "req_123")
                    .build(),
            )
        }
        val e = HttpException(response).toPaypercutApiException()
        assertEquals("invalid_request", e.code)
        assertEquals("req_123", e.requestId)
    }

    @Test fun `a blank request id is ignored`() {
        assertNull(PaypercutApiException.fromErrorBody(500, null, "  ").requestId)
    }

    @Test fun `api calls surface the request id`() = runBlocking {
        val server = MockWebServer().apply { start() }
        server.enqueue(MockResponse().setResponseCode(400).setHeader("request-id", "req_alt").setBody("""{"code":"x"}"""))
        val api = retrofit2.Retrofit.Builder().baseUrl(server.url("/"))
            .build().create(Probe::class.java)
        try {
            apiCall { api.get() }
            fail("expected an API error")
        } catch (e: PaypercutApiException) {
            assertEquals("req_alt", e.requestId)
        } finally {
            server.shutdown()
        }
    }

    private interface Probe {
        @retrofit2.http.GET("probe") suspend fun get(): okhttp3.ResponseBody
    }
}
