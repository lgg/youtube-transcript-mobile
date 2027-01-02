package io.github.lgg.youtubetranscript

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class Storage(context: Context) {
    companion object {
        private val historyLock=Any()
        private val tokenLock=Any()
        private val keyLock=Any()
    }
    private val prefs = context.getSharedPreferences("settings",Context.MODE_PRIVATE)
    private val records = context.getSharedPreferences("history",Context.MODE_PRIVATE)
    var customProviders: List<CustomProvider>
        get() = runCatching {
            val raw=JSONArray(prefs.getString("customProvidersV1","[]"))
            (0 until raw.length()).mapNotNull { i -> runCatching { CustomProvider.decode(raw.getJSONObject(i)) }.getOrNull() }
                .distinctBy { it.id }.take(30)
        }.getOrDefault(emptyList())
        set(value) { prefs.edit { putString("customProvidersV1",JSONArray().apply { value.forEach { put(it.encode()) } }.toString()) } }
    fun resolveProvider(name: String): Provider? = Provider.entries.firstOrNull { it.name == name }
        ?: customProviders.firstOrNull { it.provider.name == name }?.provider
    var provider: Provider
        get() = resolveProvider(prefs.getString("provider","TUBE").orEmpty()) ?: Provider.TUBE
        set(value) { prefs.edit { putString("provider",value.name) } }
    var singleProviderTimeout: Int
        get() = prefs.getInt("singleProviderTimeout",90).takeIf(::validChainTimeout) ?: 90
        set(value) { if(validChainTimeout(value)) prefs.edit { putInt("singleProviderTimeout",value) } }
    val chainEnabled: Boolean
        get() = prefs.getBoolean("chainEnabled",false)
    fun saveChainMode(enabled: Boolean,profiles: ChainProfiles) {
        prefs.edit {
            putString("chainProfilesV1",encodeChainProfiles(profiles))
            putBoolean("chainEnabled",enabled)
        }
    }
    var chainProfiles: ChainProfiles
        get() {
            prefs.getString("chainProfilesV1",null)?.let { decodeChainProfiles(it,::resolveProvider)?.let { config -> return config } }
            val legacy=prefs.getString("providerChain",defaultChainProviders.joinToString(",") { it.name }).orEmpty().split(',')
                .mapNotNull { name -> Provider.entries.firstOrNull { it.name==name } }
            val migrated=defaultChainProfiles(legacy,prefs.getInt("chainTimeoutSeconds",30))
            // Snapshot an already-enabled legacy/implicit chain once. Never
            // overwrite an existing unreadable profile blob merely by reading it.
            if(chainEnabled && !prefs.contains("chainProfilesV1")) {
                prefs.edit { putString("chainProfilesV1",encodeChainProfiles(migrated)) }
            }
            return migrated
        }
        set(value) { prefs.edit { putString("chainProfilesV1",encodeChainProfiles(value)) } }
    internal var navigation: NavigationPreferences
        get() = NavigationPreferences.decode(prefs.getString("navigationV1",null))
        set(value) { prefs.edit { putString("navigationV1",value.encode()) } }
    var theme: String
        get() = prefs.getString("theme","system") ?: "system"
        set(value) { prefs.edit { putString("theme",value) } }
    var autoPaste: Boolean
        get() = prefs.getBoolean("autoPaste",true)
        set(value) { prefs.edit { putBoolean("autoPaste",value) } }
    var autoFetch: Boolean
        get() = prefs.getBoolean("autoFetch",false)
        set(value) { prefs.edit { putBoolean("autoFetch",value) } }
    var automationLinks: Boolean
        get() = prefs.getBoolean("automationLinks",false)
        set(value) { prefs.edit { putBoolean("automationLinks",value) } }
    var automationShares: Boolean
        get() = prefs.getBoolean("automationShares",false)
        set(value) { prefs.edit { putBoolean("automationShares",value) } }
    var automationCopy: Boolean
        get() = prefs.getBoolean("automationCopy",false)
        set(value) { prefs.edit { putBoolean("automationCopy",value) } }
    var automationCallbacks: Boolean
        get() = prefs.getBoolean("automationCallbacks",false)
        set(value) { prefs.edit { putBoolean("automationCallbacks",value) } }
    var trustedCallbacks: String
        get() = prefs.getString("trustedCallbacks","").orEmpty()
        set(value) { prefs.edit { putString("trustedCallbacks",value.take(8192)) } }
    var automationPlugins: Boolean
        get() = prefs.getBoolean("automationPlugins",false)
        set(value) { prefs.edit { putBoolean("automationPlugins",value) } }
    fun pluginToken(host: String): String = synchronized(tokenLock) {
        require(host in AutomationPlugin.HOSTS)
        val keyName="automationPluginToken_"+host
        prefs.getString(keyName,null)?.let { return@synchronized it }
        val value=java.util.UUID.randomUUID().toString()+java.util.UUID.randomUUID().toString()
        check(prefs.edit().putString(keyName,value).commit())
        value
    }
    fun authorizedPlugin(host: String, candidate: String?): Boolean = synchronized(tokenLock) {
        if(!automationPlugins || host !in AutomationPlugin.HOSTS || candidate==null) return@synchronized false
        val token=prefs.getString("automationPluginToken_"+host,null) ?: return@synchronized false
        candidate.length==token.length && java.security.MessageDigest.isEqual(token.toByteArray(Charsets.UTF_8),candidate.toByteArray(Charsets.UTF_8))
    }
    fun revokePlugins(): Boolean = synchronized(tokenLock) {
        val edit=prefs.edit()
        AutomationPlugin.HOSTS.forEach { edit.remove("automationPluginToken_"+it) }
        edit.commit()
    }
    var automationBackground: Boolean
        get() = prefs.getBoolean("automationBackground",false)
        set(value) { prefs.edit { putBoolean("automationBackground",value) } }
    val automationToken: String get() = synchronized(tokenLock) { prefs.getString("automationToken","").orEmpty() }
    fun rotateAutomationToken(): String = synchronized(tokenLock) {
        val token=java.util.UUID.randomUUID().toString()+java.util.UUID.randomUUID().toString()
        check(prefs.edit().putString("automationToken",token).commit())
        token
    }
    fun authorizedAutomationToken(candidate: String?): Boolean {
        val token=automationToken
        return automationBackground && token.isNotEmpty() && candidate!=null && candidate.length==token.length &&
            java.security.MessageDigest.isEqual(token.toByteArray(Charsets.UTF_8),candidate.toByteArray(Charsets.UTF_8))
    }
    var shareManualTitles: Boolean
        get() = prefs.getBoolean("shareManualTitles",true)
        set(value) { prefs.edit { putBoolean("shareManualTitles",value) } }
    var trashRetention: Int
        get() = prefs.getInt("trashRetention",30).takeIf { it in trashRetentionChoices } ?: 30
        set(value) { require(value in trashRetentionChoices); prefs.edit { putInt("trashRetention",value) } }
    var displayTitle: String
        get() = cleanTitle(prefs.getString("displayTitle",DEFAULT_TITLE) ?: DEFAULT_TITLE)
        set(value) { prefs.edit { putString("displayTitle",cleanTitle(value)) } }
    var brandIcon: BrandIcon
        get() = runCatching { BrandIcon.valueOf(prefs.getString("brandIcon",BrandIcon.DARK.name)!!) }.getOrDefault(BrandIcon.DARK)
        set(value) { prefs.edit { putString("brandIcon",value.name) } }

    private fun secret(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        return (store.getKey("transcript_api",null) as? SecretKey) ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder("transcript_api",KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
            generateKey()
        }
    }
    fun hasKey(provider: Provider): Boolean = prefs.contains("key_"+provider.name)

    fun key(provider: Provider): String = synchronized(keyLock) { runCatching {
        val value = prefs.getString("key_"+provider.name,null) ?: return ""
        val fields = value.split(':')
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE,secret(),GCMParameterSpec(128,Base64.decode(fields[0],Base64.NO_WRAP)))
        String(cipher.doFinal(Base64.decode(fields[1],Base64.NO_WRAP)),Charsets.UTF_8)
    }.getOrElse { throw TranscriptException(Failure.KEY_STORAGE) } }
    fun saveKey(provider: Provider,value: String): Boolean = synchronized(keyLock) { runCatching {
        if(value.isEmpty()) return prefs.edit().remove("key_"+provider.name).commit()
        require(validApiKey(value))
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE,secret())
        val encoded = Base64.encodeToString(cipher.iv,Base64.NO_WRAP)+":"+Base64.encodeToString(cipher.doFinal(value.toByteArray()),Base64.NO_WRAP)
        val editor = prefs.edit()
        editor.putString("key_"+provider.name,encoded)
        editor.commit()
    }.getOrDefault(false) }
    private fun decodeItem(it:JSONObject)=decodeHistoryItem(it,::resolveProvider)
    private fun encodeItem(item:Transcript)=encodeHistoryItem(item)
    internal fun archive(): Result<HistoryArchive> = synchronized(historyLock) { runCatching {
        val array=JSONArray(records.getString("items","[]"))
        val deleted=JSONArray(records.getString("trashV1","[]"))
        HistoryArchive(
            (0 until array.length()).map { decodeItem(array.getJSONObject(it)) },
            (0 until deleted.length()).map { index ->
                val row=deleted.getJSONObject(index)
                DeletedTranscript(decodeItem(row.getJSONObject("transcript")),row.getLong("deletedAt"),row.getString("id"))
            }
        )
    } }
    fun history(): Result<List<Transcript>> = archive().map { it.history }
    internal fun pendingExternal(): Result<List<Transcript>> = synchronized(historyLock) { runCatching {
        val array=JSONArray(records.getString("automationPending","[]"))
        (0 until array.length()).map { decodeItem(array.getJSONObject(it)) }
    } }
    internal fun appendExternal(item: Transcript): Boolean = synchronized(historyLock) {
        runCatching {
            val pending=pendingExternal().getOrThrow().filterNot { it.id==item.id && it.provider==item.provider }+item
            require(pending.size<=30 && pending.sumOf { it.plain.length.toLong()+(it.timed?.length ?: 0) }<=8_000_000L)
            records.edit().putString("automationPending",JSONArray().apply { pending.forEach { put(encodeItem(it)) } }.toString()).commit()
        }.getOrDefault(false)
    }
    /** Read, reconcile and acknowledge automation results as one process-wide transaction. */
    internal fun reconcileArchive(changes: List<ArchiveChange>): Result<HistoryArchive> = synchronized(historyLock) { runCatching {
        val durable = archive().getOrThrow()
        val pending = pendingExternal().getOrThrow()
        val sharing=shareManualTitles
        var merged=changes.fold(durable) { archive, change -> change.apply(archive,sharing) }
        for(item in pending.sortedBy { it.created }) {
            val existing=merged.history.firstOrNull { it.id==item.id && it.provider==item.provider }
            if(existing!=null && existing.created>=item.created) continue
            if(merged.trash.any { it.transcript.id==item.id && it.transcript.provider==item.provider && it.deletedAt>=item.created }) continue
            val resolved=merged.retrieved(item,sharing)
            merged=merged.copy(history=(listOf(resolved)+merged.history.filterNot { it.id==item.id && it.provider==item.provider }).sortedByDescending { it.created })
        }
        // SharedPreferences can update its in-memory state even on a failed
        // disk commit. A retried mutation must attempt the disk write again.
        if (changes.isNotEmpty() || merged != durable || pending.isNotEmpty()) {
            check(saveArchive(merged,pending))
            AutomationRuntime.notifyHistoryChanged()
        }
        merged
    } }
    private fun saveArchive(archive: HistoryArchive, acknowledged: List<Transcript> = emptyList()): Boolean = synchronized(historyLock) { runCatching {
        val active=JSONArray().apply { archive.history.forEach { put(encodeItem(it)) } }
        val deleted=JSONArray().apply { archive.trash.forEach { put(JSONObject().put("id",it.id).put("deletedAt",it.deletedAt).put("transcript",encodeItem(it.transcript))) } }
        val editor=records.edit().putString("items",active.toString()).putString("trashV1",deleted.toString())
        if(acknowledged.isNotEmpty()) {
            val remaining=pendingExternal().getOrThrow().filterNot { item -> acknowledged.any { it==item } }
            editor.putString("automationPending",JSONArray().apply { remaining.forEach { put(encodeItem(it)) } }.toString())
        }
        editor.commit()
    }.getOrDefault(false) }

}

