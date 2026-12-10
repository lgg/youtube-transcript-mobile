package io.github.lgg.youtubetranscript

import org.json.JSONObject
import org.json.JSONArray
import java.util.Locale

/**
 * Parsers for public, user-initiated hosted caption requests. No script execution,
 * cookies, private API tokens, or generated timing. Unknown contracts fail closed.
 */
internal object AdditionalFormats {
    private const val LIMIT = 1_000_000
    private const val MAX_TIME = 315360000.0
    private fun bad(): Nothing = throw TranscriptException(Failure.RESPONSE)
    private fun missing(): Nothing = throw TranscriptException(Failure.MISSING)
    private fun checkText(s: String): String = s.takeIf { it.isNotBlank() && it.length <= LIMIT && '\u0000' !in it } ?: bad()
    private fun time(value: Any?, divisor: Double = 1.0, allowString: Boolean = false): Double {
        val n = when(value) {
            is Number -> value.toDouble()
            is String -> if(allowString && value.matches(Regex("[0-9]+(?:\\.[0-9]+)?"))) value.toDoubleOrNull() ?: bad() else bad()
            else -> bad()
        } / divisor
        return n.takeIf { it.isFinite() && it in 0.0..MAX_TIME } ?: bad()
    }
    private fun stamp(s: Double): String {
        val ms=Math.round(s*1000)
        return String.format(Locale.ROOT,"[%02d:%02d:%02d.%03d]",ms/3600000,ms/60000%60,ms/1000%60,ms%1000)
    }
    private fun checkRoot(root: JSONObject) {
        if(root.optBoolean("partial") || root.optBoolean("truncated") || root.optBoolean("preview") ||
            (root.has("success") && root.opt("success") != true) ||
            (root.has("ok") && root.opt("ok") != true)) bad()
        val error=root.opt("error")
        if(error!=null && error!=JSONObject.NULL && error!=false && error!="") bad()
    }
    private fun identity(root: JSONObject,id: String,field: String="videoId") {
        if(root.opt(field)!=id) bad()
    }
    private fun optionalIdentity(root: JSONObject,id: String) {
        for(field in listOf("videoId","video_id")) if(root.has(field)) identity(root,id,field)
    }
    private fun lang(root: JSONObject, field: String): String? =
        captionLanguage(root.opt(field))?.takeUnless { it.equals("auto",true) }
    private fun normalized(s: String): String = s.filterNot { it.isWhitespace() || it=='\u00a0' }
    private class Output(val provider: Provider,val id: String,val title: String?,val language: String?) {
        val plain=StringBuilder(); val timed=StringBuilder()
        private var previous=-1.0
        private var hasTimes=true
        fun add(text: String,start: Double,end: Double?=null) {
            if(!start.isFinite() || start !in 0.0..MAX_TIME || start<previous ||
                (end!=null && (!end.isFinite() || end !in start..MAX_TIME))) bad()
            previous=start
            val v=text.trim()
            if(v.isEmpty()) return
            checkText(v)
            val separator=if(plain.isEmpty()) 0 else 1
            if(plain.length.toLong()+v.length+separator>LIMIT) bad()
            if(separator!=0) plain.append('\n')
            plain.append(v)
            // Timestamp overhead must not discard an otherwise complete plain transcript.
            // Keep validating later cue timings and text even after the timed buffer is full.
            if(hasTimes) {
                val line=stamp(start)+" "+v
                if(timed.length.toLong()+line.length+separator>LIMIT) {
                    hasTimes=false
                    timed.clear()
                } else {
                    if(separator!=0) timed.append('\n')
                    timed.append(line)
                }
            }
        }
        fun finish(expected: String?=null): Transcript {
            if(plain.isEmpty()) missing()
            val p=checkText(plain.toString())
            if(expected!=null && normalized(checkText(expected))!=normalized(p)) bad()
            return Transcript(id,provider,normalizedVideoTitle(title,id).orEmpty(),p,if(hasTimes) checkText(timed.toString()) else null,language=language)
        }
    }
    private fun string(o: JSONObject,key: String): String = o.opt(key) as? String ?: bad()
    private fun segments(out: Output, items: JSONArray, start: String, text: String="text", duration: String?=null,
                         end: String?=null, divisor: Double=1.0, allowString: Boolean=false, cancel: ()->Unit) {
        if(items.length()==0) missing()
        for(i in 0 until items.length()) {
            cancel()
            val s=items.getJSONObject(i)
            val begin=time(s.opt(start),divisor,allowString)
            val finish=when {
                end!=null -> time(s.opt(end),divisor,allowString)
                duration!=null -> begin+time(s.opt(duration),divisor,allowString)
                else -> null
            }
            out.add(string(s,text),begin,finish)
        }
    }
    private fun timestamp(s: String): Double {
        val p=s.split(':')
        if(p.size !in 2..3 || p.any { it.isEmpty() || it.length>9 }) bad()
        val n=p.map { it.toLongOrNull() ?: bad() }
        if(n.any { it<0 } || n.last()>59 || (n.size==3 && n[1]>59)) bad()
        return time(n.fold(0.0){a,v->a*60+v})
    }
    private val timedLine=Regex("""^\[(\d{1,7}:\d{2}(?::\d{2})?)]\s+(.+)$""")
    private fun clean(id: String,body: String,cancel: ()->Unit): Transcript {
        val lines=body.trimStart('\uFEFF').lines()
        val first=lines.indexOfFirst { timedLine.matches(it) }
        if(first !in 1..12) bad()
        val head=lines.take(first)
        if(head.none { it=="# URL: "+Video.url(id) } ||
            head.any { !it.startsWith("#") && it.isNotBlank() } ||
            head.drop(1).any { Regex("""(?i)^#\s*(truncated|partial|preview only)(?:\s*[:=]|\s*$)""").containsMatchIn(it) }) bad()
        val title=head.firstOrNull()?.removePrefix("#")?.trim()
        val out=Output(Provider.CLEAN,id,title,null)
        for(line in lines.drop(first)) {
            cancel()
            if(line.isBlank()) continue
            val m=timedLine.matchEntire(line) ?: bad()
            out.add(m.groupValues[2],timestamp(m.groupValues[1]))
        }
        return out.finish()
    }

