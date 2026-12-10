package io.github.lgg.youtubetranscript

import android.Manifest
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ShortcutManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import java.util.Locale

internal data class AccessSnapshot(val internet: Boolean, val shortcuts: Boolean?, val pinned: Int?, val widgets: Boolean?, val widgetCount: Int?, val xiaomi: Boolean)

internal fun accessSnapshot(context: Context): AccessSnapshot {
    val shortcuts = context.getSystemService(ShortcutManager::class.java)
    val widgets = AppWidgetManager.getInstance(context)
    return AccessSnapshot(
        context.checkSelfPermission(Manifest.permission.INTERNET) == PackageManager.PERMISSION_GRANTED,
        runCatching { shortcuts.isRequestPinShortcutSupported }.getOrNull(),
        runCatching { shortcuts.pinnedShortcuts.count { it.id == "transcript-personal" } }.getOrNull(),
        runCatching { widgets.isRequestPinAppWidgetSupported }.getOrNull(),
        runCatching { widgets.getAppWidgetIds(ComponentName(context,TranscriptWidget::class.java)).size }.getOrNull(),
        listOf(Build.MANUFACTURER,Build.BRAND).any { it.lowercase(Locale.ROOT) in setOf("xiaomi","redmi","poco") }
    )
}

internal fun openAppPermissions(context: Context, xiaomi: Boolean): Boolean {
    if (xiaomi) {
        val intent = Intent("miui.intent.action.APP_PERM_EDITOR").setPackage("com.miui.securitycenter")
            .putExtra("extra_pkgname",context.packageName)
        if (runCatching { context.startActivity(intent) }.isSuccess) return true
    }
    return runCatching {
        context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:" + context.packageName)))
    }.isSuccess
}
