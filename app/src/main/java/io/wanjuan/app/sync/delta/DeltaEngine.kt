package io.wanjuan.app.sync.delta

import io.wanjuan.app.sync.*
import io.wanjuan.app.sync.local.SyncDeltaState
import io.wanjuan.app.sync.model.SyncObjectType
import io.wanjuan.app.sync.model.SyncResult
import io.wanjuan.app.sync.remote.SyncRemoteRead
import io.wanjuan.app.utils.GSON
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.util.UUID

/** One durable field-delta pipeline for every synchronized object, including reading progress. */
class DeltaEngine(
    private val local: DeltaLocal,
    private val remote: DeltaRemote,
    private val target: String,
    private val clock: SyncClock,
    private val legacy: suspend () -> Map<SyncIdentity, String> = { emptyMap() },
    private val progress: SyncProgressTracker = SyncProgressTracker(),
    private val reusePullForUpload: Boolean = false
) {
    private var pulledBase: Pair<SyncRemoteRead, DeltaHead>? = null
    private fun SyncDeltaState.identity() = SyncIdentity(objectType, objectId)
    private fun pendingCount() = local.pendingCount(target)
    fun hasPending(): Boolean = pendingCount() > 0

    fun capture(): Int {
        local.transaction { captureStates() }
        progress.pendingBooks(local.pendingBookIds(target))
        return pendingCount()
    }

    private fun captureStates(): MutableMap<SyncIdentity, SyncDeltaState> {
        val current = local.snapshots()
        val states = local.states(target).associateBy { it.identity() }.toMutableMap()
        val deletions = local.deletions()
        for (id in states.keys + current.keys + deletions) {
            val previous = states[id] ?: SyncDeltaState(target, id.objectType, id.objectId)
            val value = current[id]
            if (value == previous.observedJson && id !in deletions) continue
            if (id !in deletions && previous.pendingId == null && previous.inFlightChange == null &&
                DeltaCodec.sameContent(id.objectType, value, previous.observedJson)) {
                val observed = previous.copy(observedJson = value)
                local.save(observed)
                states[id] = observed
                continue
            }
            if (value == null && !local.canDelete(id)) {
                val replaced = id.objectType == SyncObjectType.Book && previous.observedJson != null &&
                    current.any { (other, json) -> other.objectType == SyncObjectType.Book && other != id &&
                        DeltaCodec.isSourceReplacement(previous.observedJson, json) }
                if (!replaced) continue
            }
            val explicitDelete = id in deletions && !(previous.pendingCreate && previous.remoteJson == null && previous.inFlightChange == null)
            val same = previous.inFlightChange == null && !explicitDelete && (DeltaCodec.sameContent(id.objectType, value, previous.remoteJson) ||
                (previous.remoteJson == null && value != null && DeltaCodec.isEmptyOrder(id.objectType, value)))
            val updated = previous.copy(
                observedJson = value,
                pendingId = if (same) null else UUID.randomUUID().toString(),
                pendingJson = if (same) null else value,
                pendingDelete = !same && value == null,
                pendingCreate = !same && value != null && ((previous.pendingId != null && previous.pendingCreate) || previous.observedJson == null)
            )
            local.save(updated)
            states[id] = updated
        }
        local.consumeLegacyQueue()
        return states
    }

    suspend fun pull(result: SyncResult.Mutable = SyncResult.Mutable()): SyncResult {
        pulledBase = null
        try {
            val base = pullHead(result)
            if (reusePullForUpload) pulledBase = base
            return result.toResult()
        } finally { remote.trimCache() }
    }

    private suspend fun pullHead(result: SyncResult.Mutable): Pair<SyncRemoteRead, DeltaHead> {
        progress.phase(SyncPhase.CheckingCursor)
        val versionedHead = remote.head()
        val (_, head) = versionedHead
        var cursor = local.cursor(target)
        if (!cursor.legacyImported) {
            val downloadedBefore = progress.snapshot().downloaded
            importLegacy(legacy())
            result.downloaded += (progress.snapshot().downloaded - downloadedBefore).coerceAtLeast(0)
            cursor = local.cursor(target)
        }
        if (head.timestamp == 0L) {
            check(cursor.timestamp == 0L) { "Remote sync journal was removed; refusing to advance the cursor" }
            progress.phase(SyncPhase.Capturing)
            recoverMissingBooks()
            return versionedHead
        }
        check(head.timestamp >= cursor.timestamp) { "Remote sync journal moved backwards" }
        val chain = remote.chain(head, DeltaHead(cursor.timestamp, cursor.block)) { value ->
            progress.read(fromCache = value.reused)
            if (!value.reused) result.downloaded++
        }
        val batch = arrayListOf<Pair<DeltaHead, DeltaBlock>>()
        var batchBytes = 0L
        suspend fun applyBatch() {
            if (batch.isEmpty()) return
            currentCoroutineContext().ensureActive()
            applyBlocks(batch, result)
            repeat(batch.size) { progress.applied() }
            batch.clear()
            batchBytes = 0
        }
        chain.asReversed().forEach { position ->
            val value = remote.readBlock(position)
            if (batch.size >= 16 || (batch.isNotEmpty() && batchBytes + value.bytes > 2 * 1024 * 1024)) applyBatch()
            batch += position to value.block
            batchBytes += value.bytes
        }
        applyBatch()
        progress.phase(SyncPhase.Capturing)
        recoverMissingBooks()
        result.pending = pendingCount()
        return versionedHead
    }

    suspend fun flush(): SyncResult = try { flushChanges() } finally { remote.trimCache() }

    private suspend fun flushChanges(): SyncResult {
        val result = SyncResult.Mutable()
        progress.phase(SyncPhase.Capturing)
        if (!local.cursor(target).legacyImported) pull(result)
        val base = pulledBase
        pulledBase = null
        if (capture() == 0) return result.toResult()
        repeat(6) { attempt ->
            currentCoroutineContext().ensureActive()
            val cursorBeforeUpload = local.cursor(target)
            val cached = base?.takeIf { (_, head) ->
                attempt == 0 && cursorBeforeUpload.legacyImported &&
                    head.timestamp == cursorBeforeUpload.timestamp && head.block == cursorBeforeUpload.block
            }
            // Only a successful CAS on the original SHA/ETag can publish this candidate.
            // On conflict, pull the intervening changes and rebuild the queue before retrying.
            val (revision, head) = cached ?: pullHead(result)
            if (cached == null && capture() == 0) return result.toResult().copy(pending = 0)
            val cursor = local.cursor(target)
            check(head.timestamp == cursor.timestamp && head.block == cursor.block) { "Pulled sync head does not match local cursor" }
            progress.phase(SyncPhase.PreparingUpload)
            var bytes = 0L
            val queued = arrayListOf<SyncDeltaState>()
            val changes = arrayListOf<DeltaChange>()
            for (state in local.pending(target, 64)) {
                val change = state.inFlightChange?.let { GSON.fromJson(it, DeltaChange::class.java) }
                    ?: DeltaChange(requireNotNull(state.pendingId), state.objectType, state.objectId,
                        delete = state.pendingDelete, create = state.pendingCreate || state.remoteJson == null,
                        fields = state.pendingJson?.let { DeltaCodec.fields(state.objectType, state.remoteJson, it) }.orEmpty())
                val size = DeltaRemote.wireJson.toJson(change).toByteArray(Charsets.UTF_8).size
                if (queued.isNotEmpty() && bytes + size > 2 * 1024 * 1024) break
                bytes += size
                queued += state
                changes += change
            }
            if (queued.isEmpty()) return result.toResult().copy(pending = 0)
            val bookIds = changes.filter { it.type == SyncObjectType.Book }.map { it.objectId }
            progress.booksStage(bookIds, 0.12f)
            val bootstrap = if (head.timestamp == 0L) local.states(target).mapNotNull { state ->
                state.remoteJson?.let { DeltaChange("bootstrap:${state.objectType}:${state.objectId}",
                    state.objectType, state.objectId, create = true, fields = DeltaCodec.fields(state.objectType, null, it)) }
            } else emptyList()
            // Keep an immutable operation until its publication is known. A user may undo an
            // edit while the response is lost; that undo must become a compensating delta.
            local.transaction {
                queued.zip(changes).forEach { (state, change) ->
                    if (state.inFlightChange == null) local.save(state.copy(
                        inFlightChange = GSON.toJson(change), inFlightValue = state.pendingJson))
                }
            }
            val batches = arrayListOf<MutableList<DeltaChange>>()
            var batchBytes = 0
            (bootstrap + changes).forEach { change ->
                val size = DeltaRemote.wireJson.toJson(change).toByteArray(Charsets.UTF_8).size
                if (batches.isEmpty() || batches.last().size >= 64 || batchBytes.toLong() + size > 2 * 1024 * 1024) {
                    batches += arrayListOf<DeltaChange>()
                    batchBytes = 0
                }
                batches.last() += change
                batchBytes += size
            }
            var published = head
            progress.upload(0, changes.size, result.uploaded, result.failed)
            val prepared = batches.map { batch ->
                check(published.timestamp < Long.MAX_VALUE) { "Sync timestamp overflow" }
                val block = DeltaBlock(maxOf(clock.now(), published.timestamp + 1), published, batch)
                published = DeltaHead(block.timestamp, remote.writeBlock(block))
                progress.booksStage(batch.filter { it.type == SyncObjectType.Book }.map { it.objectId }, 0.65f)
                published to block
            }
            progress.phase(SyncPhase.Publishing)
            if (remote.publish(revision, published, prepared)) {
                progress.phase(SyncPhase.Confirming)
                progress.booksStage(bookIds, 0.9f)
                prepared.chunked(16).forEach { applyBlocks(it, result) }
                recoverMissingBooks()
                result.uploaded += changes.size
                result.pending = pendingCount()
                progress.upload(changes.size, changes.size, result.uploaded, result.failed, SyncPhase.Confirming)
                return result.toResult()
            }
            // This CAS was definitively rejected. Freshly prepared operations must be diffed
            // again against the next head (e.g. a title edit for a now-obsolete chapter).
            // Preserve older operations whose publication outcome is still unknown.
            val rejected = queued.filter { it.inFlightChange == null }.mapTo(hashSetOf()) { it.pendingId }
            if (rejected.isNotEmpty()) local.transaction {
                local.pending(target).forEach { state ->
                    val operation = state.inFlightChange?.let { GSON.fromJson(it, DeltaChange::class.java) }
                    if (operation != null && operation.id in rejected) {
                        local.save(state.copy(inFlightChange = null, inFlightValue = null))
                    }
                }
            }
        }
        error("Concurrent sync writes did not settle; local changes remain pending")
    }

    private fun importLegacy(objects: Map<SyncIdentity, String>) {
        local.transaction {
            capture()
            val states = local.states(target).associateBy { it.identity() }
            objects.forEach { (identity, json) ->
                val state = states[identity] ?: SyncDeltaState(target, identity.objectType, identity.objectId)
                // During upgrade identical old objects become the baseline, not a new upload.
                val desired = state.pendingJson ?: json
                val updated = state.copy(remoteJson = json,
                    pendingId = if (desired == json && !state.pendingDelete) null else state.pendingId,
                    pendingJson = if (desired == json) null else state.pendingJson,
                    pendingCreate = false)
                local.save(updated)
            }
            applyStates(local.states(target).filter { it.identity() in objects }, 1L, SyncResult.Mutable()) { completed, total ->
                progress.phase(SyncPhase.MigratingApplying, completed, total)
            }
            observeApplied()
            local.saveCursor(local.cursor(target).copy(legacyImported = true))
        }
    }

    private fun applyBlocks(blocks: List<Pair<DeltaHead, DeltaBlock>>, result: SyncResult.Mutable) {
        local.transaction {
            // Room serializes this bounded transaction against user edits. Capture once, replay
            // every operation in order, then observe once; never collapse delete/re-add history.
            val states = captureStates()
            blocks.forEach { (head, block) ->
                val affected = linkedSetOf<SyncIdentity>()
                block.changes.forEach { change ->
                    require(change.type in SyncObjectSelection.all && change.objectId.matches(Regex("[A-Za-z0-9_.-]+")) && change.id.isNotBlank()) { "Invalid delta identity" }
                    val id = SyncIdentity(change.type, change.objectId)
                    val old = states[id] ?: SyncDeltaState(target, id.objectType, id.objectId)
                    val flight = old.inFlightChange?.let { GSON.fromJson(it, DeltaChange::class.java) }
                    val cloud = when {
                        change.delete -> null
                        old.remoteJson == null && !change.create -> null // A stale edit must not resurrect a deleted object.
                        else -> DeltaCodec.applyChange(id.objectType, old.remoteJson, change.fields, block.timestamp)
                    }
                    val acknowledged = old.pendingId == change.id
                    val discardEdit = change.delete && old.pendingId != null && !old.pendingCreate && !old.pendingDelete
                    val flightAcknowledged = flight?.id == change.id
                    // A delete targeting the previous shelf membership cannot remove a new membership.
                    // Keep a newer local undo when replaying our own create after a lost acknowledgement.
                    val restoredBook = change.type == SyncObjectType.Book && change.create && !change.delete &&
                        old.remoteJson == null && !flightAcknowledged
                    val obsoleteDelete = restoredBook && old.pendingDelete
                    var pendingId = old.pendingId?.takeUnless { acknowledged || discardEdit || obsoleteDelete }
                    val remainingFlight = old.inFlightChange.takeUnless {
                        flightAcknowledged || discardEdit || (restoredBook && flight?.delete == true)
                    }
                    var desired = when {
                        pendingId == null -> cloud
                        old.pendingDelete -> null
                        cloud == null && !old.pendingCreate -> null
                        else -> DeltaCodec.rebase(id.objectType, old.remoteJson, requireNotNull(old.pendingJson), cloud)
                    }
                    if (pendingId != null && !old.pendingDelete && flight != null && old.pendingId != flight.id &&
                        old.pendingJson != null && desired != null) {
                        desired = DeltaCodec.rebase(id.objectType, old.inFlightValue, old.pendingJson, desired)
                    }
                    if (DeltaCodec.sameContent(id.objectType, desired, cloud) && remainingFlight == null) pendingId = null
                    val updated = old.copy(remoteJson = cloud, pendingId = pendingId,
                        pendingJson = desired.takeIf { pendingId != null },
                        pendingDelete = pendingId != null && old.pendingDelete,
                        pendingCreate = pendingId != null && old.pendingCreate && cloud == null,
                        inFlightChange = remainingFlight, inFlightValue = old.inFlightValue.takeIf { remainingFlight != null })
                    local.save(updated)
                    states[id] = updated
                    affected += id
                }
                applyStates(affected.map { states.getValue(it) }, block.timestamp, result)
                local.saveCursor(local.cursor(target).copy(timestamp = head.timestamp, block = head.block, legacyImported = true))
            }
            observeApplied(states)
        }
        progress.pendingBooks(local.pendingBookIds(target))
    }

    private fun applyStates(states: List<SyncDeltaState>, timestamp: Long, result: SyncResult.Mutable,
        onApplied: (Int, Int) -> Unit = { _, _ -> }) {
        fun value(state: SyncDeltaState): String? = if (state.pendingId != null) state.pendingJson else state.remoteJson
        states.sortedWith(compareBy<SyncDeltaState> {
            when {
                value(it) == null -> 0
                it.objectType == SyncObjectType.BookGroup -> 1
                it.objectType == SyncObjectType.Book -> 3
                it.objectType in DeltaCodec.orderTypes -> 4
                else -> 2
            }
        }).forEachIndexed { index, state ->
            when (local.apply(state.identity(), value(state), timestamp)) {
                SyncApplyOutcome.Inserted -> result.inserted++
                SyncApplyOutcome.Deleted -> result.deleted++
                SyncApplyOutcome.Updated, SyncApplyOutcome.Merged -> result.updated++
                SyncApplyOutcome.Skipped -> result.skipped++
            }
            onApplied(index + 1, states.size)
        }
    }

    private fun observeApplied(states: Map<SyncIdentity, SyncDeltaState> = local.states(target).associateBy { it.identity() }) {
        val current = local.snapshots()
        states.values.forEach { state ->
            val observed = current[state.identity()]
            if (state.observedJson != observed) local.save(state.copy(observedJson = observed))
        }
        current.filterKeys { it !in states }.forEach { (id, json) ->
            local.save(SyncDeltaState(target, id.objectType, id.objectId, observedJson = json))
        }
    }

    private fun recoverMissingBooks() {
        local.transaction {
            // Recovery only concerns shelf membership. Do not decode and normalize every
            // source rule (including large chunked payloads) on every unchanged head read.
            val bookTypes = setOf(SyncObjectType.Book)
            val states = local.missingBookStates(target)
            if (states.isEmpty()) return@transaction
            val restored = hashSetOf<SyncIdentity>()
            val timestamp = maxOf(1L, local.cursor(target).timestamp)
            states.forEach { state ->
                // A source replacement can span blocks: retry a previously colliding live
                // book after the old source's deletion, without redownloading its content.
                val value = if (state.pendingId != null) state.pendingJson else state.remoteJson
                if (value != null && !local.canDelete(state.identity()) &&
                    local.apply(state.identity(), value, timestamp) == SyncApplyOutcome.Inserted) restored += state.identity()
            }
            if (restored.isNotEmpty()) {
                val orders = local.states(target, setOf(SyncObjectType.BookshelfOrder))
                orders.forEach { state ->
                    val value = if (state.pendingId != null) state.pendingJson else state.remoteJson
                    if (value != null) { local.apply(state.identity(), value, timestamp); restored += state.identity() }
                }
                val applied = local.snapshots(bookTypes + SyncObjectType.BookshelfOrder)
                (states + orders).filter { it.identity() in restored }.forEach { local.save(it.copy(observedJson = applied[it.identity()])) }
            }
        }
    }
}
