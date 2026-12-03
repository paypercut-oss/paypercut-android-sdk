package com.paypercut.checkout.core.api

import com.jakewharton.retrofit2.converter.kotlinx.serialization.asConverterFactory
import com.paypercut.checkout.core.api.dto.ConfirmRequestDto
import com.paypercut.checkout.core.api.dto.ConfirmationSessionCreateDto
import com.paypercut.checkout.core.api.dto.ConfirmationSessionEventDto
import com.paypercut.checkout.core.api.dto.ConfirmationSessionResponseDto
import com.paypercut.checkout.core.api.dto.CreatePaymentMethodDto
import com.paypercut.checkout.core.api.dto.PaymentMethodResponseDto
import com.paypercut.checkout.core.api.dto.ThreeDSSessionCreateDto
import com.paypercut.checkout.core.api.dto.ThreeDSSessionFailedEventDto
import com.paypercut.checkout.core.api.dto.ThreeDSSessionResponseDto
import com.paypercut.checkout.core.api.dto.ThreeDSSessionStatusDto
import com.paypercut.checkout.core.models.CheckoutSession
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

internal interface PaypercutApiClient {

    @GET("api/checkouts/{id}")
    suspend fun getCheckout(@Path("id") id: String): CheckoutSession

    @POST("api/checkouts/{id}/confirm")
    suspend fun confirmCheckout(
        @Path("id") checkoutId: String,
        @Header("Idempotency-Key") idempotencyKey: String,
        @Body body: ConfirmRequestDto,
    ): CheckoutSession

    @POST("api/payment-methods/{paymentMethodId}/detach")
    suspend fun detachPaymentMethod(
        @Path("paymentMethodId") paymentMethodId: String,
    )

    // Create a reusable payment method directly against the Paypercut API (base URL =
    // env.apiBaseUrl), authenticated with the publishable key.
    @POST("v1/payment_methods")
    suspend fun createPaymentMethod(
        @Query("key") key: String,
        @Body body: CreatePaymentMethodDto,
    ): PaymentMethodResponseDto

    // ── Confirmation session + 3DS session ──

    @POST("v1/confirmation_sessions")
    suspend fun createConfirmationSession(@Body body: ConfirmationSessionCreateDto): ConfirmationSessionResponseDto

    @POST("v1/confirmation_sessions/{id}/events")
    suspend fun sendConfirmationSessionEvent(
        @Path("id") id: String,
        @Body body: ConfirmationSessionEventDto,
    ): ResponseBody

    @POST("v1/three_d_secure_sessions")
    suspend fun createThreeDSSession(@Body body: ThreeDSSessionCreateDto): ThreeDSSessionResponseDto

    @POST("v1/three_d_secure_sessions/{id}/events")
    suspend fun sendThreeDSSessionEvent(
        @Path("id") id: String,
        @Body body: ThreeDSSessionFailedEventDto,
    ): ResponseBody

    @POST("v1/three_d_secure_sessions/{id}/refresh")
    suspend fun refreshThreeDSSession(
        @Path("id") id: String,
        @Query("key") key: String,
        @Header("Idempotency-Key") idempotencyKey: String,
    ): ThreeDSSessionStatusDto

    @GET("v1/three_d_secure_sessions/{id}/status")
    suspend fun getThreeDSSessionStatus(
        @Path("id") id: String,
        @Query("key") key: String,
    ): ThreeDSSessionStatusDto

    companion object {
        private val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
            // Omit null fields so absent card metadata / 3DS fields are left out of the request
            // body rather than sent as `null`.
            explicitNulls = false
            // Encode fields whose value equals their default (e.g. payment_method.kind = "card").
            // Without this, kotlinx drops them and the API rejects the body ("unsupported kind").
            encodeDefaults = true
        }

        fun create(baseUrl: String, enableLogging: Boolean, account: String?): PaypercutApiClient {
            val client = PaypercutHttpClient.builder()
                .addInterceptor { chain ->
                    val request = chain.request().newBuilder()
                        .addPaypercutApiHeaders(account)
                        .build()
                    chain.proceed(request)
                }
                .apply {
                    if (enableLogging) {
                        // Logs headers only — never log bodies to avoid leaking tokens.
                        addInterceptor(
                            HttpLoggingInterceptor().apply {
                                level = HttpLoggingInterceptor.Level.HEADERS
                            }
                        )
                    }
                }
                .build()

            return Retrofit.Builder()
                .baseUrl(baseUrl.trimEnd('/') + '/')
                .client(client)
                .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
                .build()
                .create(PaypercutApiClient::class.java)
        }
    }
}
