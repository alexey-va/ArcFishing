package ru.arc.fishing

import ru.arc.core.BoundedAsyncExecutor
import ru.arc.paper.redis.PaperRedisClient
import ru.arc.redis.RedisOperations
import ru.arc.redis.safety.RedisHashDecision
import ru.arc.redis.safety.RedisHashUpdateResult
import ru.arc.redis.safety.RedisHashUpdater
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.RejectedExecutionException

internal data class JournalEntry(
    val count: Int,
    val bestMm: Int,
    val firstAt: Long,
    val firstSpot: String,
    val bestAt: Long,
)

internal typealias Journal = Map<String, JournalEntry>

/**
 * One versioned Redis hash field per player, shared by every backend.
 * Calls may start on a gameplay thread. Futures complete off-thread in the normal Redis path.
 * The owner retains the borrowed Redis lease through [drain] and closes it afterwards.
 */
internal class JournalStore(private val redis: RedisOperations) {
    constructor(client: PaperRedisClient) : this(client as RedisOperations)

    private val worker = BoundedAsyncExecutor("arc-fishing-journal", capacity = MAX_PENDING)
    private val updater = RedisHashUpdater(redis, STORAGE_KEY, journalCodec)
    private val admission = Any()
    private val pending = mutableSetOf<CompletableFuture<*>>()
    private val drained = CompletableFuture<Void>()
    private var closing = false

    // A client lease can exist before a single connection to the server has succeeded.
    fun probe(): CompletableFuture<Boolean> = submit {
        redis.loadMapEntries(STORAGE_KEY, "_health").thenApply { it.size == 1 }
    }

    fun load(id: UUID): CompletableFuture<Journal> = submit {
        redis.loadMapEntries(STORAGE_KEY, id.toString()).thenApply { values ->
            require(values.size == 1) { "Unexpected fishing journal lookup result" }
            values.single()?.let(journalCodec::decode)?.entries.orEmpty()
        }
    }

    /** A successful future confirms the journal update. Retry with the original capture values and ID. */
    fun record(id: UUID, species: String, mm: Int, spot: String, now: Long, catchId: UUID): CompletableFuture<JournalEntry> =
        submit {
            val caught = JournalCatch(species, mm, spot, now).also(JournalCatch::validate)
            val receiptId = catchId.toString()
            updater.update(id.toString()) { current ->
                val state = current ?: JournalState(emptyMap(), emptyMap(), NO_RETIRED_CATCHES)
                val receipt = state.recent[receiptId]
                if (receipt == null) {
                    RedisHashDecision.Write(state.record(receiptId, caught))
                } else {
                    require(receipt == caught) { "Fishing catch ID was reused with different capture values" }
                    RedisHashDecision.Reject
                }
            }.thenApply { result ->
                val state = when (result) {
                    is RedisHashUpdateResult.Changed -> result.after
                    is RedisHashUpdateResult.Rejected -> result.current
                    is RedisHashUpdateResult.Unchanged -> result.current
                    is RedisHashUpdateResult.Contended -> error("Fishing journal update was contended")
                }
                checkNotNull(state).entries.getValue(species)
            }
        }

    /** Stops admission, awaits accepted Redis operations, then shuts down the local worker. */
    fun drain(): CompletableFuture<Void> {
        val accepted = synchronized(admission) {
            if (closing) return drained.copy()
            closing = true
            pending.toTypedArray()
        }
        CompletableFuture.allOf(*accepted).whenComplete { _, failure ->
            worker.closeAsync().whenComplete { _, closeFailure ->
                if (failure != null && closeFailure != null) failure.addSuppressed(closeFailure)
                val problem = failure ?: closeFailure
                if (problem == null) drained.complete(null) else drained.completeExceptionally(problem)
            }
        }
        return drained.copy()
    }

    private fun <T> submit(action: () -> CompletableFuture<T>): CompletableFuture<T> {
        val completion = CompletableFuture<T>()
        synchronized(admission) {
            if (closing || pending.size >= MAX_PENDING) {
                val reason = if (closing) "Fishing journal is closing" else "Fishing journal is busy"
                return CompletableFuture.failedFuture(RejectedExecutionException(reason))
            }
            pending.add(completion)
        }
        worker.submit(action).thenCompose { it }.whenComplete { value, failure ->
            if (failure == null) completion.complete(value) else completion.completeExceptionally(failure)
            synchronized(admission) { pending.remove(completion) }
        }
        return completion.copy()
    }

    private companion object {
        const val STORAGE_KEY = "arc:fishing:journal:v1"
        const val MAX_PENDING = 32
    }
}
