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


/** Apply only the changes made by one window against its last observed durable archive.
 * Never overwrite entries added by another window with a stale full snapshot.
 */
internal fun reconcileHistoryArchive(base: HistoryArchive, local: HistoryArchive, durable: HistoryArchive): HistoryArchive {
    fun key(item: Transcript) = item.id to item.provider
    val before = base.history.associateBy(::key)
    val after = local.history.associateBy(::key)
    val active = durable.history.associateBy(::key).toMutableMap()
    for ((id, old) in before) {
        if (id !in after && active[id]?.created?.let { it <= old.created } == true) active.remove(id)
    }
    for ((id, item) in after) {
        val old = before[id]
        if (item == old) continue
        val current = active[id]
        // A metadata-only edit in a stale window must not resurrect a deleted entry.
        if (current == null && old != null && item.created <= old.created) continue
        if (current == null || item.created > current.created) {
            active[id] = item
        } else if (item.created == current.created) {
            // Preserve a title discovered by either window, without replacing newer captions.
            val title = normalizedVideoTitle(current.title,current.id) ?: normalizedVideoTitle(item.title,item.id)
            active[id] = if (title == null) current else current.copy(title=title)
        }
    }
    val oldTrash = base.trash.associateBy { it.id }
    val newTrash = local.trash.associateBy { it.id }
    val deleted = durable.trash.associateBy { it.id }.toMutableMap()
    for (id in oldTrash.keys - newTrash.keys) deleted.remove(id)
    for ((id, entry) in newTrash) if (oldTrash[id] != entry) deleted[id] = entry
    return HistoryArchive(mergeHistory(active.values.toList(),emptyList()),deleted.values.sortedByDescending { it.deletedAt })
}
