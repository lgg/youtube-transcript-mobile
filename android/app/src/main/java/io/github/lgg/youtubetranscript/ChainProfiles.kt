package io.github.lgg.youtubetranscript

import org.json.JSONArray
import org.json.JSONObject

internal const val MAX_CHAIN_PROFILES = 20
internal const val MAX_CHAIN_ENTRIES = 10
internal const val MAX_CHAIN_NAME = 60

data class ChainEntry(val provider: Provider, val enabled: Boolean = true)
data class ChainProfile(val id: String, val name: String, val entries: List<ChainEntry>, val timeoutSeconds: Int = 30) {
    val enabledProviders: List<Provider> get() = entries.filter { it.enabled }.map { it.provider }
    val providers: List<Provider> get() = entries.map { it.provider }
}
data class ChainProfiles(val activeId: String, val items: List<ChainProfile>) {
    val active: ChainProfile get() = items.first { it.id == activeId }

    fun replace(profile: ChainProfile): ChainProfiles = copy(items=items.map { if(it.id==profile.id) profile else it })
    fun select(id: String): ChainProfiles = if(items.any { it.id==id }) copy(activeId=id) else this
    fun remove(id: String): ChainProfiles {
        if(items.size<=1 || items.none { it.id==id }) return this
        val remaining=items.filterNot { it.id==id }
        return copy(items=remaining,activeId=if(activeId==id) remaining.first().id else activeId)
    }
}
internal fun cleanChainName(value: String): String =
    value.filterNot { Character.isISOControl(it) || Character.getType(it)==Character.FORMAT.toInt() }
        .trim().take(MAX_CHAIN_NAME).let { if(it.lastOrNull()?.isHighSurrogate()==true) it.dropLast(1) else it }.trimEnd()

internal fun ChainProfile.isValid(): Boolean =
    id.isNotBlank() && id.length<=80 && name==cleanChainName(name) &&
        entries.size in 1..MAX_CHAIN_ENTRIES && providers.distinct()==providers &&
        enabledProviders.isNotEmpty() && validChainTimeout(timeoutSeconds)

internal fun ChainProfiles.isValid(): Boolean =
    items.size in 1..MAX_CHAIN_PROFILES && items.all { it.isValid() } &&
        items.map { it.id }.distinct().size==items.size && items.any { it.id==activeId }

// Explicit presentation priority; enum names remain stable for persisted settings/history.
internal val defaultChainProviders=listOf(
    Provider.FREE,Provider.CLEAN,Provider.TUBE,Provider.CO,Provider.NOTE,
    Provider.YOUTU,Provider.TRANSCRIBE,Provider.TRANSCRIPTION,Provider.SCRIBECUE,Provider.YTTOOLS
)
internal val additionalKeylessProviders=listOf(
    Provider.TRANSCRIPTWEB,Provider.TUBESCRIBE,Provider.CHATZAM,Provider.COPYARCHIVE,
    Provider.DATATOLL,Provider.DIGUARDIA
)
internal val providerPriorityGroups: List<List<Provider>> = listOf(
    defaultChainProviders,additionalKeylessProviders,Provider.entries.filter { it.requiresKey }
)
internal val orderedProviders=providerPriorityGroups.flatten()

internal fun ChainProfiles.recommendedProfile(): ChainProfile? {
    val recommended=defaultChainProviders.map { ChainEntry(it) }
    // If multiple user profiles use this order, retain the active profile and its timeout.
    return active.takeIf { it.entries==recommended }
        ?: items.firstOrNull { it.entries==recommended }
}

internal fun ChainProfiles.withRecommendedProfile(label: String, id: String): ChainProfiles {
    recommendedProfile()?.let { return select(it.id) }
    if(items.size>=MAX_CHAIN_PROFILES || items.any { it.id==id }) return this
    val base=cleanChainName(label).ifBlank { "Recommended" }
    var name=base
    var suffix=2
    while(items.any { it.name.equals(name,ignoreCase=true) }) {
        val ending=" ($suffix)"
        suffix++
        name=cleanChainName(base.take(MAX_CHAIN_NAME-ending.length))+ending
    }
    val profile=ChainProfile(id,name,defaultChainProviders.map { ChainEntry(it) })
    val updated=ChainProfiles(id,items+profile)
    return if(updated.isValid()) updated else this
}
internal fun defaultChainProfiles(providers: List<Provider>, timeout: Int): ChainProfiles {
    val entries=providers.distinct().take(MAX_CHAIN_ENTRIES).ifEmpty { defaultChainProviders }
    return ChainProfiles("default",listOf(ChainProfile("default","",entries.map { ChainEntry(it) },if(validChainTimeout(timeout)) timeout else 30)))
}

internal fun encodeChainProfiles(config: ChainProfiles): String {
    require(config.isValid())
    return JSONObject().put("active",config.activeId).put("profiles",JSONArray().apply {
        config.items.forEach { profile -> put(JSONObject().put("id",profile.id).put("name",profile.name)
            .put("timeout",profile.timeoutSeconds).put("entries",JSONArray().apply {
                profile.entries.forEach { entry -> put(JSONObject().put("provider",entry.provider.name).put("enabled",entry.enabled)) }
            })) }
    }).toString()
}

internal fun decodeChainProfiles(raw: String, resolve: (String) -> Provider? = { name -> Provider.entries.firstOrNull { it.name == name } }): ChainProfiles? = runCatching {
    require(raw.length<=100_000)
    val root=JSONObject(raw)
    val list=root.getJSONArray("profiles")
    require(list.length() in 1..MAX_CHAIN_PROFILES)
    val profiles=(0 until list.length()).mapNotNull { i ->
        val item=list.getJSONObject(i)
        val rawEntries=item.getJSONArray("entries")
        require(rawEntries.length() in 1..MAX_CHAIN_ENTRIES)
        val entries=(0 until rawEntries.length()).mapNotNull entryLoop@ { j ->
            val entry=rawEntries.getJSONObject(j)
            val provider=resolve(entry.getString("provider")) ?: return@entryLoop null
            ChainEntry(provider,entry.getBoolean("enabled"))
        }
        // A provider can disappear from a future registry; retain the surviving profiles.
        if(entries.none { it.enabled }) null
        else ChainProfile(item.getString("id"),cleanChainName(item.getString("name")),entries,item.getInt("timeout"))
    }
    val active=root.getString("active")
    val config=ChainProfiles(if(profiles.any { it.id==active }) active else profiles.first().id,profiles)
    require(config.isValid())
    config
}.getOrNull()
