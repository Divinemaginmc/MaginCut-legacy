package com.example.ai

import androidx.annotation.Keep
import com.squareup.moshi.Json
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import okhttp3.OkHttpClient
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Streaming

const val BAZAARLINK_BASE_URL = "https://api.bazaarlink.ai/v1/"
const val BAZAARLINK_DEFAULT_MODEL = "qwen/qwen3.7-flash:free"
const val BAZAARLINK_HTTP_REFERER = "https://github.com/jevibeapexer/Manux"
const val BAZAARLINK_APP_TITLE = "Absolute Magin"

@Keep
data class BazaarlinkMessage(
    @Json(name = "role") val role: String,
    @Json(name = "content") val content: String
)

@Keep
data class BazaarlinkResponseFormat(
    @Json(name = "type") val type: String = "json_object"
)

@Keep
data class BazaarlinkChatRequest(
    @Json(name = "model") val model: String = BAZAARLINK_DEFAULT_MODEL,
    @Json(name = "messages") val messages: List<BazaarlinkMessage>,
    @Json(name = "temperature") val temperature: Double = 0.2,
    @Json(name = "stream") val stream: Boolean = false,
    @Json(name = "response_format") val responseFormat: BazaarlinkResponseFormat? = null
)

@Keep
data class BazaarlinkChatResponse(
    @Json(name = "id") val id: String? = null,
    @Json(name = "model") val model: String? = null,
    @Json(name = "choices") val choices: List<BazaarlinkChoice>? = null
)

@Keep
data class BazaarlinkChoice(
    @Json(name = "index") val index: Int? = null,
    @Json(name = "message") val message: BazaarlinkMessage? = null,
    @Json(name = "finish_reason") val finishReason: String? = null
)

interface BazaarlinkApiService {

    @POST("chat/completions")
    suspend fun createChatCompletion(
        @Header("Authorization") authorization: String,
        @Header("HTTP-Referer") httpReferer: String = BAZAARLINK_HTTP_REFERER,
        @Header("X-Title") appTitle: String = BAZAARLINK_APP_TITLE,
        @Body request: BazaarlinkChatRequest
    ): Response<BazaarlinkChatResponse>

    @Streaming
    @POST("chat/completions")
    suspend fun streamChatCompletion(
        @Header("Authorization") authorization: String,
        @Header("HTTP-Referer") httpReferer: String = BAZAARLINK_HTTP_REFERER,
        @Header("X-Title") appTitle: String = BAZAARLINK_APP_TITLE,
        @Body request: BazaarlinkChatRequest
    ): Response<ResponseBody>
}

object BazaarlinkServiceFactory {

    fun createMoshi(): Moshi {
        return Moshi.Builder()
            .addLast(KotlinJsonAdapterFactory())
            .build()
    }

    fun create(
        okHttpClient: OkHttpClient,
        moshi: Moshi = createMoshi(),
        baseUrl: String = BAZAARLINK_BASE_URL
    ): BazaarlinkApiService {
        return Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(okHttpClient)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(BazaarlinkApiService::class.java)
    }
}
