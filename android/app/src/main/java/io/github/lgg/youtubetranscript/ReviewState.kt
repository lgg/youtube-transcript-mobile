package io.github.lgg.youtubetranscript

import java.util.UUID

internal data class ClipRevision(val timestamp: Long, val video: String?)
internal class ClipboardObservation(var last: ClipRevision? = null) {
    fun observe(revision: ClipRevision, input: String, manualDraft: Boolean = false): String? {
        if (revision == last) return null
        last = revision
        return revision.video?.takeIf { !manualDraft && it != Video.parse(input) }
    }
    fun suppress(revision: ClipRevision) { last = revision }
}
data class DeletedTranscript(val transcript: Transcript, val deletedAt: Long, val id: String = UUID.randomUUID().toString())
internal val trashRetentionChoices = listOf(7,30,90,0)
internal data class HistoryArchive(val history: List<Transcript> = emptyList(), val trash: List<DeletedTranscript> = emptyList()) {
    fun moveToTrash(item: Transcript?, now: Long): HistoryArchive {
        val selected = if (item == null) history else history.filter { it.id == item.id && it.provider == item.provider }
        val remaining = history.filterNot { it in selected }
        return copy(history=remaining,trash=selected.map { DeletedTranscript(it,now) } + trash)
    }
    fun restore(id: String): HistoryArchive {
        val entry = trash.firstOrNull { it.id == id } ?: return this
        val item = entry.transcript
        val current = history.firstOrNull { it.id == item.id && it.provider == item.provider }
        val updated = if (current != null && current.created >= item.created) history else
            (listOf(item) + history.filterNot { it.id == item.id && it.provider == item.provider }).sortedByDescending { it.created }
        return copy(history=updated,trash=trash.filterNot { it.id==id })
    }
    fun expire(days: Int, now: Long): HistoryArchive = if (days == 0) this else
        copy(trash=trash.filter { now-it.deletedAt < days*86_400_000L })
}
