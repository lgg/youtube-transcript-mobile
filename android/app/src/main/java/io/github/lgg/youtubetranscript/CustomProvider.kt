package io.github.lgg.youtubetranscript

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.util.UUID
import java.util.Locale

data class CustomProvider(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "",
    val endpoint: String = "",
    val method: String = "GET",
    val parameter: String = "url",
    val sendId: Boolean = false,
    val format: String = "json",
    val responsePath: String = "transcript",
    val textField: String = "text",
    val startField: String = "start",
    val authHeader: String = "",
    val bearer: Boolean = true
) {
    val provider get() = Provider.custom(this)
    private fun invalid(): Nothing = throw TranscriptException(Failure.INVALID)
    private fun malformed(): Nothing = throw TranscriptException(Failure.RESPONSE)

    fun request(video: String, key: String): Request {
        if (Video.parse(video) != video || name.isBlank() || name.length > 80 || endpoint.length > 2048 ||
            runCatching { UUID.fromString(id).toString() == id }.getOrDefault(false).not() ||
            method !in listOf("GET","POST") || format !in listOf("json","text") ||
            !parameter.matches(Regex("[A-Za-z0-9_.-]{1,80}")) ||
            listOf(responsePath,textField,startField).any { it.length > 160 }) invalid()
        val url = endpoint.toHttpUrlOrNull() ?: invalid()
        // Android's default network security policy rejects cleartext. Do not weaken it globally.
        if (url.scheme != "https" || url.username.isNotEmpty() || url.password.isNotEmpty() || url.fragment != null) invalid()
        val value = if(sendId) video else Video.url(video)
        val builder = Request.Builder().header("Accept", if(format=="json") "application/json" else "text/plain")
        if (method=="GET") builder.url(url.newBuilder().setQueryParameter(parameter,value).build())
        else builder.url(url).post(JSONObject().put(parameter,value).toString().toRequestBody("application/json".toMediaType()))
        if(authHeader.isNotEmpty()) {
            if(!authHeader.matches(Regex("[A-Za-z0-9-]{1,80}")) || authHeader.lowercase(Locale.ROOT) in
                setOf("host","content-length","content-type","accept","connection","transfer-encoding","cookie")) invalid()
            if(!validApiKey(key)) throw TranscriptException(Failure.KEY)
            builder.header(authHeader,if(bearer) "Bearer $key" else key)
        }
        return builder.build()
    }

    fun parse(video: String, body: String, mime: String?, cancel: () -> Unit = {}): Transcript {
        if(body.length > 8*1024*1024 || '\u0000' in body) malformed()
        fun clean(value: String): String = value.trim().takeIf { it.isNotBlank() && it.length <= 1_000_000 && '\u0000' !in it } ?: malformed()
        var title = video
        var language: String? = null
        var timed: String? = null
        var timingUnverified=false
        val plain = if(format == "text") {
            if(mime?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT) != "text/plain") malformed()
            clean(body)
        } else {
            val parser = JSONTokener(body)
            var value: Any = parser.nextValue()
            if(parser.nextClean() != '\u0000') malformed()
            if(value is JSONObject) {
                val root = value
                if(listOf("partial","truncated","incomplete","preview").any { root.opt(it)==true } ||
                    listOf("success","ok").any { root.has(it) && root.opt(it)!=true } ||
                    (!root.isNull("error") && root.opt("error") != false && root.optString("error").isNotBlank())) malformed()
                for(field in listOf("videoId","video_id","videoID")) if(!root.isNull(field) && root.opt(field)!=video) malformed()
                title = normalizedVideoTitle(root.opt("title") as? String,video) ?: video
                language = captionLanguage(root.opt("language")) ?: captionLanguage(root.opt("lang"))
            }
            if(responsePath.isNotEmpty()) for(part in responsePath.split('.')) {
                value = (value as? JSONObject)?.opt(part) ?: malformed()
            }
            when(val result = value) {
                is String -> clean(result)
                is JSONArray -> {
                    if(result.length()==0) malformed()
                    val lines=StringBuilder(); val stamps=StringBuilder()
                    var last=-1.0; var complete=true
                    for(i in 0 until result.length()) {
                        cancel()
                        val row=result.optJSONObject(i) ?: malformed()
                        val text=clean(row.opt(textField) as? String ?: malformed())
                        if(lines.length.toLong()+text.length+1>1_000_001) malformed()
                        if(lines.isNotEmpty()) lines.append('\n')
                        lines.append(text)
                        val raw=row.opt(startField)
                        if(raw!=null && raw!=JSONObject.NULL) timingUnverified=true
                        val start=(raw as? Number)?.toDouble()
                        if(complete && start!=null && start.isFinite() && start in 0.0..315360000.0 && start>=last) {
                            last=start
                            val ms=kotlin.math.round(start*1000).toLong()
                            val line=String.format(Locale.ROOT,"[%02d:%02d:%02d.%03d] %s",ms/3600000,ms/60000%60,ms/1000%60,ms%1000,text)
                            if(stamps.length.toLong()+line.length+1<=1_000_001) {
                                if(stamps.isNotEmpty()) stamps.append('\n')
                                stamps.append(line)
                            } else complete=false
                        } else complete=false
                    }
                    if(complete) timed=clean(stamps.toString())
                    clean(lines.toString())
                }
                else -> malformed()
            }
        }
        val split=if(timed==null) splitTimestampedText(plain) else null
        val normalizedPlain=split?.first ?: plain
        val normalizedTimed=split?.second ?: timed
        val ambiguous=normalizedTimed==null && (timingUnverified || Regex("\\d{1,7}:\\d{2}").containsMatchIn(plain))
        return Transcript(video,provider,title,normalizedPlain,normalizedTimed,language=language,timingAbsent=normalizedTimed==null && !ambiguous)
    }

    fun encode(): JSONObject = JSONObject().put("id",id).put("name",name).put("endpoint",endpoint)
        .put("method",method).put("parameter",parameter).put("sendId",sendId).put("format",format)
        .put("responsePath",responsePath).put("textField",textField).put("startField",startField)
        .put("authHeader",authHeader).put("bearer",bearer)

    companion object {
        fun decode(obj: JSONObject) = CustomProvider(obj.getString("id"),obj.getString("name"),obj.getString("endpoint"),
            obj.getString("method"),obj.getString("parameter"),obj.getBoolean("sendId"),obj.getString("format"),
            obj.getString("responsePath"),obj.getString("textField"),obj.getString("startField"),obj.getString("authHeader"),obj.getBoolean("bearer"))
    }
}
