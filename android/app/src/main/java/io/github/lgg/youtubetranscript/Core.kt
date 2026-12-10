package io.github.lgg.youtubetranscript

import java.net.URI
import java.net.URLDecoder
import java.util.Locale
import org.json.JSONObject

enum class Provider(val label: String, val requiresKey: Boolean) {
    TUBE("TubeTranscript.com", false), AI("YouTube Transcript AI", true), YT("YTTranscript.ai", true)
}
data class Transcript(val id: String, val provider: Provider, val title: String, val plain: String, val timed: String?, val created: Long = System.currentTimeMillis())
enum class Failure { INVALID, KEY, NETWORK, RESPONSE, AUTH, QUOTA, PAYMENT, MISSING, UNAVAILABLE }
class TranscriptException(val reason: Failure): Exception()

object Video {
    private val idPattern = Regex("[A-Za-z0-9_-]{11}")
    private val urls = Regex("https?://[^\\s<>\"']+", RegexOption.IGNORE_CASE)
    fun parse(input: String): String? {
        val text = input.trim()
        if (idPattern.matches(text)) return text
        for (match in urls.findAll(text.take(32768))) {
            val uri = runCatching { URI(match.value.trimEnd('.', ',', ')', ']', '}', '!')) }.getOrNull() ?: continue
            if (uri.userInfo != null || uri.port != -1) continue
            val host = uri.host?.lowercase(Locale.ROOT) ?: continue
            val path = uri.path.orEmpty().trim('/').split('/')
            val candidate = when {
                host == "youtu.be" && path.size == 1 -> path[0]
                host in setOf("youtube.com","www.youtube.com","m.youtube.com","music.youtube.com") -> when {
                    path == listOf("watch") -> uri.rawQuery?.split('&')?.firstOrNull { it.startsWith("v=") }?.substringAfter('=')?.let { runCatching { URLDecoder.decode(it,"UTF-8") }.getOrNull() }
                    path.size == 2 && path[0] in setOf("shorts","live","embed","v") -> path[1]
                    else -> null
                }
                else -> null
            }
            if (candidate != null && idPattern.matches(candidate)) return candidate
        }
        return null
    }
    fun url(id: String) = "https://www.youtube.com/watch?v=$id"
}

object Formats {
    private val paragraph = Regex("^\\[\\d+:\\d{2}(?::\\d{2})?\\][ \\t]+(?=\\S)")
    private fun bad(): Nothing = throw TranscriptException(Failure.RESPONSE)
    private fun checkText(value: String): String = value.takeIf { it.isNotBlank() && it.length <= 1_000_000 } ?: bad()
    private fun validTime(s: Double) = s.isFinite() && s >= 0 && s <= 315360000
    private fun stamp(s: Double): String {
        val ms = Math.round(s * 1000)
        return String.format(Locale.ROOT, "[%02d:%02d:%02d.%03d]", ms/3600000, ms/60000%60, ms/1000%60, ms%1000)
    }
    fun parse(provider: Provider, id: String, body: String): Transcript {
        try {
            return when(provider) {
                Provider.AI -> {
                    val lines = body.trimStart('\uFEFF').lines()
                    if (!lines.first().startsWith("# Transcript:") || lines.take(12).none { it == "Source video: "+Video.url(id) }) bad()
                    val first = lines.indexOfFirst { paragraph.containsMatchIn(it) }
                    if(first < 0) bad()
                    val captions = lines.drop(first)
                    Transcript(id, provider, lines.first().substringAfter(":").trim(), checkText(captions.joinToString("\n") { it.replaceFirst(paragraph,"") }.trim()), checkText(captions.joinToString("\n").trim()))
                }
                Provider.TUBE -> {
                    val root = JSONObject(body)
                    if(root.optString("status") != "READY" || (!root.isNull("videoID") && ((root.opt("videoID") as? String)?.let { it.isNotEmpty() && it != id } != false))) bad()
                    val segments = root.getJSONObject("data").getJSONArray("transcripts")
                    var previous = -1.0
                    val plain = mutableListOf<String>(); val timed = mutableListOf<String>()
                    for(i in 0 until segments.length()) {
                        val seg = segments.getJSONObject(i)
                        val start = seg.getDouble("s"); val end = seg.getDouble("e")
                        if(!validTime(start) || !validTime(end) || start < previous || end < start) bad()
                        previous = start
                        val value = (seg.get("t") as? String ?: bad()).trim()
                        if(value.isNotEmpty()) { plain += value; timed += stamp(start)+" "+value }
                    }
                    Transcript(id,provider,root.optString("title",""),checkText(plain.joinToString(" ")),checkText(timed.joinToString("\n")))
                }
                Provider.YT -> {
                    val root = JSONObject(body)
                    if(root.opt("success") != true) bad()
                    val data = root.getJSONArray("data")
                    val matches = (0 until data.length()).map { data.getJSONObject(it) }.filter { it.optString("videoId") == id }
                    val entry = matches.singleOrNull() ?: bad()
                    val segments = entry.getJSONArray("transcript")
                    val plain = mutableListOf<String>(); val timed = mutableListOf<String>()
                    var previous = -1.0; var hasTimes = true
                    for(i in 0 until segments.length()) {
                        val seg = segments.getJSONObject(i)
                        val value = (seg.get("text") as? String ?: bad()).trim()
                        if(value.isEmpty()) continue
                        plain += value
                        val offset = (seg.opt("offset") as? Number)?.toDouble()
                        if(offset == null || !validTime(offset) || offset < previous) hasTimes = false
                        else { previous = offset; timed += stamp(offset)+" "+value }
                    }
                    Transcript(id,provider,entry.optString("title",""),checkText(plain.joinToString("\n")),if(hasTimes) checkText(timed.joinToString("\n")) else null)
                }
            }
        } catch(e: TranscriptException) { throw e } catch(e: Exception) { bad() }
    }
}
