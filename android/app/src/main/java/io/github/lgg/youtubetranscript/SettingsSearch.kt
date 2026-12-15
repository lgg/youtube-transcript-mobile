package io.github.lgg.youtubetranscript

import java.text.Normalizer
import java.util.Locale

internal data class SearchDocument(val id:String,val tab:Int,val terms:List<String>) {
    val normalizedTerms=terms.map(::normalizeSettingTerm)
    val tokens=normalizedTerms.flatMap { it.split(' ') }.filter(String::isNotBlank).distinct()
}

internal fun normalizeSettingTerm(value:String):String =
    Normalizer.normalize(value.lowercase(Locale.ROOT),Normalizer.Form.NFKD)
        .replace(Regex("\\p{M}+"),"").replace(Regex("[^\\p{L}\\p{N}]+")," ").trim()

/** Only resolve locales explicitly supported by the app. Active language is always included. */
internal fun eligibleSettingsLocales(supported:List<String>,system:List<Locale>,active:Locale):List<String> {
    val available=supported.map { it to Locale.forLanguageTag(it) }
    fun resolve(locale:Locale):String? {
        val sameLanguage=available.filter { it.second.language==locale.language }
        return sameLanguage.firstOrNull { it.second.toLanguageTag().equals(locale.toLanguageTag(),true) }?.first
            ?: sameLanguage.firstOrNull { it.second.script==locale.script && it.second.country.isEmpty() }?.first
            ?: sameLanguage.firstOrNull { it.second.script.isEmpty() && it.second.country.isEmpty() }?.first
            ?: sameLanguage.firstOrNull { locale.script.isEmpty() || it.second.script==locale.script }?.first
    }
    return (listOfNotNull(resolve(active) ?: supported.firstOrNull())+system.mapNotNull(::resolve)).distinct()
}

private fun oneEdit(a:String,b:String):Boolean {
    if(kotlin.math.abs(a.length-b.length)>1) return false
    var i=0;var j=0;var errors=0
    while(i<a.length && j<b.length) {
        if(a[i]==b[j]) {i++;j++;continue}
        if(++errors>1) return false
        if(a.length>=b.length) i++
        if(b.length>=a.length) j++
    }
    return errors+(a.length-i)+(b.length-j)<=1
}

internal fun rankSettings(query:String,selectedTab:Int,documents:List<SearchDocument>):List<String> {
    val q=normalizeSettingTerm(query.take(160))
    if(q.isBlank()) return emptyList()
    val words=q.split(' ')
    return documents.mapNotNull { doc ->
        val terms=doc.normalizedTerms
        val tokens=doc.tokens
        val score=words.sumOf { word ->
            val rank=when {
                terms.any {it==word} -> 30
                tokens.any {it==word} -> 24
                tokens.any {it.startsWith(word)} -> 16
                terms.any {it.contains(word)} -> 10
                word.length>=4 && tokens.any {oneEdit(word,it)} -> 5
                else -> -1000
            }
            rank
        }
        if(score<0) null else doc.id to score+(if(doc.tab==selectedTab) 4 else 0)+(if(terms.firstOrNull()==q) 12 else 0)
    }.sortedByDescending {it.second}.map {it.first}
}
