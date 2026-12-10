package io.github.lgg.youtubetranscript

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal val chainTimeoutChoices = listOf(10,15,30,45,60,90)
internal fun validChainTimeout(value: Int) = value in chainTimeoutChoices

/** One awaited attempt at a time; cancellation is never converted into a failed attempt. */
internal suspend fun <P, T : Any> firstSuccessful(
    sources: List<P>,
    onAttempt: (Int, P) -> Unit = { _, _ -> },
    onFailure: (P, Failure) -> Unit = { _, _ -> },
    fetch: suspend (P) -> T
): T? {
    require(sources.size in 1..10 && sources.distinct() == sources)
    for ((index, source) in sources.withIndex()) {
        currentCoroutineContext().ensureActive()
        onAttempt(index, source)
        currentCoroutineContext().ensureActive()
        try {
            val result = fetch(source)
            currentCoroutineContext().ensureActive()
            return result
        } catch (e: CancellationException) {
            throw e
        } catch (e: TranscriptException) {
            currentCoroutineContext().ensureActive()
            onFailure(source,e.reason)
        } catch (_: Exception) {
            currentCoroutineContext().ensureActive()
            onFailure(source,Failure.NETWORK)
        }
    }
    return null
}
