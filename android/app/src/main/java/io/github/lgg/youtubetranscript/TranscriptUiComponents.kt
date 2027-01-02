package io.github.lgg.youtubetranscript

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

internal fun Failure.resource() = when(this) {
    Failure.INVALID -> R.string.invalid; Failure.KEY -> R.string.missing_key; Failure.KEY_STORAGE -> R.string.key_read_error; Failure.NETWORK -> R.string.network
    Failure.RESPONSE -> R.string.bad_response; Failure.AUTH -> R.string.unauthorized; Failure.QUOTA -> R.string.quota
    Failure.PAYMENT -> R.string.payment; Failure.MISSING -> R.string.no_captions; Failure.UNAVAILABLE -> R.string.unavailable
    Failure.TIMEOUT -> R.string.provider_timeout; Failure.EXHAUSTED -> R.string.chain_exhausted
}

@Composable
internal fun SectionCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

@Composable
internal fun SupportingText(value: String) {
    Text(value,style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun SettingsHeading(title: Int, modifier:Modifier=Modifier) {
    Text(stringResource(title),style=MaterialTheme.typography.labelLarge,color=MaterialTheme.colorScheme.onSurfaceVariant,modifier=modifier.padding(start=12.dp).semantics { heading() })
}

@Composable
internal fun SettingsRow(title: String, detail: String, open: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min=64.dp).clickable(role=Role.Button,onClick=open).padding(vertical=10.dp),
        horizontalArrangement=Arrangement.spacedBy(12.dp),verticalAlignment=Alignment.CenterVertically) {
        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)) {
            Text(title,style=MaterialTheme.typography.titleMedium)
            if(detail.isNotBlank()) SupportingText(detail)
        }
        Icon(painterResource(R.drawable.ic_chevron),null,tint=MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun ChoiceRow(label: String,selected: Boolean,onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min=48.dp).selectable(selected=selected,role=Role.RadioButton,onClick=onClick),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
        Text(label,modifier=Modifier.weight(1f),style=MaterialTheme.typography.bodyLarge)
        RadioButton(selected=selected,onClick=null)
    }
}

@Composable
internal fun CompactIcon(drawable: Int,label: Int,enabled: Boolean=true,tint: Color=Color.Unspecified,action: ()->Unit) {
    IconButton(onClick=action,enabled=enabled,modifier=Modifier.size(40.dp)) {
        Icon(painterResource(drawable),stringResource(label),modifier=Modifier.size(19.dp),tint=if(!enabled) MaterialTheme.colorScheme.onSurface.copy(alpha=0.25f) else if(tint==Color.Unspecified) MaterialTheme.colorScheme.onSurfaceVariant else tint)
    }
}

@Composable
internal fun displayVideoTitle(item: Transcript): String =
    item.displayTitle

internal tailrec fun Context.findActivity(): Activity? = when(this) {
    is Activity -> this
    is ContextWrapper -> if(baseContext === this) null else baseContext.findActivity()
    else -> null
}

@Composable
internal fun HistoryWarning(model: TranscriptModel) {
    Text(stringResource(if(model.historyReadFailed) R.string.history_read_failed else R.string.history_error),color=MaterialTheme.colorScheme.error)
    TextButton(onClick=model::retryHistory,enabled=model.ready && !model.historyRetrying) { Text(stringResource(if(model.historyReadFailed) R.string.retry_read_history else R.string.retry_history)) }
}

@Composable
internal fun historyTimestamp(value:Long): String? {
    if(value<=0L) return null
    val context=androidx.compose.ui.platform.LocalContext.current
    val locale=androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    val date=java.util.Date(value)
    val day=java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM,locale).format(date)
    val time=android.text.format.DateFormat.getTimeFormat(context).format(date)
    return "$day · $time"
}