    // Only the two observed server-rendered caption-list shapes are supported.
    // Avoid parsing hydration data or running HTML/JavaScript. Bound each row and
    // require the timestamp anchor to point to the exact requested YouTube ID.
    private val listOpen=Regex("""(?i)<ol\b[^>]{0,2048}>""")
    private val rowOpen=Regex("""(?i)<li\b[^>]{0,2048}>""")
    private val anchor=Regex("""(?is)^\s*<a\b([^>]{1,2048})>([^<]{1,32})</a>\s*<(p|div)\b[^>]{0,2048}>(.*?)</\3>\s*$""")
    private val href=Regex("""(?i)\bhref\s*=\s*["']([^"']{1,2048})["']""")
    private val tag=Regex("""<[^>]*>""")
    private val nestedParagraph=Regex("""(?is)^\s*<p\b[^>]{0,2048}>(.*?)</p>\s*$""")
    private val entity=Regex("""&(#x[0-9a-fA-F]{1,6}|#[0-9]{1,7}|[A-Za-z][A-Za-z0-9]{1,30});""")
    private val titleTag=Regex("""(?is)<title\b[^>]{0,256}>([^<]{1,1000})</title>""")
    private fun decode(s: String): String = entity.replace(s) { m ->
        val key=m.groupValues[1]
        when(key) {
            "amp"->"&"; "lt"->"<"; "gt"->">"; "quot"->"\""; "apos"->"'"; "nbsp"->" "
            "ndash"->"–"; "mdash"->"—"; "hellip"->"…"; "rsquo"->"’"; "lsquo"->"‘"; "rdquo"->"”"; "ldquo"->"“"
            else -> {
                val n=when {
                    key.startsWith("#x",true)->key.substring(2).toIntOrNull(16)
                    key.startsWith("#")->key.substring(1).toIntOrNull()
                    else->null
                }
                if(n!=null && n in 1..0x10ffff && n !in 0xd800..0xdfff) String(Character.toChars(n)) else bad()
            }
        }
    }
    private fun html(provider: Provider,id: String,body: String,cancel: ()->Unit): Transcript {
        if(!body.contains("<html",true) || !body.contains("</html>",true)) bad()
        val title=titleTag.find(body)?.groupValues?.get(1)?.let(::decode)
        // Find complete ordered lists. Remove script/style/template bodies first:
        // only actual visible document markup may supply caption rows.
        val visible=Regex("""(?is)<(script|style|template)\b[^>]*>.*?</\1\s*>|<!--.*?-->""").replace(body,"")
        val results=mutableListOf<Transcript>()
        for(open in listOpen.findAll(visible)) {
            cancel()
            val close=visible.indexOf("</ol>",open.range.last+1,ignoreCase=true)
            if(close<0) continue
            val list=visible.substring(open.range.last+1,close)
            if(provider==Provider.TRANSCRIPTWEB && !open.value.contains("transcript-list")) continue
            val out=Output(provider,id,title,null)
            var cursor=0; var count=0; var invalid=false
            while(true) {
                cancel()
                val row=rowOpen.find(list,cursor) ?: break
                val end=list.indexOf("</li>",row.range.last+1,ignoreCase=true)
                if(!list.substring(cursor,row.range.first).isBlank() || end<0 || end-row.range.last>64_000) { invalid=true; break }
                cursor=end+5
                val content=list.substring(row.range.last+1,end)
                val m=anchor.matchEntire(content)
                if(m==null) { invalid=true; break }
                val url=href.find(m.groupValues[1])?.groupValues?.get(1)?.let(::decode)
                if(url==null || Video.parse(url)!=id) { invalid=true; break }
                val raw=m.groupValues[4]
                // TranscriptYouTube currently uses div.line-text > p.
                val inner=if(m.groupValues[3].equals("div",true)) nestedParagraph.matchEntire(raw)?.groupValues?.get(1) ?: raw else raw
                val caption=inner.replace(Regex("""(?i)<br\s*/?>"""),"\n")
                if(tag.containsMatchIn(caption)) { invalid=true; break }
                val start=timestamp(decode(m.groupValues[2]).trim())
                val target=runCatching { java.net.URI(url).rawQuery }.getOrNull()?.split('&')
                    ?.firstOrNull { it.startsWith("t=") }?.substringAfter('=')?.removeSuffix("s")?.toLongOrNull()
                if(target==null || kotlin.math.abs(start-target)>1.0) { invalid=true; break }
                out.add(decode(caption),start)
                count++
            }
            // Reject incomplete list markup rather than accept only the prefix.
            if(!invalid && count>0 && list.substring(cursor).isBlank()) results.add(out.finish())
        }
        if(results.isEmpty()) missing()
        if(results.size!=1) bad()
        return results.single()
    }
    private val srtTime=Regex("""^(\d{2,7}):(\d{2}):(\d{2})[,.](\d{3}) --> (\d{2,7}):(\d{2}):(\d{2})[,.](\d{3})$""")
    private fun srt(id: String,body: String,cancel: ()->Unit): Transcript {
        val lines=body.trimStart('\uFEFF').replace("\r\n","\n").trim().split('\n')
        val out=Output(Provider.COPYARCHIVE,id,null,null)
        var i=0; var expected=1
        while(i<lines.size) {
            cancel()
            if(lines[i].isBlank()) { i++; continue }
            if(lines[i++].trim().toIntOrNull()!=expected++ || i>=lines.size) bad()
            val m=srtTime.matchEntire(lines[i++].trim()) ?: bad()
            fun parseAt(k:Int): Double {
                val h=m.groupValues[k].toLongOrNull() ?: bad()
                val mm=m.groupValues[k+1].toInt()
                val ss=m.groupValues[k+2].toInt()
                if(mm>59 || ss>59) bad()
                return time(h*3600.0+mm*60+ss+m.groupValues[k+3].toInt()/1000.0)
            }
            val text=StringBuilder()
            while(i<lines.size && lines[i].isNotBlank()) {
                cancel()
                if(text.isNotEmpty()) text.append('\n')
                text.append(lines[i++])
                if(text.length>LIMIT) bad()
            }
            out.add(checkText(text.toString()),parseAt(1),parseAt(5))
        }
        return out.finish()
    }
    fun parse(provider: Provider,id: String,body: String,cancel: ()->Unit): Transcript {
        if(body.length>8*1024*1024 || '\u0000' in body) bad()
        cancel()
        if(provider==Provider.CLEAN) return clean(id,body,cancel)
        if(provider==Provider.YOUTU || provider==Provider.TRANSCRIPTWEB) return html(provider,id,body,cancel)
        if(provider==Provider.COPYARCHIVE) return srt(id,body,cancel)
        val root=JSONObject(body)
        checkRoot(root)
        optionalIdentity(root,id)
        return when(provider) {
            Provider.NOTE -> {
                identity(root,id)
                val out=Output(provider,id,root.opt("title") as? String,lang(root,"lang"))
                segments(out,root.getJSONArray("segments"),"start",cancel=cancel)
                out.finish()
            }
            Provider.CO -> {
                val meta=root.getJSONObject("metadata")
                checkRoot(meta); identity(meta,id,"id")
                val out=Output(provider,id,meta.opt("title") as? String,lang(meta,"language"))
                segments(out,root.getJSONArray("transcript"),"startMs",end="endMs",divisor=1000.0,allowString=true,cancel=cancel)
                out.finish()
            }
            Provider.SCRIBECUE -> {
                val meta=root.getJSONObject("meta")
                checkRoot(meta); identity(meta,id,"id")
                val out=Output(provider,id,meta.opt("title") as? String,lang(root,"lang"))
                segments(out,root.getJSONArray("segments"),"s",text="t",duration="d",cancel=cancel)
                out.finish()
            }
            Provider.CHATZAM -> {
                val out=Output(provider,id,root.opt("title") as? String,lang(root,"lang"))
                val thumbnail=root.opt("thumbnail") as? String
                if(thumbnail!=null) {
                    val uri=runCatching { java.net.URI(thumbnail) }.getOrNull()
                    if(uri?.host in setOf("i.ytimg.com","img.youtube.com")) {
                        val parts=uri?.path.orEmpty().trim('/').split('/')
                        if(parts.size>=2 && parts[0] in setOf("vi","vi_webp") && parts[1]!=id) bad()
                    }
                }
                segments(out,root.getJSONArray("segments"),"start",duration="dur",cancel=cancel)
                out.finish(string(root,"text"))
            }
            Provider.TUBESCRIBE -> {
                identity(root,id)
                val out=Output(provider,id,root.opt("title") as? String,lang(root,"language"))
                segments(out,root.getJSONArray("cues"),"startMs",end="endMs",divisor=1000.0,cancel=cancel)
                out.finish()
            }
            Provider.YTTOOLS -> {
                if(root.opt("success")!=true) bad()
                val d=root.getJSONObject("data")
                checkRoot(d); identity(d,id)
                val out=Output(provider,id,d.opt("title") as? String,lang(d,"language"))
                segments(out,d.getJSONArray("segments"),"offset",duration="duration",cancel=cancel)
                out.finish(string(d,"fullText"))
            }
            else -> bad()
        }
    }
}