internal fun mergeHistory(session: List<Transcript>, stored: List<Transcript>): List<Transcript> {
    val combined = session + stored
    val unique = combined.distinctBy { it.id to it.provider }.sortedByDescending { it.created }
    return unique.map { item ->
        if (normalizedVideoTitle(item.title,item.id) == null)
            item.copy(title=knownVideoTitle(combined,item.id).orEmpty(),titleNeedsLookup=true)
        else item
    }
}

internal fun decodeHistoryItem(it:JSONObject,resolveProvider:(String)->Provider?): Transcript =
        Transcript(it.getString("id"),resolveProvider(it.getString("provider")) ?: Provider.historical(it.getString("provider"),it.optString("providerLabel","Custom provider")),it.getString("title"),it.getString("plain"),if(it.isNull("timed")) null else it.getString("timed"),it.getLong("created"),captionLanguage(it.opt("language")),it.optBoolean("timingAbsent",false),if(it.isNull("manualTitle")) null else it.getString("manualTitle").takeIf { it.isNotBlank() },if(it.isNull("manualTitleEdited")) null else it.getLong("manualTitleEdited"),it.optBoolean("titleNeedsLookup",false)).also { item ->
            require(Video.parse(item.id) == item.id && item.plain.isNotBlank() && item.plain.length <= 1_000_000 && (item.timed?.length ?: 0) <= 1_000_000)
        }
internal fun encodeHistoryItem(item:Transcript) = JSONObject().put("id",item.id).put("provider",item.provider.name).put("providerLabel",item.provider.label).put("title",item.title).put("plain",item.plain).put("timed",item.timed ?: JSONObject.NULL).put("created",item.created).put("language",item.language ?: JSONObject.NULL).put("timingAbsent",item.timingAbsent).put("manualTitle",item.manualTitle ?: JSONObject.NULL).put("manualTitleEdited",item.manualTitleEdited ?: JSONObject.NULL).put("titleNeedsLookup",item.titleNeedsLookup)
