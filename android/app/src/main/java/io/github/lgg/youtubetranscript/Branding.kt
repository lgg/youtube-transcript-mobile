package io.github.lgg.youtubetranscript

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.RectF
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.service.quicksettings.TileService
import android.util.AtomicFile
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer

internal const val DEFAULT_TITLE = "YouTube Transcript"
internal const val FULL_TITLE = "YouTube Transcript Mobile"
internal const val SHORT_TITLE = "UT Transcript"
internal const val MAX_TITLE_LENGTH = 48

internal fun cleanTitle(value: String): String {
    val safe = value.filterNot { Character.isISOControl(it) || Character.getType(it) == Character.FORMAT.toInt() }.trim()
    val bounded = safe.take(MAX_TITLE_LENGTH).let { if (it.lastOrNull()?.isHighSurrogate() == true) it.dropLast(1) else it }
    return bounded.ifBlank { DEFAULT_TITLE }
}

enum class BrandIcon(val badge: Int, val launcher: Int, val title: Int, val alias: String) {
    DARK(R.drawable.brand_dark,R.mipmap.ic_launcher,R.string.icon_dark,"LauncherDark"),
    LIGHT(R.drawable.brand_light,R.mipmap.ic_launcher_light,R.string.icon_light,"LauncherLight"),
    OUTLINE(R.drawable.brand_outline,R.mipmap.ic_launcher_outline,R.string.icon_outline,"LauncherOutline"),
    CUSTOM(R.drawable.brand_dark,R.mipmap.ic_launcher,R.string.icon_custom,"LauncherDark")
}

internal class Branding(private val context: Context) {
    private val file = AtomicFile(File(context.filesDir,"brand-icon.png"))

    fun load(): Bitmap? = runCatching {
        file.openRead().use { android.graphics.BitmapFactory.decodeStream(it) }
    }.getOrNull()

    fun importImage(uri: Uri): Bitmap {
        val bytes = context.contentResolver.openInputStream(uri)?.use { stream ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(16384)
            var size = 0
            while (true) {
                val count = stream.read(buffer)
                if (count < 0) break
                size += count
                require(size <= 8 * 1024 * 1024)
                output.write(buffer,0,count)
            }
            output.toByteArray()
        } ?: error("No image")
        val image = ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(bytes))) { decoder, info, _ ->
            val w = info.size.width
            val h = info.size.height
            require(w in 1..16000 && h in 1..16000)
            val scale = 192f / maxOf(w,h)
            decoder.setTargetSize(maxOf(1,(w * scale).toInt()),maxOf(1,(h * scale).toInt()))
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        val bitmap = Bitmap.createBitmap(192,192,Bitmap.Config.ARGB_8888)
        Canvas(bitmap).drawBitmap(image,null,RectF((192-image.width)/2f,(192-image.height)/2f,(192+image.width)/2f,(192+image.height)/2f),null)
        val out = file.startWrite()
        try {
            check(bitmap.compress(Bitmap.CompressFormat.PNG,100,out))
            file.finishWrite(out)
        } catch (e: Exception) {
            file.failWrite(out)
            throw e
        }
        return bitmap
    }

    fun applyLauncher(icon: BrandIcon) {
        val manager = context.packageManager
        val aliases = BrandIcon.entries.filter { it != BrandIcon.CUSTOM }
        val desired = aliases.first { it.alias == icon.alias }
        fun component(item: BrandIcon) = ComponentName(context,MainActivity::class.java.name.substringBeforeLast('.') + "." + item.alias)
        val enabled = PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        val disabled = PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        val flags = PackageManager.DONT_KILL_APP
        fun active(item: BrandIcon): Boolean = when (manager.getComponentEnabledSetting(component(item))) {
            PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> item == BrandIcon.DARK
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
            else -> false
        }
        if (active(desired) && aliases.filterNot { it == desired }.none(::active)) return
        if (Build.VERSION.SDK_INT >= 33) {
            manager.setComponentEnabledSettings(aliases.map {
                PackageManager.ComponentEnabledSetting(component(it),if(it == desired) enabled else disabled,flags)
            })
        } else {
            manager.setComponentEnabledSetting(component(desired),enabled,flags)
            aliases.filterNot { it == desired }.forEach { manager.setComponentEnabledSetting(component(it),disabled,flags) }
        }
    }

    fun refreshEntries(title: String, icon: BrandIcon, bitmap: Bitmap?) {
        runCatching {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context,TranscriptWidget::class.java))
            TranscriptWidget().onUpdate(context,manager,ids)
        }
        runCatching { TileService.requestListeningState(context,ComponentName(context,TranscriptTile::class.java)) }
        runCatching {
            val shortcuts = context.getSystemService(ShortcutManager::class.java)
            if (shortcuts.pinnedShortcuts.any { it.id == "transcript-personal" })
                shortcuts.updateShortcuts(listOf(personalShortcut(title,icon,bitmap)))
            publishDiscoveryShortcut(shortcuts,icon)
        }
    }

    fun refreshDiscoveryShortcut(icon: BrandIcon) {
        runCatching { publishDiscoveryShortcut(context.getSystemService(ShortcutManager::class.java),icon) }
    }
    private fun publishDiscoveryShortcut(manager: ShortcutManager,icon: BrandIcon) {
        val shortcut=ShortcutInfo.Builder(context,"transcript-get")
            .setActivity(ComponentName(context,MainActivity::class.java.name.substringBeforeLast('.')+"."+icon.alias))
            .setShortLabel(context.getString(R.string.discovery_short))
            .setLongLabel(context.getString(R.string.discovery_long))
            .setIcon(Icon.createWithResource(context,icon.badge))
            .setIntent(Intent(context,MainActivity::class.java).setAction(ACTION_OPEN_TRANSCRIPT))
            .build()
        val current=manager.dynamicShortcuts.firstOrNull { it.id==shortcut.id }
        if(current==null || current.activity!=shortcut.activity || current.shortLabel!=shortcut.shortLabel || current.longLabel!=shortcut.longLabel) {
            manager.addDynamicShortcuts(listOf(shortcut))
        }
    }

    private fun personalShortcut(title: String, icon: BrandIcon, bitmap: Bitmap?): ShortcutInfo {
        val image = if (icon == BrandIcon.CUSTOM && bitmap != null) Icon.createWithBitmap(bitmap) else Icon.createWithResource(context,icon.badge)
        return ShortcutInfo.Builder(context,"transcript-personal")
            .setActivity(ComponentName(context,MainActivity::class.java.name.substringBeforeLast('.') + "." + icon.alias))
            .setShortLabel(title).setLongLabel(title).setIcon(image)
            .setIntent(Intent(context,MainActivity::class.java).setAction(ACTION_OPEN_TRANSCRIPT))
            .build()
    }

    fun pinShortcut(title: String, icon: BrandIcon, bitmap: Bitmap?): Boolean {
        val manager = context.getSystemService(ShortcutManager::class.java)
        if (!manager.isRequestPinShortcutSupported) return false
        val shortcut = personalShortcut(title,icon,bitmap)
        if (manager.pinnedShortcuts.any { it.id == shortcut.id }) return manager.updateShortcuts(listOf(shortcut))
        return manager.requestPinShortcut(shortcut,null)
    }
}
