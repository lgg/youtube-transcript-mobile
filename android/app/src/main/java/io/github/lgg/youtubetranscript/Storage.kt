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
    var theme: String
        get() = prefs.getString("theme","system") ?: "system"
        set(value) { prefs.edit { putString("theme",value) } }
    var autoPaste: Boolean
        get() = prefs.getBoolean("autoPaste",true)
        set(value) { prefs.edit { putBoolean("autoPaste",value) } }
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

    @Synchronized
    fun key(provider: Provider): String = runCatching {
        val value = prefs.getString("key_"+provider.name,null) ?: return ""
        val fields = value.split(':')
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE,secret(),GCMParameterSpec(128,Base64.decode(fields[0],Base64.NO_WRAP)))
        String(cipher.doFinal(Base64.decode(fields[1],Base64.NO_WRAP)),Charsets.UTF_8)
    }.getOrElse { throw TranscriptException(Failure.KEY_STORAGE) }
    @Synchronized
    fun saveKey(provider: Provider,value: String): Boolean = runCatching {
        if(value.isEmpty()) return prefs.edit().remove("key_"+provider.name).commit()
        require(validApiKey(value))
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE,secret())
        val encoded = Base64.encodeToString(cipher.iv,Base64.NO_WRAP)+":"+Base64.encodeToString(cipher.doFinal(value.toByteArray()),Base64.NO_WRAP)
        val editor = prefs.edit()
        editor.putString("key_"+provider.name,encoded)
        editor.commit()
    }.getOrDefault(false)
    fun history(): Result<List<Transcript>> = runCatching {
        val array = JSONArray(records.getString("items","[]"))
        (0 until array.length()).map { array.getJSONObject(it) }.map {
            Transcript(it.getString("id"),resolveProvider(it.getString("provider")) ?: Provider.historical(it.getString("provider"),it.optString("providerLabel","Custom provider")),it.getString("title"),it.getString("plain"),if(it.isNull("timed")) null else it.getString("timed"),it.getLong("created"),captionLanguage(it.opt("language"))).also { item ->
                require(Video.parse(item.id) == item.id && item.plain.isNotBlank() && item.plain.length <= 1_000_000 && (item.timed?.length ?: 0) <= 1_000_000)
            }
        }
    }
    fun saveHistory(items: List<Transcript>): Boolean = runCatching {
        val array = JSONArray()
        for(item in boundedHistory(items)) {
            array.put(JSONObject().put("id",item.id).put("provider",item.provider.name).put("providerLabel",item.provider.label).put("title",item.title).put("plain",item.plain).put("timed",item.timed ?: JSONObject.NULL).put("created",item.created).put("language",item.language ?: JSONObject.NULL))
        }
        val editor = records.edit()
        editor.putString("items",array.toString())
        editor.commit()
    }.getOrDefault(false)
}

internal fun mergeHistory(session: List<Transcript>, stored: List<Transcript>): List<Transcript> {
    val combined = session + stored
    val unique = combined.distinctBy { it.id to it.provider }.sortedByDescending { it.created }
    return boundedHistory(unique.map { item ->
        if (normalizedVideoTitle(item.title,item.id) == null)
            item.copy(title=knownVideoTitle(combined,item.id).orEmpty())
        else item
    })
}

internal fun boundedHistory(items: List<Transcript>): List<Transcript> {
    var chars = 0L
    return items.take(50).takeWhile {
        chars += it.plain.length.toLong() + (it.timed?.length ?: 0) + it.title.length + (it.language?.length ?: 0)
        chars <= 4_000_000
    }
}
