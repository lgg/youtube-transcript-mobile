package io.github.lgg.youtubetranscript

import java.io.File
import org.junit.Assert.*
import org.junit.Test

/** Source/resource regression guard; physical layout and TalkBack are checked in #32. */
class TranscriptEmptyStateTest {
    private val main = listOf(File("src/main"), File("app/src/main"), File("android/app/src/main"))
        .first { File(it, "res/values/strings.xml").isFile }

    @Test fun localizedSubtitleAndPasteLabel() {
        for (locale in listOf("values", "values-ru")) {
            val strings = File(main, "res/$locale/strings.xml").readText()
            val subtitle = Regex("""<string name="input_help">([^<]+)</string>""")
                .find(strings)?.groupValues?.get(1)
            assertNotNull(subtitle)
            assertFalse(subtitle!!.endsWith("."))
            assertTrue(Regex("""<string name="paste">[^<]+</string>""").containsMatchIn(strings))
        }
    }

    @Test fun pasteRemainsAccessibleIconOnlyWithSameCallback() {
        val home = File(main, "java/io/github/lgg/youtubetranscript/TranscriptHomeScreen.kt").readText()
        val trailingAction = home.substringAfter("trailingIcon={").substringBefore("keyboardOptions=")
        assertTrue(trailingAction.contains("IconButton(onClick={paste();focus.clearFocus();keyboard?.hide()},modifier=Modifier.size(48.dp))"))
        assertTrue(trailingAction.contains("Icon(painterResource(R.drawable.ic_paste),stringResource(R.string.paste)"))
        assertFalse(trailingAction.contains("Text(stringResource(R.string.paste))"))
    }
}
