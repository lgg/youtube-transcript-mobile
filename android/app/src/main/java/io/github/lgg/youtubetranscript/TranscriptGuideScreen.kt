package io.github.lgg.youtubetranscript

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner

@Composable
internal fun SetupGuide(model: TranscriptModel, openInstall:()->Unit, openPermissions: () -> Unit) {
    val context = LocalContext.current
    SectionCard {
        Text(stringResource(R.string.guide_install_title),style=MaterialTheme.typography.titleMedium)
        SupportingText(stringResource(R.string.guide_install_steps))
        OutlinedButton(onClick=openInstall,modifier=Modifier.fillMaxWidth()) { Text(stringResource(R.string.guide_install_title)) }
    }
    SectionCard {
        Text(stringResource(R.string.guide_share_title),style=MaterialTheme.typography.titleMedium)
        SupportingText(stringResource(R.string.guide_share_steps))
        OutlinedButton(onClick={
            val intent=Intent(Intent.ACTION_SEND).apply { type="text/plain"; putExtra(Intent.EXTRA_TEXT,Video.url("dQw4w9WgXcQ")) }
            context.startActivity(Intent.createChooser(intent,context.getString(R.string.share)))
        },modifier=Modifier.fillMaxWidth()) { Text(stringResource(R.string.guide_test_share)) }
        OutlinedButton(onClick={
            val uri=Uri.Builder().scheme("youtubetranscript").authority("transcript").appendQueryParameter("url",Video.url("dQw4w9WgXcQ")).build()
            context.startActivity(Intent(Intent.ACTION_VIEW,uri,context,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP))
        },modifier=Modifier.fillMaxWidth()) { Text(stringResource(R.string.guide_test_link)) }
    }
    SectionCard {
        Text(stringResource(R.string.guide_quick_title),style=MaterialTheme.typography.titleMedium)
        SupportingText(stringResource(R.string.guide_quick_steps))
    }
    QuickSettings(model,openPermissions,includeAutomation=false)
}

@Composable
internal fun InstallationGuide() {
    val context=LocalContext.current
    fun open(url:String) { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(url))) }.onFailure { Toast.makeText(context,R.string.settings_open_error,Toast.LENGTH_SHORT).show() } }
    SectionCard {
        Text(stringResource(R.string.install_obtainium_title),style=MaterialTheme.typography.titleMedium)
        SupportingText(stringResource(R.string.install_obtainium_steps))
        SelectionContainer { Text("https://github.com/lgg/youtube-transcript-mobile",style=MaterialTheme.typography.bodySmall) }
        SelectionContainer { Text(stringResource(R.string.install_filters),style=MaterialTheme.typography.bodySmall) }
        OutlinedButton(onClick={open("https://lgg.github.io/youtube-transcript-mobile/?install=obtainium")},modifier=Modifier.fillMaxWidth()) {Text(stringResource(R.string.install_obtainium_action))}
    }
    SectionCard {
        Text(stringResource(R.string.install_manual_title),style=MaterialTheme.typography.titleMedium)
        SupportingText(stringResource(R.string.install_manual_steps))
        OutlinedButton(onClick={open("https://github.com/lgg/youtube-transcript-mobile/releases")},modifier=Modifier.fillMaxWidth()) {Text(stringResource(R.string.install_releases_action))}
    }
    SectionCard {
        Text(stringResource(R.string.install_update_title),style=MaterialTheme.typography.titleMedium)
        SupportingText(stringResource(R.string.install_update_steps))
        Text(stringResource(R.string.version_label)+" · "+BuildConfig.VERSION_NAME,style=MaterialTheme.typography.labelMedium)
    }
}

@Composable
internal fun PermissionsScreen(model: TranscriptModel) {
    val context = LocalContext.current
    val owner = context.findActivity() as? LifecycleOwner
    var snapshot by remember { mutableStateOf(accessSnapshot(context)) }
    DisposableEffect(owner,context) {
        val observer = LifecycleEventObserver { _,event -> if(event == Lifecycle.Event.ON_RESUME) snapshot = accessSnapshot(context) }
        owner?.lifecycle?.addObserver(observer)
        onDispose { owner?.lifecycle?.removeObserver(observer) }
    }
    fun status(supported: Boolean?): Int = when(supported) {
        true -> R.string.supported
        false -> R.string.unsupported
        null -> R.string.unknown_status
    }
    SupportingText(stringResource(R.string.access_intro))
    SectionCard {
        Text(stringResource(R.string.internet_access),style=MaterialTheme.typography.titleMedium)
        SupportingText(stringResource(if(snapshot.internet) R.string.access_granted else R.string.access_unavailable))
        HorizontalDivider()
        Text(stringResource(R.string.pin_shortcut),style=MaterialTheme.typography.titleMedium)
        SupportingText(stringResource(status(snapshot.shortcuts)))
        snapshot.pinned?.let { SupportingText(stringResource(R.string.pinned_count,it)) }
        OutlinedButton(onClick=model::pinPersonalShortcut,enabled=snapshot.shortcuts == true,modifier=Modifier.fillMaxWidth()) { Text(stringResource(R.string.test_shortcut)) }
        HorizontalDivider()
        Text(stringResource(R.string.add_widget),style=MaterialTheme.typography.titleMedium)
        SupportingText(stringResource(status(snapshot.widgets)))
        snapshot.widgetCount?.let { SupportingText(stringResource(R.string.widget_count,it)) }
        OutlinedButton(enabled=snapshot.widgets==true,onClick={
            if(!requestTranscriptWidget(context)) Toast.makeText(context,R.string.widget_not_added,Toast.LENGTH_SHORT).show()
        },modifier=Modifier.fillMaxWidth()) { Text(stringResource(R.string.test_widget)) }
        HorizontalDivider()
        Text(stringResource(R.string.add_tile),style=MaterialTheme.typography.titleMedium)
        SupportingText(stringResource(R.string.tile_manual_check))
        OutlinedButton(onClick={requestTranscriptTile(context,model.displayTitle) { Toast.makeText(context,it,Toast.LENGTH_SHORT).show() }},modifier=Modifier.fillMaxWidth()) { Text(stringResource(R.string.add_tile)) }
    }
    if(snapshot.xiaomi) {
        Text(stringResource(R.string.miui_permissions),style=MaterialTheme.typography.titleMedium)
        SupportingText(stringResource(R.string.miui_help))
        SupportingText(stringResource(R.string.miui_widget_help))
        OutlinedButton(onClick={if(!openAppPermissions(context,true)) Toast.makeText(context,R.string.settings_open_error,Toast.LENGTH_SHORT).show()},modifier=Modifier.fillMaxWidth()) { Text(stringResource(R.string.open_miui_permissions)) }
    }
    OutlinedButton(onClick={
        if(!openAppPermissions(context,false)) Toast.makeText(context,R.string.settings_open_error,Toast.LENGTH_SHORT).show()
    },modifier=Modifier.fillMaxWidth()) { Text(stringResource(R.string.open_app_permissions)) }
    TextButton(onClick={snapshot=accessSnapshot(context)},modifier=Modifier.fillMaxWidth()) { Text(stringResource(R.string.refresh)) }
    SupportingText(stringResource(R.string.no_extra_permissions))
}
