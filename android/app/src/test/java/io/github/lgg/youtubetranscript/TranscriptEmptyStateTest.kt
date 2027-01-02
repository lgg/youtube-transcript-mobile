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

    @Test fun resultFormatAndCopyFeedbackWiring() {
        val home = File(main, "java/io/github/lgg/youtubetranscript/TranscriptHomeScreen.kt").readText()
        assertFalse(home.contains("Text(stringResource(R.string.text_format)"))
        assertTrue(home.contains("SingleChoiceSegmentedButtonRow"))
        assertTrue(home.contains("result.usableTimedText()"))
        assertTrue(home.contains("key(copyTarget,model.busy)"))
        assertTrue(home.contains("TranscriptCopyButton(copyTarget,copy,canOutput"))
        assertTrue(home.contains("feedback.record(target,target.text?.let(copy)==true)"))
        assertTrue(home.contains("LaunchedEffect(token,copied)"))
        assertTrue(home.contains("feedback.expire(token)"))
        assertTrue(home.contains("delay(1400)"))
        assertTrue(home.contains("R.drawable.ic_check"))
        assertTrue(home.contains("LiveRegionMode.Polite"))
        assertTrue(home.contains("stateDescription = copiedLabel"))
        // A metadata-only edit must not recreate retrieval-scoped feedback/focus.
        assertTrue(home.contains("val displayedRetrieval=model.result?.let { Triple(it.id,it.provider,it.created) }"))
        assertTrue(home.contains("LaunchedEffect(displayedRetrieval,model.busy)"))
        val model=File(main,"java/io/github/lgg/youtubetranscript/TranscriptModel.kt").readText()
        val profileSelection=model.substringAfter("private fun updateProfiles(").substringBefore("fun selectChainTimeout(")
        assertTrue(profileSelection.contains("cancel()"))
        assertTrue(profileSelection.contains("storage.chainProfiles=value"))
        assertFalse(profileSelection.contains("updateTranscriptResult(null)"))
        assertTrue(model.contains("if(!refresh) updateTranscriptResult(null)"))
        val activity = File(main, "java/io/github/lgg/youtubetranscript/MainActivity.kt").readText()
        val copy = activity.substringAfter("private fun copyToClipboard(")
        assertTrue(copy.contains("clipboard.setPrimaryClip(ClipData.newPlainText(getString(R.string.result),value))"))
        assertTrue(copy.contains("writeVerifiedClipboard"))
        assertTrue(copy.contains("if(!ok) Toast.makeText"))
        assertTrue(copy.contains("showAutomaticCopyConfirmation(automatic"))
        assertTrue(activity.contains("copyToClipboard(text,automatic=false)"))
        assertTrue(activity.contains("copyToClipboard(text,automatic=true)"))
        assertTrue(activity.contains("transcriptFileName(item.id,timed,item.displayTitle)"))
        val history=File(main,"java/io/github/lgg/youtubetranscript/TranscriptHistoryScreens.kt").readText()
        assertTrue(history.contains("feedback.record(target,copy(item.plain))"))
        assertTrue(history.contains("feedback.expire(token)"))
        assertTrue(history.contains("LiveRegionMode.Polite"))
        for (locale in listOf("values", "values-ru")) {
            val strings = File(main, "res/$locale/strings.xml").readText()
            assertTrue(Regex("""<string name="copied">[^<]+</string>""").containsMatchIn(strings))
        }
    }
}
