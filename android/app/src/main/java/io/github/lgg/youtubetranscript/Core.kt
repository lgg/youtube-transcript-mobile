package io.github.lgg.youtubetranscript

import java.net.URI
import java.net.URLDecoder
import java.util.Locale
import org.json.JSONObject

enum class Provider(val label: String, val requiresKey: Boolean, val website: String) {
    TUBE("TubeTranscript.com", false, "https://tubetranscript.com"),
    AI("YouTube Transcript AI", true, "https://youtube-transcript.ai"),
    YT("YTTranscript.ai", true, "https://yttranscript.ai"),
    FREE("FreeTranscriptAPI", false, "https://freetranscriptapi.com")
}
data class Transcript(val id: String, val provider: Provider, val title: String, val plain: String, val timed: String?, val created: Long = System.currentTimeMillis())
enum class Failure { INVALID, KEY, KEY_STORAGE, NETWORK, RESPONSE, AUTH, QUOTA, PAYMENT, MISSING, UNAVAILABLE, TIMEOUT, EXHAUSTED }
class TranscriptException(val reason: Failure): Exception()

internal fun validApiKey(value: String): Boolean = value.isNotEmpty() && value.length <= 4096 && value.all { it.code in 33..126 }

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
    fun url(id: String): String {
        require(idPattern.matches(id))
        return "https://www.youtube.com/watch?v=$id"
    }
}

internal fun transcriptFileName(id: String, timed: Boolean): String {
    require(Video.parse(id) == id)
    return "YouTube-$id" + (if (timed) "-timed" else "") + ".txt"
}

internal fun filterHistory(items: List<Transcript>, query: String): List<Transcript> {
    val term = query.trim()
    if (term.isEmpty()) return items
    return items.filter { item ->
        item.title.contains(term, ignoreCase = true) ||
            item.id.contains(term, ignoreCase = true) ||
            item.provider.label.contains(term, ignoreCase = true) ||
            item.plain.contains(term, ignoreCase = true)
    }
}

internal fun normalizedVideoTitle(value: String?, id: String): String? =
    value?.filterNot { Character.isISOControl(it) || Character.getType(it) == Character.FORMAT.toInt() }
        ?.trim()?.take(500)?.let { if (it.lastOrNull()?.isHighSurrogate() == true) it.dropLast(1) else it }
        ?.takeIf { it.isNotBlank() && it != id }

internal fun knownVideoTitle(items: List<Transcript>, id: String): String? =
    items.firstNotNullOfOrNull { if(it.id == id) normalizedVideoTitle(it.title,id) else null }

internal fun applyKnownTitle(items: List<Transcript>, id: String, title: String): List<Transcript> =
    items.map { if(it.id == id && normalizedVideoTitle(it.title,id) == null) it.copy(title=title) else it }

internal fun parseVideoTitle(body: String, id: String): String? =
    runCatching { normalizedVideoTitle(JSONObject(body).opt("title") as? String,id) }.getOrNull()

internal val timestampPrefix = Regex("""^\[\d+:\d{2}(?::\d{2})?(?:\.\d{3})?]""", RegexOption.MULTILINE)

