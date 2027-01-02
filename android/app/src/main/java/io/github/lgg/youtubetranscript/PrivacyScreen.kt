package io.github.lgg.youtubetranscript

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics

@Composable
internal fun PrivacyScreen() {
    val context=LocalContext.current
    val language=LocalConfiguration.current.locales[0].language
    val policy=remember(context,language) {
        context.assets.open(if(language=="ru") "privacy.ru.md" else "privacy.md").bufferedReader().use { it.readText() }
    }
    policy.split("\n\n").filter { it.isNotBlank() && !it.startsWith("# ") }.forEach { section ->
        if(section.startsWith("## ")) Text(section.removePrefix("## ").trim(),style=MaterialTheme.typography.titleMedium,modifier=Modifier.semantics { heading() })
        else Text(section.trim(),style=MaterialTheme.typography.bodyMedium)
    }
}
