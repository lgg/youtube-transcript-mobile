package io.github.lgg.youtubetranscript

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import org.json.JSONArray
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.util.concurrent.TimeUnit
import java.util.concurrent.ConcurrentHashMap
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private class StatusFailure(val reason: Failure): IOException()
private const val MAX_PROVIDER_TIMEOUT_SECONDS = 90L

internal fun retryDelaySeconds(retryAfter: String?, reset: String?, nowMillis: Long): Long {
    val seconds=retryAfter?.trim()?.toLongOrNull() ?: retryAfter?.let {
        runCatching { (ZonedDateTime.parse(it,DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli()-nowMillis+999)/1000 }.getOrNull()
    }
    val resetSeconds=reset?.toLongOrNull()?.let { it-nowMillis/1000 }
    return maxOf(seconds ?: 0,resetSeconds ?: 0,1).coerceAtMost(7*24*60*60L)
}

class ProviderClient(http: OkHttpClient = OkHttpClient.Builder().callTimeout(MAX_PROVIDER_TIMEOUT_SECONDS,TimeUnit.SECONDS).build()) {
    // OkHttp otherwise follows HTTP 503 with Retry-After: 0 even when
    // retryOnConnectionFailure is false. Expose one result to the chain instead.
    private val http=http.newBuilder().cookieJar(CookieJar.NO_COOKIES).followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
        // The per-call deadline below is authoritative. OkHttp's default 10-second
        // phase deadlines otherwise cut off a configured 30–90 second attempt.
        .connectTimeout(MAX_PROVIDER_TIMEOUT_SECONDS,TimeUnit.SECONDS)
        .readTimeout(MAX_PROVIDER_TIMEOUT_SECONDS,TimeUnit.SECONDS)
        .writeTimeout(MAX_PROVIDER_TIMEOUT_SECONDS,TimeUnit.SECONDS)
        .addNetworkInterceptor { chain ->
            val response=chain.proceed(chain.request())
            if(response.code==421 || (response.code==503 && response.header("Retry-After")?.trim()?.toLongOrNull()==0L)) {
                response.close()
                throw StatusFailure(Failure.UNAVAILABLE)
            }
            response
        }.build()
    private data class Cooldown(val deadline: Long,val reason: Failure)
    private val cooldowns=ConcurrentHashMap<Provider,Cooldown>()
    private fun recordCooldown(provider: Provider,response: Response,reason: Failure,bodyRetry: String? = null) {
        val retry=response.header("Retry-After")
        val reset=response.header("X-RateLimit-Reset")
        val bodySeconds=bodyRetry?.toLongOrNull()?.coerceIn(1,7*24*60*60L)
        val seconds=if(retry==null && reset==null && bodySeconds==null) 60L
            else maxOf(retryDelaySeconds(retry,reset,System.currentTimeMillis()),bodySeconds ?: 0)
        val deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(seconds)
        cooldowns.merge(provider,Cooldown(deadline,reason)) { old,new ->
            if(old.deadline-new.deadline>=0) old else new
        }
    }
    private fun quotaFromBody(body: String): String? =
        runCatching { JSONObject(body).opt("retryAfter").let { if(it is Number || it is String) it.toString() else null } }.getOrNull()
    private fun networkFailure(e: IOException): Failure =
        when(e) { is StatusFailure -> e.reason; is java.io.InterruptedIOException -> Failure.TIMEOUT; else -> Failure.NETWORK }
    internal fun request(provider: Provider,id: String,key: String,custom: CustomProvider? = null): Request {
        if(provider.isCustom) return custom?.takeIf { it.provider == provider }?.request(id,key) ?: throw TranscriptException(Failure.INVALID)
        if(Video.parse(id) != id) throw TranscriptException(Failure.INVALID)
        if(provider.requiresKey && !validApiKey(key)) throw TranscriptException(Failure.KEY)
        val json = "application/json; charset=utf-8".toMediaType()
        val builder = Request.Builder()
        when(provider) {
            Provider.TUBE -> builder.url("https://yt-to-text.com/api/v1/Subtitles").header("Accept","application/json").header("x-app-version","1").header("x-source","tubetranscript").header("User-Agent","YouTubeTranscriptMobile/1.0").post(JSONObject().put("video_id",id).toString().toRequestBody(json))
            Provider.AI -> builder.url("https://youtube-transcript.ai/transcript/$id.txt").header("Authorization","Bearer $key")
            Provider.FREE -> builder.url(HttpUrl.Builder().scheme("https").host("api.freetranscriptapi.com").addPathSegments("v1/transcript").addQueryParameter("video_url",id).addQueryParameter("format","json").build()).header("Accept","application/json")
            Provider.DATATOLL -> builder.url(HttpUrl.Builder().scheme("https").host("datatoll.app").addPathSegments("v1/extract/youtube-transcript-intel").addQueryParameter("video",id).addQueryParameter("max_videos","1").build()).header("Accept","application/json")
            Provider.TRANSCRIPTION -> builder.url(HttpUrl.Builder().scheme("https").host("youtubetotranscription.com").addPathSegments("api/transcript").addQueryParameter("v",id).build()).header("Accept","application/json")
            Provider.TRANSCRIBE -> builder.url("https://transcribeyoutube.com/api/transcript").header("Accept","application/json").post(JSONObject().put("url",Video.url(id)).put("lang","auto").toString().toRequestBody(json))
            Provider.DIGUARDIA -> builder.url("https://youtube2text.diguardia.org/api/transcript").header("Accept","application/json").post(JSONObject().put("url",Video.url(id)).put("lang","en").toString().toRequestBody(json))
            Provider.CLEAN -> builder.url("https://cleantranscript.com/transcript/$id.txt").header("Accept","text/plain")
            Provider.NOTE -> builder.url(HttpUrl.Builder().scheme("https").host("transcriptnote.com").addPathSegments("api/transcript").addQueryParameter("url",Video.url(id)).addQueryParameter("lang","").build()).header("Accept","application/json")
            Provider.CO -> builder.url("https://yt-transcript-worker.info-3dproductlab.workers.dev/api/transcript").header("Accept","application/json").post(JSONObject().put("url",Video.url(id)).toString().toRequestBody(json))
            Provider.YOUTU -> builder.url("https://yoututranscript.com/transcript/$id").header("Accept","text/html")
            Provider.SCRIBECUE -> builder.url(HttpUrl.Builder().scheme("https").host("scribecue.com").addPathSegments("api/transcript/").addQueryParameter("v",id).build()).header("Accept","application/json")
            Provider.CHATZAM -> builder.url("https://chatzam.com/api/transcript").header("Accept","application/json").post(JSONObject().put("url",Video.url(id)).put("lang","en").toString().toRequestBody(json))
            Provider.TUBESCRIBE -> builder.url(HttpUrl.Builder().scheme("https").host("tubescribeai.com").addPathSegments("api/transcript").addQueryParameter("v",id).build()).header("Accept","application/json")
            Provider.YTTOOLS -> builder.url(HttpUrl.Builder().scheme("https").host("yttools.pro").addPathSegments("api/youtube/transcript").addQueryParameter("v",id).build()).header("Accept","application/json")
            Provider.TRANSCRIPTWEB -> builder.url(HttpUrl.Builder().scheme("https").host("transcriptyoutube.com").addPathSegment("watch").addQueryParameter("v",id).build()).header("Accept","text/html")
            Provider.COPYARCHIVE -> builder.url("https://copyyoutubetranscript.com/transcript/$id/download/srt/").header("Accept","text/plain, application/x-subrip")
            Provider.YT -> builder.url("https://yttranscript.ai/api/v1/transcripts").header("Authorization","Bearer $key").post(JSONObject().put("ids",JSONArray().put(id)).toString().toRequestBody(json))
            else -> throw TranscriptException(Failure.INVALID)
        }
        return builder.build()
    }
    // Public metadata only. Never include a transcript provider key or cookies.
    private val metadataHttp = this.http.newBuilder().callTimeout(5,TimeUnit.SECONDS).build()
    suspend fun title(id: String): String? = suspendCancellableCoroutine { continuation ->
        if (Video.parse(id) != id) { continuation.resume(null); return@suspendCancellableCoroutine }
        val url = HttpUrl.Builder().scheme("https").host("www.youtube.com").addPathSegment("oembed")
            .addQueryParameter("url",Video.url(id)).addQueryParameter("format","json").build()
        val call = metadataHttp.newCall(Request.Builder().url(url).header("Accept","application/json").build())
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call,e: IOException) { if(continuation.isActive) continuation.resume(null) }
            override fun onResponse(call: Call,response: Response) {
                val title = runCatching {
                    response.use {
                        val body = it.body ?: return@use null
                        if (!it.isSuccessful || body.contentLength() > 65536 || body.source().request(65537)) return@use null
                        parseVideoTitle(body.string(),id)
                    }
                }.getOrNull()
                if(continuation.isActive) continuation.resume(title)
            }
        })
    }

    suspend fun get(provider: Provider,id: String,key: String,timeoutSeconds: Long = 90,custom: CustomProvider? = null): Transcript = suspendCancellableCoroutine { continuation ->
        require(timeoutSeconds in 1..MAX_PROVIDER_TIMEOUT_SECONDS)
        val request=try { request(provider,id,key,custom) } catch(e: Exception) { continuation.resumeWithException(e); return@suspendCancellableCoroutine }
        val cooldown=cooldowns[provider]
        if(cooldown!=null && cooldown.deadline-System.nanoTime()>0) {
            continuation.resumeWithException(TranscriptException(cooldown.reason))
            return@suspendCancellableCoroutine
        }
        if(cooldown!=null) cooldowns.remove(provider,cooldown)
        val call = http.newCall(request)
        call.timeout().timeout(timeoutSeconds,TimeUnit.SECONDS)
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object: Callback {
            override fun onFailure(call: Call,e: IOException) {
                if(continuation.isActive) continuation.resumeWithException(TranscriptException(networkFailure(e)))
            }
            override fun onResponse(call: Call,response: Response) {
                try {
                    val result = response.use {
                        if(it.code==429) {
                            // Record header/default immediately, before reading a possibly stalled error body.
                            recordCooldown(provider,it,Failure.QUOTA)
                            val retry=runCatching { quotaFromBody(it.peekBody(8192).string()) }.getOrNull()
                            if(retry!=null) recordCooldown(provider,it,Failure.QUOTA,retry)
                        } else if(it.code==503 && it.header("Retry-After")!=null) {
                            recordCooldown(provider,it,Failure.UNAVAILABLE)
                        }
                        if(it.code != 200) throw TranscriptException(when(it.code) {
                            401,403 -> Failure.AUTH; 402 -> Failure.PAYMENT; 404,206 -> Failure.MISSING; 429 -> Failure.QUOTA
                            else -> Failure.UNAVAILABLE
                        })
                        val body = it.body ?: throw TranscriptException(Failure.RESPONSE)
                        if (body.contentLength() > 8L * 1024 * 1024) throw TranscriptException(Failure.RESPONSE)
                        val source = body.source()
                        if(source.request(8L*1024*1024+1)) throw TranscriptException(Failure.RESPONSE)
                        val bytes = source.readByteArray()
                        val text = try {
                            Charsets.UTF_8.newDecoder()
                                .onMalformedInput(CodingErrorAction.REPORT)
                                .onUnmappableCharacter(CodingErrorAction.REPORT)
                                .decode(ByteBuffer.wrap(bytes)).toString().trimStart('\uFEFF')
                        } catch (_: java.nio.charset.CharacterCodingException) {
                            throw TranscriptException(Failure.RESPONSE)
                        }
                        try {
                            if(custom!=null && provider.isCustom) {
                                try { custom.parse(id,text,body.contentType()?.toString()) { if(call.isCanceled()) throw IOException("Cancelled") } }
                                catch(e: org.json.JSONException) { throw TranscriptException(Failure.RESPONSE) }
                            }
                            else Formats.parse(provider,id,text) { if (call.isCanceled()) throw IOException("Cancelled") }
                        } catch(e: TranscriptException) {
                            if(e.reason==Failure.QUOTA) recordCooldown(provider,it,Failure.QUOTA,quotaFromBody(text))
                            throw e
                        }
                    }
                    if(continuation.isActive) continuation.resume(result)
                } catch(e: Exception) {
                    if(continuation.isActive) continuation.resumeWithException(if(e is TranscriptException) e else TranscriptException(if(e is IOException) networkFailure(e) else Failure.NETWORK))
                }
            }
        })
    }
}
