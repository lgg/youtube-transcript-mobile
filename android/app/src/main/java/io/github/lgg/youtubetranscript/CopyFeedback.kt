package io.github.lgg.youtubetranscript

/** Scope feedback to the exact selected payload, not mutable title/language metadata. */
internal data class CopyTarget(
    val video: String, val provider: Provider, val created: Long, val timed: Boolean, val text: String?
)
internal fun Transcript.copyTarget(timed: Boolean, text: String?) = CopyTarget(id,provider,created,timed,text)

/** A new tap invalidates the previous expiry, even before Compose cancels its effect. */
internal data class CopyFeedback<T>(val generation: Long = 0, val target: T? = null) {
    fun record(target: T, success: Boolean) = CopyFeedback(generation+1, if(success) target else null)
    fun expire(token: Long) = if(generation==token) copy(target=null) else this
}

/** ClipboardManager's write is void and can silently be denied; confirm the full text. */
internal fun writeVerifiedClipboard(text: String, write: (String) -> Unit, read: () -> String?): Boolean {
    if(text.isEmpty() || text.length>400_000) return false
    return runCatching { write(text); read()==text }.getOrDefault(false)
}

/** The pre-33 automatic-copy confirmation is independent of the manual inline action. */
internal fun showAutomaticCopyConfirmation(automatic: Boolean, sdk: Int, verified: Boolean) =
    automatic && sdk<33 && verified
