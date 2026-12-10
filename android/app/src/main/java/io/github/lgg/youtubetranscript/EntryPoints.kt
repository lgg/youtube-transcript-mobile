package io.github.lgg.youtubetranscript

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.RemoteViews

internal const val ACTION_OPEN_TRANSCRIPT = "io.github.lgg.youtubetranscript.OPEN"
private fun openIntent(context: Context) = Intent(context,MainActivity::class.java).setAction(ACTION_OPEN_TRANSCRIPT).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
private fun openPending(context: Context) = PendingIntent.getActivity(context,0,openIntent(context),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
class TranscriptTile: TileService() {
    override fun onStartListening() {
        super.onStartListening()
        qsTile?.apply {
            label = Storage(this@TranscriptTile).displayTitle
            state = Tile.STATE_INACTIVE
            updateTile()
        }
    }
    override fun onClick() {
        super.onClick()
        if(isLocked) unlockAndRun { launch() } else launch()
    }
    private fun launch() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(openPending(this))
        } else {
            launchBeforeAndroid14()
        }
    }

    // The PendingIntent overload does not exist on API 29–33. The legacy
    // overload is valid only on those versions, enforced here as well as at the call site.
    @SuppressLint("StartActivityAndCollapseDeprecated")
    @Suppress("DEPRECATION")
    private fun launchBeforeAndroid14() {
        check(Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
        startActivityAndCollapse(openIntent(this))
    }
}
class TranscriptWidget: AppWidgetProvider() {
    override fun onUpdate(context: Context,manager: AppWidgetManager,ids: IntArray) {
        val storage = Storage(context)
        val image = if (storage.brandIcon == BrandIcon.CUSTOM) Branding(context).load() else null
        ids.forEach { id ->
            val views = RemoteViews(context.packageName,R.layout.widget)
            views.setTextViewText(R.id.widget_text,storage.displayTitle)
            if (image != null) views.setImageViewBitmap(R.id.widget_icon,image)
            else views.setImageViewResource(R.id.widget_icon,storage.brandIcon.badge)
            views.setOnClickPendingIntent(R.id.widget_root,openPending(context))
            manager.updateAppWidget(id,views)
        }
    }
}
