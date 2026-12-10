package io.github.lgg.youtubetranscript

import java.net.URI
import java.net.URLDecoder
import java.util.Locale
import org.json.JSONObject

enum class Provider(val label: String, val requiresKey: Boolean, val website: String, val probeFailed: Boolean = false) {
    TUBE("TubeTranscript.com", false, "https://tubetranscript.com"),
    AI("YouTube Transcript AI", true, "https://youtube-transcript.ai"),
    YT("YTTranscript.ai", true, "https://yttranscript.ai"),
    FREE("FreeTranscriptAPI", false, "https://freetranscriptapi.com"),
    DATATOLL("DataToll", false, "https://datatoll.app/youtube-transcript", true),
    DIGUARDIA("YouTube2Text", false, "https://youtube2text.diguardia.org/api", true),
    TRANSCRIPTION("YouTubeToTranscription", false, "https://youtubetotranscription.com"),
    TRANSCRIBE("TranscribeYouTube", false, "https://transcribeyoutube.com/api-docs"),
    CLEAN("CleanTranscript", false, "https://cleantranscript.com/mcp"),
    NOTE("TranscriptNote", false, "https://transcriptnote.com"),
    CO("YouTubeTranscript.co", false, "https://youtubetranscript.co"),
    YOUTU("YouTuTranscript", false, "https://yoututranscript.com"),
    SCRIBECUE("ScribeCue", false, "https://scribecue.com"),
    CHATZAM("Chatzam", false, "https://chatzam.com/transcription-youtube"),
    TUBESCRIBE("TubeScribeAI", false, "https://tubescribeai.com"),
    YTTOOLS("YTTools.pro", false, "https://yttools.pro/transcript-extractor"),
    TRANSCRIPTWEB("TranscriptYouTube", false, "https://transcriptyoutube.com"),
    COPYARCHIVE("CopyYouTubeTranscript", false, "https://copyyoutubetranscript.com")
}
data class Transcript(val id: String, val provider: Provider, val title: String, val plain: String, val timed: String?, val created: Long = System.currentTimeMillis(), val language: String? = null)
enum class Failure { INVALID, KEY, KEY_STORAGE, NETWORK, RESPONSE, AUTH, QUOTA, PAYMENT, MISSING, UNAVAILABLE, TIMEOUT, EXHAUSTED }
class TranscriptException(val reason: Failure): Exception()

