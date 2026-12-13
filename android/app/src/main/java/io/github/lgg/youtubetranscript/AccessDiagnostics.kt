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
        for(activity in listOf("com.miui.permcenter.permissions.PermissionsEditorActivity","com.miui.permcenter.permissions.AppPermissionsEditorActivity")) {
            val explicit=Intent("miui.intent.action.APP_PERM_EDITOR").setComponent(ComponentName("com.miui.securitycenter",activity))
                .putExtra("extra_pkgname",context.packageName)
            if(runCatching { context.startActivity(explicit) }.isSuccess) return true
        }
    }
    return runCatching {
        context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:" + context.packageName)))
    }.isSuccess
}

internal fun requestTranscriptWidget(context: Context): Boolean = runCatching {
    AppWidgetManager.getInstance(context).requestPinAppWidget(ComponentName(context,TranscriptWidget::class.java),null,null)
}.getOrDefault(false)

internal fun requestTranscriptTile(context: Context, title: String, feedback: (Int) -> Unit) {
    if (Build.VERSION.SDK_INT < 33) { feedback(R.string.tile_manual_check); return }
    try {
        context.getSystemService(android.app.StatusBarManager::class.java).requestAddTileService(
            ComponentName(context,TranscriptTile::class.java),title,android.graphics.drawable.Icon.createWithResource(context,R.drawable.ic_tile),context.mainExecutor
        ) { result ->
            feedback(when(result) {
                android.app.StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED -> R.string.tile_added
                android.app.StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED -> R.string.tile_already_added
                else -> R.string.tile_not_added
            })
        }
    } catch (_: Exception) { feedback(R.string.tile_not_added) }
}
