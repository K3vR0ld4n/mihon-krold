package mihon.krold.extras.network

import android.content.Context
import coil3.ImageLoader
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.data.coil.ImageDecoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.Cache
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.File
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.time.Duration.Companion.seconds

@Inject
@SingleIn(AppScope::class)
class ExtrasHttpClient(
    private val context: Context,
) {

    val json: Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    // Dedicated client with an app User-Agent (not Mozilla/5.0) so MangaDex, Danbooru,
    // Yande.re, and Zerochan return API JSON and image bytes directly without hotlink 403s.
    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20.seconds)
            .readTimeout(25.seconds)
            .callTimeout(45.seconds)
            .followRedirects(true)
            .followSslRedirects(true)
            .cache(
                Cache(
                    directory = File(context.cacheDir, "krold_extras_http"),
                    maxSize = 25L * 1024 * 1024,
                ),
            )
            .addInterceptor { chain ->
                val original = chain.request()
                val host = original.url.host.lowercase()
                val builder = original.newBuilder()
                if (host.endsWith("pximg.net") || host.endsWith("pixiv.net")) {
                    if (original.header("Referer") == null) {
                        builder.header("Referer", "https://www.pixiv.net/")
                    }
                    if (original.header("User-Agent") == null) {
                        builder.header("User-Agent", PIXIV_USER_AGENT)
                    }
                } else if (host.endsWith("zerochan.net")) {
                    // Zerochan routes UAs containing "Android" to mobile HTML, breaking /<id>?json full-res.
                    if (original.header("User-Agent") == null) {
                        builder.header("User-Agent", ZEROCHAN_USER_AGENT)
                    }
                } else if (original.header("User-Agent") == null) {
                    builder.header("User-Agent", APP_USER_AGENT)
                }
                chain.proceed(builder.build())
            }
            .build()
    }

    val imageLoader: ImageLoader by lazy {
        ImageLoader.Builder(context)
            .components {
                add(OkHttpNetworkFetcherFactory(callFactory = { client }))
                add(ImageDecoder.Factory())
            }
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizePercent(context, 0.2)
                    .build()
            }
            .crossfade(true)
            .fetcherCoroutineContext(Dispatchers.IO.limitedParallelism(6))
            .decoderCoroutineContext(Dispatchers.IO.limitedParallelism(3))
            .build()
    }

    suspend fun getString(
        url: String,
        headers: Map<String, String> = emptyMap(),
        allowNonSuccessBody: Boolean = false,
    ): String? {
        val builder = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
        headers.forEach { (k, v) -> builder.header(k, v) }
        return execute(builder.build()).use { response ->
            if (!response.isSuccessful && !allowNonSuccessBody) return@use null
            response.body.string()
        }
    }

    suspend fun postJson(
        url: String,
        bodyJson: String,
    ): String? {
        val body = bodyJson.toRequestBody(JSON_MEDIA_TYPE)
        val req = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .post(body)
            .build()
        return execute(req).use { response ->
            if (!response.isSuccessful) return@use null
            response.body.string()
        }
    }

    suspend fun downloadBytes(url: String): ByteArray {
        val req = Request.Builder().url(url).build()
        return execute(req).use { response ->
            if (!response.isSuccessful) {
                throw IOException("HTTP ${response.code} downloading image")
            }
            response.body.bytes()
        }
    }

    suspend fun clearHttpCache() {
        withContext(Dispatchers.IO) {
            runCatching { client.cache?.evictAll() }
            runCatching { imageLoader.memoryCache?.clear() }
        }
    }

    private suspend fun execute(request: Request): Response {
        return suspendCancellableCoroutine { continuation ->
            val call = client.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(
                object : Callback {
                    override fun onFailure(call: Call, e: IOException) {
                        if (continuation.isActive) {
                            continuation.resumeWithException(e)
                        }
                    }

                    override fun onResponse(call: Call, response: Response) {
                        if (continuation.isActive) {
                            continuation.resume(response)
                        } else {
                            response.close()
                        }
                    }
                },
            )
        }
    }

    companion object {
        const val APP_USER_AGENT = "MihonKrold/1.0 - Android"
        const val ZEROCHAN_USER_AGENT = "MihonKrold/1.0 - Desktop"
        const val PIXIV_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
