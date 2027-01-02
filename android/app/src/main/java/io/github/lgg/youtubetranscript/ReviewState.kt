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
    fun retrieved(item: Transcript, sharing: Boolean): Transcript {
        val existing=history.firstOrNull { it.id==item.id && it.provider==item.provider }
        val inherited=existing ?: if(sharing) history.filter { it.id==item.id && !it.manualTitle.isNullOrBlank() }
            .maxWithOrNull(compareBy<Transcript> { it.manualTitleEdited != null }.thenBy { it.manualTitleEdited }.thenBy { it.created }.thenBy { it.provider.name }) else null
        val fresh=normalizedVideoTitle(item.title,item.id).takeUnless { item.titleNeedsLookup }
        return item.copy(title=fresh ?: existing?.let { normalizedVideoTitle(it.title,it.id) } ?: knownVideoTitle(history,item.id).orEmpty(),
            manualTitle=inherited?.manualTitle,manualTitleEdited=inherited?.manualTitleEdited,
            titleNeedsLookup=fresh==null || item.titleNeedsLookup)
    }
    fun editTitle(item: Transcript, value: String?, sharing: Boolean, now: Long): HistoryArchive {
        if(value!=null && value.isBlank()) return this
        val title=value?.trim()?.take(500)?.takeIf { it.isNotBlank() }
        fun matches(t:Transcript)=t.id==item.id && (sharing || t.provider==item.provider)
        fun update(t:Transcript)=t.copy(manualTitle=title,manualTitleEdited=if(title==null) null else now)
        return copy(history=history.map { if(matches(it)) update(it) else it },
            trash=if(sharing) trash.map { if(matches(it.transcript)) it.copy(transcript=update(it.transcript)) else it } else trash)
    }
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
internal fun reconcileHistoryArchive(base: HistoryArchive, local: HistoryArchive, durable: HistoryArchive, sharing:Boolean=true): HistoryArchive {
    fun key(item: Transcript) = item.id to item.provider
    val before = base.history.associateBy(::key)
    val after = local.history.associateBy(::key)
    val active = durable.history.associateBy(::key).toMutableMap()
    for ((id, old) in before) {
        if (id !in after && active[id]?.created?.let { it <= old.created } == true) active.remove(id)
    }
    for ((id, item) in after.entries.sortedBy { it.key !in before }) {
        val old = before[id]
        if (item == old) continue
        val current = active[id]
        // A metadata-only edit in a stale window must not resurrect a deleted entry.
        if (current == null && old != null && item.created <= old.created) continue
        if (current == null) {
            val restored=base.trash.firstOrNull { it.transcript.id==item.id && it.transcript.provider==item.provider && it.transcript.created==item.created && local.trash.none { row -> row.id==it.id } }
            val durableRestore=restored?.let { row -> durable.trash.firstOrNull { it.id==row.id }?.transcript }
            // A restore must use the durable trash row, not a stale snapshot of
            // a permanently removed or previously restored item.
            if (restored!=null && durableRestore==null) continue
            active[id]=durableRestore ?: HistoryArchive(active.values.toList()).retrieved(item,sharing)
            continue
        }
        val restored=base.trash.firstOrNull { it.transcript.id==item.id && it.transcript.provider==item.provider && it.transcript.created==item.created && local.trash.none { row -> row.id==it.id } }
        if(restored!=null) {
            val durableRestore=durable.trash.firstOrNull { it.id==restored.id }?.transcript
            if(durableRestore!=null && durableRestore.created>current.created) active[id]=durableRestore
            continue
        }
        val retrieval = old==null || item.created!=old.created
        val metadata = old!=null && item.created==current.created && (item.title!=old.title || item.titleNeedsLookup!=old.titleNeedsLookup) &&
            (!item.titleNeedsLookup || current.titleNeedsLookup || normalizedVideoTitle(current.title,current.id)==null)
        val edited = old!=null && (item.manualTitle!=old.manualTitle || item.manualTitleEdited!=old.manualTitleEdited)
        val next = if(retrieval && item.created>current.created) {
            HistoryArchive(active.values.toList()).retrieved(item,sharing)
        } else if(metadata) current.copy(title=item.title,titleNeedsLookup=item.titleNeedsLookup) else current
        active[id]=next.copy(manualTitle=if(edited) item.manualTitle else current.manualTitle,
            manualTitleEdited=if(edited) item.manualTitleEdited else current.manualTitleEdited)
    }
    val oldTrash = base.trash.associateBy { it.id }
    val newTrash = local.trash.associateBy { it.id }
    val deleted = durable.trash.associateBy { it.id }.toMutableMap()
    for (id in oldTrash.keys - newTrash.keys) deleted.remove(id)
    for ((id, entry) in newTrash) {
        val old=oldTrash[id]
        if(old==entry) continue
        val current=deleted[id]
        if(old!=null && current==null) {
            val restored=active[key(entry.transcript)]
            if(restored!=null && restored.created==entry.transcript.created &&
                old.transcript!=entry.transcript && !entry.transcript.titleNeedsLookup &&
                (old.transcript.title!=entry.transcript.title || old.transcript.titleNeedsLookup)) {
                active[key(restored)]=restored.copy(title=entry.transcript.title,titleNeedsLookup=false)
            }
            continue
        }
        if(old==null || current==null) {
            val previous=before[key(entry.transcript)]
            val latest=durable.history.firstOrNull { key(it)==key(entry.transcript) && it.created==entry.transcript.created }
            val moved=if(previous!=null && latest!=null && previous.created==entry.transcript.created) {
                val manualChanged=previous.manualTitle!=entry.transcript.manualTitle || previous.manualTitleEdited!=entry.transcript.manualTitleEdited
                val automaticChanged=(previous.title!=entry.transcript.title || previous.titleNeedsLookup!=entry.transcript.titleNeedsLookup) &&
                    (!entry.transcript.titleNeedsLookup || latest.titleNeedsLookup || normalizedVideoTitle(latest.title,latest.id)==null)
                entry.transcript.copy(
                    manualTitle=if(manualChanged) entry.transcript.manualTitle else latest.manualTitle,
                    manualTitleEdited=if(manualChanged) entry.transcript.manualTitleEdited else latest.manualTitleEdited,
                    title=if(automaticChanged) entry.transcript.title else latest.title,
                    titleNeedsLookup=if(automaticChanged) entry.transcript.titleNeedsLookup else latest.titleNeedsLookup)
            } else entry.transcript
            deleted[id]=entry.copy(transcript=moved); continue
        }
        val edited=old.transcript.manualTitle!=entry.transcript.manualTitle || old.transcript.manualTitleEdited!=entry.transcript.manualTitleEdited
        val enriched=(old.transcript.title!=entry.transcript.title || old.transcript.titleNeedsLookup!=entry.transcript.titleNeedsLookup) &&
            (!entry.transcript.titleNeedsLookup || current.transcript.titleNeedsLookup || normalizedVideoTitle(current.transcript.title,current.transcript.id)==null)
        deleted[id]=current.copy(transcript=current.transcript.copy(
            title=if(enriched) entry.transcript.title else current.transcript.title,
            titleNeedsLookup=if(enriched) entry.transcript.titleNeedsLookup else current.transcript.titleNeedsLookup,
            manualTitle=if(edited) entry.transcript.manualTitle else current.transcript.manualTitle,
            manualTitleEdited=if(edited) entry.transcript.manualTitleEdited else current.transcript.manualTitleEdited))
    }
    for ((identity,old) in before) {
        val edited=after[identity] ?: continue
        val manualChanged=edited.manualTitle!=old.manualTitle || edited.manualTitleEdited!=old.manualTitleEdited
        val enriched=edited.created==old.created && !edited.titleNeedsLookup &&
            (edited.title!=old.title || old.titleNeedsLookup)
        if(!manualChanged && !enriched) continue
        // Follow only the same retrieval if it was moved concurrently.
        for ((key,row) in deleted.toMap()) if(row.transcript.id==old.id && row.transcript.provider==old.provider && row.transcript.created==old.created &&
            base.trash.none { it.id==row.id }) {
            deleted[key]=row.copy(transcript=row.transcript.copy(
                manualTitle=if(manualChanged) edited.manualTitle else row.transcript.manualTitle,
                manualTitleEdited=if(manualChanged) edited.manualTitleEdited else row.transcript.manualTitleEdited,
                title=if(enriched) edited.title else row.transcript.title,
                titleNeedsLookup=if(enriched) false else row.transcript.titleNeedsLookup))
        }
    }
    return HistoryArchive(active.values.sortedByDescending { it.created },deleted.values.sortedByDescending { it.deletedAt })
}

/** An explicit edit/reset is an operation, not a diff of the rows visible to one
 * window. Replay it in order under the storage lock, including newly discovered
 * provider rows and trash. A reset on an already blank row is still an edit. */
internal data class TitleEdit(val item:Transcript,val value:String?,val sharing:Boolean,val now:Long) {
    fun apply(archive:HistoryArchive)=archive.editTitle(item,value,sharing,now)
}
internal data class ArchiveChange(val base:HistoryArchive,val local:HistoryArchive,val titleEdit:TitleEdit?=null) {
    fun apply(durable:HistoryArchive,sharing:Boolean):HistoryArchive =
        titleEdit?.apply(durable) ?: reconcileHistoryArchive(base,local,durable,sharing)
}