object Formats {
    private val paragraph = Regex("^\\[\\d+:\\d{2}(?::\\d{2})?\\][ \\t]+(?=\\S)")
    private fun bad(): Nothing = throw TranscriptException(Failure.RESPONSE)
    private fun checkText(value: String): String = value.takeIf { it.isNotBlank() && it.length <= 1_000_000 } ?: bad()
    private fun append(output: StringBuilder, value: String, separator: String) {
        if (output.length.toLong() + value.length + (if (output.isEmpty()) 0 else separator.length) > 1_000_000) bad()
        if (output.isNotEmpty()) output.append(separator)
        output.append(value)
    }
    private fun markdownSeconds(line: String): Double? {
        val fields = line.substringBefore(']').removePrefix("[").split(':').map { it.toLongOrNull() ?: return null }
        if (fields.size !in 2..3 || fields.last() !in 0L..59L || (fields.size == 3 && fields[1] !in 0L..59L)) return null
        val seconds = fields.fold(0.0) { total, part -> total * 60 + part }
        return seconds.takeIf(::validTime)
    }
    private fun validTime(s: Double) = s.isFinite() && s >= 0 && s <= 315360000
    private fun stamp(s: Double): String {
        val ms = Math.round(s * 1000)
        return String.format(Locale.ROOT, "[%02d:%02d:%02d.%03d]", ms/3600000, ms/60000%60, ms/1000%60, ms%1000)
    }
    fun parse(provider: Provider, id: String, body: String, checkCancelled: () -> Unit = {}): Transcript {
        if (Video.parse(id) != id) throw TranscriptException(Failure.INVALID)
        try {
            return when(provider) {
                Provider.AI -> {
                    val lines = body.trimStart('\uFEFF').lines()
                    if (!lines.first().startsWith("# Transcript:") || lines.take(12).none { it == "Source video: "+Video.url(id) }) bad()
                    val first = lines.indexOfFirst { paragraph.containsMatchIn(it) }
                    if(first < 0) bad()
                    val captions = lines.drop(first)
                    var previous = -1.0
                    var hasTimes = true
                    val plain = StringBuilder()
                    val timed = StringBuilder()
                    for (line in captions) {
                        checkCancelled()
                        if (paragraph.containsMatchIn(line)) {
                            val start = markdownSeconds(line)
                            if (start == null || start < previous) hasTimes = false
                            else previous = start
                        }
                        append(plain, line.replaceFirst(paragraph, ""), "\n")
                        if (hasTimes && timed.length.toLong() + line.length + 1 <= 1_000_000) append(timed, line, "\n")
                        else hasTimes = false
                    }
                    Transcript(id, provider, normalizedVideoTitle(lines.first().substringAfter(":"),id).orEmpty(), checkText(plain.toString().trim()), if (hasTimes) checkText(timed.toString().trim()) else null)
                }
                Provider.TUBE -> {
                    val root = JSONObject(body)
                    if(root.optString("status") != "READY" || (!root.isNull("videoID") && ((root.opt("videoID") as? String)?.let { it.isNotEmpty() && it != id } != false))) bad()
                    val segments = root.getJSONObject("data").getJSONArray("transcripts")
                    var previous = -1.0
                    var hasTimes = true
                    val plain = StringBuilder(); val timed = StringBuilder()
                    for(i in 0 until segments.length()) {
                        checkCancelled()
                        val seg = segments.getJSONObject(i)
                        val start = seg.getDouble("s"); val end = seg.getDouble("e")
                        if(!validTime(start) || !validTime(end) || start < previous || end < start) bad()
                        previous = start
                        val value = (seg.get("t") as? String ?: bad()).trim()
                        if (value.isNotEmpty()) {
                            append(plain, value, " ")
                            val line = stamp(start) + " " + value
                            if (hasTimes && timed.length.toLong() + line.length + 1 <= 1_000_000) append(timed, line, "\n")
                            else hasTimes = false
                        }
                    }
                    Transcript(id,provider,normalizedVideoTitle(root.opt("title") as? String,id) ?: normalizedVideoTitle(root.optJSONObject("data")?.opt("title") as? String,id).orEmpty(),checkText(plain.toString()),if (hasTimes) checkText(timed.toString()) else null)
                }
                Provider.FREE -> {
                    val root = JSONObject(body)
                    if (root.has("videoId") && root.opt("videoId") != id) bad()
                    if (root.has("video_id") && root.opt("video_id") != id) bad()
                    if (root.optBoolean("truncated", false) || root.optBoolean("partial", false)) bad()
                    val segments = root.getJSONArray("transcript")
                    val plain = StringBuilder(); val timed = StringBuilder()
                    var previous = -1.0; var hasTimes = true
                    for (i in 0 until segments.length()) {
                        checkCancelled()
                        val seg = segments.getJSONObject(i)
                        val value = (seg.get("text") as? String ?: bad()).trim()
                        if (value.isEmpty()) continue
                        append(plain,value,"\n")
                        val start = (seg.opt("start") as? Number)?.toDouble()
                        val duration = (seg.opt("duration") as? Number)?.toDouble()
                        if (start == null || !validTime(start) || start < previous ||
                            duration == null || !validTime(duration)) hasTimes = false
                        else if (hasTimes) {
                            previous = start
                            val line = stamp(start) + " " + value
                            if (timed.length.toLong() + line.length + 1 <= 1_000_000) append(timed,line,"\n")
                            else hasTimes = false
                        }
                    }
                    Transcript(id,provider,normalizedVideoTitle(root.opt("title") as? String,id).orEmpty(),checkText(plain.toString()),if(hasTimes) checkText(timed.toString()) else null)
                }
                Provider.YT -> {
                    val root = JSONObject(body)
                    if(root.opt("success") != true) bad()
                    val data = root.getJSONArray("data")
                    val matches = (0 until data.length()).mapNotNull { data.optJSONObject(it) }.filter { it.opt("videoId") == id }
                    val entry = matches.singleOrNull() ?: bad()
                    val segments = entry.getJSONArray("transcript")
                    val plain = StringBuilder(); val timed = StringBuilder()
                    var previous = -1.0; var hasTimes = true
                    for(i in 0 until segments.length()) {
                        checkCancelled()
                        val seg = segments.getJSONObject(i)
                        val value = (seg.get("text") as? String ?: bad()).trim()
                        if(value.isEmpty()) continue
                        append(plain,value,"\n")
                        val offset = (seg.opt("offset") as? Number)?.toDouble()
                        if(offset == null || !validTime(offset) || offset < previous) hasTimes = false
                        else if(hasTimes) {
                            previous = offset
                            val line = stamp(offset) + " " + value
                            if (timed.length.toLong() + line.length + 1 <= 1_000_000) append(timed,line,"\n")
                            else hasTimes = false
                        }
                    }
                    Transcript(id,provider,normalizedVideoTitle(entry.opt("title") as? String,id).orEmpty(),checkText(plain.toString()),if(hasTimes) checkText(timed.toString()) else null)
                }
            }
        } catch(e: TranscriptException) { throw e } catch(e: Exception) { bad() }
    }
}
