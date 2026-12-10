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
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class ProviderClient(private val http: OkHttpClient = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false).callTimeout(90,TimeUnit.SECONDS).build()) {
    internal fun request(provider: Provider,id: String,key: String): Request {
        if(Video.parse(id) != id) throw TranscriptException(Failure.INVALID)
        if(provider.requiresKey && !validApiKey(key)) throw TranscriptException(Failure.KEY)
        val json = "application/json; charset=utf-8".toMediaType()
        val builder = Request.Builder()
        when(provider) {
            Provider.TUBE -> builder.url("https://yt-to-text.com/api/v1/Subtitles").header("Accept","application/json").header("x-app-version","1").header("x-source","tubetranscript").header("User-Agent","YouTubeTranscriptMobile/1.0").post(JSONObject().put("video_id",id).toString().toRequestBody(json))
            Provider.AI -> builder.url("https://youtube-transcript.ai/transcript/$id.txt").header("Authorization","Bearer $key")
            Provider.YT -> builder.url("https://yttranscript.ai/api/v1/transcripts").header("Authorization","Bearer $key").post(JSONObject().put("ids",JSONArray().put(id)).toString().toRequestBody(json))
        }
        return builder.build()
    }
    suspend fun get(provider: Provider,id: String,key: String): Transcript = suspendCancellableCoroutine { continuation ->
        val call = http.newCall(request(provider,id,key))
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object: Callback {
            override fun onFailure(call: Call,e: IOException) {
                if(continuation.isActive) continuation.resumeWithException(TranscriptException(Failure.NETWORK))
            }
            override fun onResponse(call: Call,response: Response) {
                try {
                    val result = response.use {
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
                        Formats.parse(provider,id,text) { if (call.isCanceled()) throw IOException("Cancelled") }
                    }
                    if(continuation.isActive) continuation.resume(result)
                } catch(e: Exception) {
                    if(continuation.isActive) continuation.resumeWithException(if(e is TranscriptException) e else TranscriptException(Failure.NETWORK))
                }
            }
        })
    }
}
