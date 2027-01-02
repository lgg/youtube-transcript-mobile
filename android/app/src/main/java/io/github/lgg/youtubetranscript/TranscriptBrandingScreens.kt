package io.github.lgg.youtubetranscript

import androidx.compose.foundation.Image
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.graphics.asImageBitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

@Composable
internal fun NameSettings(model: TranscriptModel) {
    Column(verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Surface(shape=MaterialTheme.shapes.medium,color=MaterialTheme.colorScheme.surfaceContainerLow,modifier=Modifier.fillMaxWidth()) {
            Row(Modifier.padding(12.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                val bitmap = model.customIcon
                if(model.brandIcon == BrandIcon.CUSTOM && bitmap != null) Image(bitmap.asImageBitmap(),null,modifier=Modifier.size(40.dp))
                else Image(painterResource(model.brandIcon.badge),null,modifier=Modifier.size(40.dp))
                Text(model.displayTitle,style=MaterialTheme.typography.titleMedium,modifier=Modifier.weight(1f))
            }
        }
        listOf(DEFAULT_TITLE,FULL_TITLE,SHORT_TITLE).forEach { title ->
            ChoiceRow(title,model.displayTitle == title) { model.selectTitle(title) }
        }
        var custom by rememberSaveable(model.displayTitle) { mutableStateOf(if(model.displayTitle in listOf(DEFAULT_TITLE,FULL_TITLE,SHORT_TITLE)) "" else model.displayTitle) }
        OutlinedTextField(custom,{ custom=it.take(MAX_TITLE_LENGTH) },label={Text(stringResource(R.string.custom_title))},singleLine=true,modifier=Modifier.fillMaxWidth(),supportingText={ Text(stringResource(R.string.title_hint)) })
        OutlinedButton(onClick={model.selectTitle(custom)},enabled=custom.isNotBlank() && cleanTitle(custom)!=model.displayTitle) {
            Text(stringResource(R.string.save))
        }
    }
}

@Composable
internal fun IconSettings(model: TranscriptModel) {
    val chooser = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri -> uri?.let(model::importIcon) }
    Column(verticalArrangement=Arrangement.spacedBy(12.dp)) {
        var pending by remember { mutableStateOf<BrandIcon?>(null) }
        pending?.let { icon -> AlertDialog(onDismissRequest={pending=null},title={Text(stringResource(R.string.change_icon))},text={Text(stringResource(R.string.icon_restart_hint))},confirmButton={TextButton(onClick={pending=null;model.selectIcon(icon)}){Text(stringResource(R.string.apply_change))}},dismissButton={TextButton(onClick={pending=null}){Text(stringResource(R.string.cancel))}}) }
        BrandIcon.entries.forEach { icon ->
            if(icon != BrandIcon.CUSTOM || model.customIcon != null) {
                Row(Modifier.fillMaxWidth().heightIn(min=56.dp).selectable(selected=model.brandIcon==icon,enabled=model.ready && !model.brandingBusy,role=Role.RadioButton,onClick={if(icon != model.brandIcon) pending=icon}),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                    val bitmap = model.customIcon
                    if(icon == BrandIcon.CUSTOM && bitmap != null) {
                        Image(bitmap.asImageBitmap(),null,modifier=Modifier.size(44.dp))
                    } else {
                        Image(painterResource(icon.badge),null,modifier=Modifier.size(44.dp))
                    }
                    Text(stringResource(icon.title),modifier=Modifier.weight(1f),style=MaterialTheme.typography.bodyLarge)
                    RadioButton(selected=model.brandIcon==icon,onClick=null)
                }
            }
        }
        if(model.brandingBusy) LinearProgressIndicator(Modifier.fillMaxWidth())
        OutlinedButton(onClick={chooser.launch("image/*")},enabled=model.ready && !model.brandingBusy,modifier=Modifier.fillMaxWidth()) { Text(stringResource(R.string.import_icon)) }
        SupportingText(stringResource(R.string.icon_hint).removeSuffix("."))
        OutlinedButton(onClick=model::pinPersonalShortcut,modifier=Modifier.fillMaxWidth(),enabled=!model.brandingBusy) { Text(stringResource(R.string.pin_shortcut)) }
    }
}