internal fun captionLanguage(value: Any?): String? =
    (value as? String)?.takeIf { !it.equals("auto",ignoreCase=true) && it.length<=35 && it.matches(Regex("[A-Za-z]{2,8}(?:-[A-Za-z0-9]{1,8})*")) }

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
            item.language?.contains(term, ignoreCase = true) == true ||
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
    private fun checkText(value: String): String = value.takeIf { it.isNotBlank() && it.length <= 1_000_000 && '\u0000' !in it } ?: bad()
    private fun verifyAggregate(result: Transcript, value: Any?): Transcript {
        val aggregate=checkText(value as? String ?: bad())
        fun normalized(s: String) = s.filterNot { it.isWhitespace() || it=='\u00a0' }
        if(normalized(aggregate)!=normalized(result.plain)) bad()
        return result
    }
    private fun append(output: StringBuilder, value: String, separator: String) {
        if ('\u0000' in value || output.length.toLong() + value.length + (if (output.isEmpty()) 0 else separator.length) > 1_000_000) bad()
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
    private fun rejectPartial(root: JSONObject) {
        if (root.optBoolean("truncated",false) || root.optBoolean("partial",false)) bad()
    }
    private fun verifyOptionalIdentity(root: JSONObject,id: String) {
        for (field in listOf("videoId","video_id")) {
            if (root.has(field) && root.opt(field) != id) bad()
        }
    }
    private fun verifyCount(root: JSONObject, field: String, size: Int) {
        if ((root.opt(field) as? Number)?.toDouble() != size.toDouble()) bad()
    }
    private fun standardSegments(provider: Provider,id: String,title: String?,segments: org.json.JSONArray,startField: String,durationField: String,scale: Double,checkCancelled: () -> Unit,language: String? = null): Transcript {
        val plain = StringBuilder(); val timed = StringBuilder()
        var previous = -1.0; var hasTimes = true
        for (i in 0 until segments.length()) {
            checkCancelled()
            val seg = segments.getJSONObject(i)
            val value = (seg.get("text") as? String ?: bad()).trim()
            if (value.isEmpty()) continue
            append(plain,value,"\n")
            val start = (seg.opt(startField) as? Number)?.toDouble()?.div(scale)
            val duration = (seg.opt(durationField) as? Number)?.toDouble()?.div(scale)
            if (start == null || !validTime(start) || start < previous || duration == null || !validTime(duration) || !validTime(start+duration)) hasTimes = false
            else if (hasTimes) {
                previous = start
                val line = stamp(start) + " " + value
                if (timed.length.toLong() + line.length + 1 <= 1_000_000) append(timed,line,"\n")
                else hasTimes = false
            }
        }
        return Transcript(id,provider,normalizedVideoTitle(title,id).orEmpty(),checkText(plain.toString()),if(hasTimes) checkText(timed.toString()) else null,language=language)
    }
    fun parse(provider: Provider, id: String, body: String, checkCancelled: () -> Unit = {}): Transcript {
        if (Video.parse(id) != id) throw TranscriptException(Failure.INVALID)
        try {
            if(body.length>8*1024*1024 || '\u0000' in body) bad()
            return when(provider) {
                Provider.CLEAN, Provider.NOTE, Provider.CO, Provider.YOUTU, Provider.SCRIBECUE,
                Provider.CHATZAM, Provider.TUBESCRIBE, Provider.YTTOOLS, Provider.TRANSCRIPTWEB, Provider.COPYARCHIVE ->
                    AdditionalFormats.parse(provider,id,body,checkCancelled)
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
                    rejectPartial(root)
                    rejectPartial(root.getJSONObject("data"))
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
                    verifyOptionalIdentity(root,id)
                    rejectPartial(root)
                    val language=captionLanguage(root.opt("language")) ?: bad()
                    standardSegments(provider,id,root.opt("title") as? String,root.getJSONArray("transcript"),"start","duration",1.0,checkCancelled,language)
                }
                Provider.TRANSCRIPTION -> {
                    val root=JSONObject(body)
                    if(root.opt("videoId")!=id) bad()
                    val language=captionLanguage(root.opt("language")) ?: bad()
                    rejectPartial(root)
                    val cues=root.getJSONArray("cues")
                    verifyCount(root,"cueCount",cues.length())
                    verifyAggregate(standardSegments(provider,id,root.opt("title") as? String,cues,"startMs","durationMs",1000.0,checkCancelled,language),root.opt("text"))
                }
                Provider.TRANSCRIBE -> {
                    val root=JSONObject(body)
                    if(root.opt("ok")!=true) throw TranscriptException(when(root.optString("error")) {
                        "NO_CAPTIONS" -> Failure.MISSING
                        "RATE_LIMITED" -> Failure.QUOTA
                        "INVALID_VIDEO_ID","INVALID_URL","URL_TOO_LONG","INVALID_LANG","INVALID_LANG_FORMAT","PAYLOAD_TOO_LARGE" -> Failure.RESPONSE
                        "EXTRACTION_FAILED","AUTOMATED_ACCESS","BACKEND_OFFLINE","FETCH_ERROR" -> Failure.UNAVAILABLE
                        else -> Failure.RESPONSE
                    })
                    if(root.opt("videoId")!=id) bad()
                    val language=captionLanguage(root.opt("selectedLang")) ?: bad()
                    rejectPartial(root)
                    standardSegments(provider,id,root.opt("title") as? String,root.getJSONArray("transcript"),"start","dur",1.0,checkCancelled,language)
                }
                Provider.DIGUARDIA -> {
                    val root = JSONObject(body)
                    if (root.opt("video_id") != id) bad()
                    rejectPartial(root)
                    val segments = root.getJSONArray("segments")
                    verifyCount(root,"segment_count",segments.length())
                    verifyAggregate(standardSegments(provider,id,root.opt("title") as? String,segments,"start","duration",1.0,checkCancelled,captionLanguage(root.opt("language")) ?: captionLanguage(root.opt("lang"))),root.opt("text"))
                }
                Provider.DATATOLL -> {
                    val root = JSONObject(body)
                    if (root.opt("extractor") != "youtube_transcript_intel" || root.opt("charged") != false || root.opt("preview") != true) bad()
                    rejectPartial(root)
                    val items = root.getJSONArray("items")
                    verifyCount(root,"count",items.length())
                    if (items.length() != 1) bad()
                    val item = items.getJSONObject(0)
                    if (item.opt("video_id") != id || Video.parse(item.optString("video_url")) != id || item.opt("is_live") != false) bad()
                    rejectPartial(item)
                    val segments = item.getJSONArray("segments")
                    verifyCount(item,"segment_count",segments.length())
                    verifyAggregate(standardSegments(provider,id,item.opt("title") as? String,segments,"start_ms","duration_ms",1000.0,checkCancelled,captionLanguage(item.opt("language_code"))),item.opt("transcript_text"))
                }
                Provider.YT -> {
                    val root = JSONObject(body)
                    rejectPartial(root)
                    if(root.opt("success") != true) bad()
                    val data = root.getJSONArray("data")
                    val matches = (0 until data.length()).mapNotNull { data.optJSONObject(it) }.filter { it.opt("videoId") == id }
                    val entry = matches.singleOrNull() ?: bad()
                    rejectPartial(entry)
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
        } catch(e: TranscriptException) { throw e } catch(e: kotlinx.coroutines.CancellationException) { throw e } catch(e: Exception) { bad() }
    }
}
