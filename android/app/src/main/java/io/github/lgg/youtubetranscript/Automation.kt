package io.github.lgg.youtubetranscript

import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Locale
import org.json.JSONObject

internal enum class AutomationFormat { TEXT, TIMED, JSON }
internal enum class AutomationStatus { SUCCESS, ERROR, CANCEL }
internal data class AutomationRequest(
    val video: String,
    val auto: Boolean? = null,
    val copy: Boolean? = null,
    val format: AutomationFormat = AutomationFormat.TEXT,
    val provider: String? = null,
    val profile: String? = null,
    val timeout: Int? = null,
    val saveHistory: Boolean? = null,
    val requestId: String? = null,
    val returnFocus: Boolean? = null,
    val success: String? = null,
    val error: String? = null,
    val cancel: String? = null
) {
    val hasCallbacks get() = success != null || error != null || cancel != null
    fun accepts(item: Transcript): Boolean = item.id==video && (format!=AutomationFormat.TIMED || !item.timed.isNullOrBlank())
    fun render(item: Transcript): String {
        require(item.id == video)
        return when(format) {
            AutomationFormat.TEXT -> item.plain
            AutomationFormat.TIMED -> item.timed ?: throw TranscriptException(Failure.MISSING)
            AutomationFormat.JSON -> JSONObject().put("video_id",item.id)
                .put("provider",item.provider.label).put("title",item.displayTitle)
                .put("text",item.plain).put("timed",item.timed ?: JSONObject.NULL)
                .put("language",item.language ?: JSONObject.NULL)
                .put("request_id",requestId ?: JSONObject.NULL).toString()
        }
    }

    /** Returns null for oversized results. The caller must authorize the original
     * destination and offer a full-text fallback; this function never opens URLs. */
    fun callbackUrl(status: AutomationStatus, payload: String = "", clipboard: Boolean = false): String? {
        val target=when(status) {
            AutomationStatus.SUCCESS -> success
            AutomationStatus.ERROR -> error
            AutomationStatus.CANCEL -> cancel
        } ?: return null
        return runCatching {
            val uri=URI(checkedCallback(target))
            val params=mutableListOf("status" to status.name.lowercase(Locale.ROOT))
            requestId?.let { params.add("request_id" to it) }
            if(status==AutomationStatus.SUCCESS) params.add(if(clipboard) "transport" to "clipboard" else "result" to payload)
            if(status==AutomationStatus.ERROR) params.add("error" to payload)
            val added=params.joinToString("&") { (k,v) -> encode(k)+"="+encode(v) }
            val sep=if(uri.rawQuery.isNullOrEmpty()) (if(uri.rawQuery==null) "?" else "") else "&"
            (target+sep+added).takeIf { it.length<=MAX_CALLBACK_URL }
        }.getOrNull()
    }

    companion object {
        const val MAX_CALLBACK_URL = 8192
        private val keys=setOf("url","auto","copy","format","timestamps","provider","profile","timeout","save_history","request_id","return_focus","x-success","x-error","x-cancel","callback")
        private val idPattern=Regex("[A-Za-z0-9._-]{1,80}")
        private val reserved=setOf("result","error","request_id","status","transport")
        private val forbiddenSchemes=setOf("http","https","file","content","javascript","data","intent","youtubetranscript","tel","sms","mailto")
        private fun decode(raw: String): String = URLDecoder.decode(raw.replace("+","%2B"),"UTF-8")
        private fun encode(raw: String): String = URLEncoder.encode(raw,"UTF-8").replace("+","%20")
        private fun bool(value: String): Boolean = when(value) { "1","true" -> true; "0","false" -> false; else -> error("Invalid boolean") }
        private fun identifier(value: String): String {
            require(value.isNotBlank() && value.length<=100 && value.none { Character.isISOControl(it) })
            return value
        }
        private fun checkedCallback(value: String): String {
            require(value.length in 1..2048 && value.none { Character.isISOControl(it) })
            val uri=URI(value)
            val scheme=uri.scheme?.lowercase(Locale.ROOT) ?: error("Missing scheme")
            require(scheme !in forbiddenSchemes && !uri.isOpaque && !uri.host.isNullOrBlank() &&
                uri.userInfo==null && uri.port==-1 && uri.fragment==null)
            val names=uri.rawQuery?.takeIf { it.isNotEmpty() }?.split('&')?.map { decode(it.substringBefore('=')) }.orEmpty()
            require(names.distinct()==names && names.none { it in reserved })
            return value
        }
        fun parseExternal(raw: String): AutomationRequest? {
            if(raw.length !in 1..32768) return null
            return if(raw.startsWith("youtubetranscript:",ignoreCase=true)) parse(raw) else Video.parse(raw)?.let { AutomationRequest(it) }
        }
        fun parse(link: String): AutomationRequest? = runCatching {
            require(link.length in 1..32768)
            val uri=URI(link)
            require(uri.scheme=="youtubetranscript" && uri.host=="transcript" && uri.path.isNullOrEmpty() &&
                uri.userInfo==null && uri.port==-1 && uri.fragment==null)
            val parts=uri.rawQuery?.split('&') ?: error("Missing query")
            val values=linkedMapOf<String,String>()
            for(part in parts) {
                require('=' in part)
                val key=decode(part.substringBefore('='))
                val value=decode(part.substringAfter('='))
                require(key in keys && !values.containsKey(key) && '\u0000' !in value &&
                    (key=="url" || value.none { Character.isISOControl(it) }))
                values[key]=value
            }
            val video=Video.parse(values["url"] ?: error("Missing video")) ?: error("Invalid video")
            val timed=values["timestamps"]?.let(::bool)
            val format=when(values["format"]) {
                null -> if(timed==true) AutomationFormat.TIMED else AutomationFormat.TEXT
                "text","txt" -> AutomationFormat.TEXT
                "timed" -> AutomationFormat.TIMED
                "json" -> AutomationFormat.JSON
                else -> error("Unsupported format")
            }
            require(timed==null || format==AutomationFormat.JSON || timed==(format==AutomationFormat.TIMED))
            require(!(values.containsKey("provider") && values.containsKey("profile")))
            require(!(values.containsKey("callback") && values.containsKey("x-success")))
            AutomationRequest(video,values["auto"]?.let(::bool),values["copy"]?.let(::bool),format,
                values["provider"]?.let(::identifier),values["profile"]?.let(::identifier),
                values["timeout"]?.let { it.toInt().also { n -> require(n in 1..900) } },
                values["save_history"]?.let(::bool),values["request_id"]?.also { require(idPattern.matches(it)) },
                values["return_focus"]?.let(::bool),
                (values["x-success"] ?: values["callback"])?.let(::checkedCallback),
                values["x-error"]?.let(::checkedCallback),values["x-cancel"]?.let(::checkedCallback))
        }.getOrNull()
    }
}
