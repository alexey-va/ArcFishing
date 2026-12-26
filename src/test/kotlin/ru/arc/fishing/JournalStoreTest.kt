package ru.arc.fishing

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import ru.arc.redis.InMemoryRedis
import ru.arc.redis.RedisOperations
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionException
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class JournalStoreTest {
    @Test
    fun `a real read rather than just opening a lease gates availability and never creates a player`() {
        val fake = InMemoryRedis()
        val unavailable = object : RedisOperations by fake {
            override fun loadMapEntries(key: String, vararg mapKeys: String): CompletableFuture<List<String?>> =
                CompletableFuture.failedFuture(IllegalStateException("Backend offline"))
        }
        withStore(unavailable) { store ->
            assertThrows(CompletionException::class.java) { store.probe().join() }
        }
        withStore(fake) { store -> assertTrue(store.probe().join()) }
        assertTrue(fake.saveOperations.isEmpty())
    }

    @Test
    fun `backends share counts and keep earliest catch and earliest best`() {
        val redis = InMemoryRedis()
        val player = UUID.randomUUID()
        withStore(redis) { spawn ->
            withStore(redis) { survival ->
                assertTrue(spawn.load(player).join().isEmpty())
                assertEquals(JournalEntry(1, 200, 300, "lake", 300), spawn.recordCatch(player).join())
                survival.recordCatch(player, mm = 120, spot = "river", at = 100).join()
                spawn.recordCatch(player, mm = 320, at = 500).join()
                survival.recordCatch(player, mm = 320, at = 450).join()
                spawn.recordCatch(player, species = "salmon", mm = 310, at = 600).join()

                val expected = mapOf(
                    "carp" to JournalEntry(4, 320, 100, "river", 450),
                    "salmon" to JournalEntry(1, 310, 600, "lake", 600),
                )
                assertEquals(expected, survival.load(player).join())
                assertEquals(expected, spawn.load(player).join())
                assertTrue(spawn.load(UUID.randomUUID()).join().isEmpty())
            }
        }
    }

    @Test
    fun `committed catch with lost reply is safe to retry on the other backend`() {
        val fake = InMemoryRedis()
        val redis = object : RedisOperations by fake {
            override fun compareAndSetMapEntry(
                key: String, mapKey: String, expectedValue: String?, replacementValue: String?,
            ): CompletableFuture<Boolean> = fake.compareAndSetMapEntry(key, mapKey, expectedValue, replacementValue)
                .thenApply { error("Lost Redis reply") }
        }
        val player = UUID.randomUUID()
        val catchId = UUID.randomUUID()

        withStore(redis) { store ->
            assertThrows(CompletionException::class.java) { store.recordCatch(player, id = catchId).join() }
        }
        withStore(fake) { store ->
            assertEquals(1, store.recordCatch(player, id = catchId).join().count)
            val mismatched = assertThrows(CompletionException::class.java) {
                store.recordCatch(player, species = "salmon", id = catchId).join()
            }
            assertInstanceOf(IllegalArgumentException::class.java, mismatched.cause)
            assertEquals(setOf("carp"), store.load(player).join().keys)
            assertEquals(1, fake.saveOperations.size)
        }
    }

    @Test
    fun `older retry stays rejected when its receipt has been evicted`() {
        val redis = InMemoryRedis()
        val player = UUID.randomUUID()
        val first = UUID.randomUUID()
        withStore(redis) { store ->
            store.recordCatch(player, at = 1, id = first).join()
            for (at in 2L..129L) store.recordCatch(player, at = at).join()

            val stale = assertThrows(CompletionException::class.java) {
                store.recordCatch(player, at = 1, id = first).join()
            }
            assertInstanceOf(IllegalArgumentException::class.java, stale.cause)
            assertEquals(JournalEntry(129, 200, 1, "lake", 1), store.load(player).join().getValue("carp"))
            assertEquals(129, redis.saveOperations.size)
        }
    }

    @Test
    fun `two backends retry from the winning snapshot without losing progress`() {
        val redis = ConcurrentCas(InMemoryRedis())
        val player = UUID.randomUUID()
        withStore(redis) { spawn ->
            withStore(redis) { survival ->
                val one = spawn.recordCatch(player, at = 100)
                val two = survival.recordCatch(player, mm = 330, spot = "river", at = 200)
                assertEquals(setOf(1, 2), setOf(one.get(5, TimeUnit.SECONDS).count, two.get(5, TimeUnit.SECONDS).count))
                assertEquals(3, redis.casCalls.get())
                assertEquals(JournalEntry(2, 330, 100, "lake", 200), survival.load(player).join().getValue("carp"))
            }
        }
    }

    @Test
    fun `simultaneous delivery of one catch counts once`() {
        val redis = ConcurrentCas(InMemoryRedis())
        val player = UUID.randomUUID()
        val catchId = UUID.randomUUID()
        withStore(redis) { spawn ->
            withStore(redis) { survival ->
                val one = spawn.recordCatch(player, id = catchId)
                val two = survival.recordCatch(player, id = catchId)
                assertEquals(1, one.get(5, TimeUnit.SECONDS).count)
                assertEquals(1, two.get(5, TimeUnit.SECONDS).count)
                assertEquals(2, redis.casCalls.get())
                assertEquals(1, spawn.load(player).join().getValue("carp").count)
            }
        }
    }

    @Test
    fun `corrupt value prevents reads and writes without replacing the snapshot`() {
        val redis = InMemoryRedis()
        val player = UUID.randomUUID()
        withStore(redis) { store ->
            store.recordCatch(player).join()
            val valid = redis.getHash(JOURNAL_KEY).getValue(player.toString())
            val invalid = listOf(
                "{invalid",
                valid.replace("\"count\":1", "\"count\":1.5"),
                valid.replace("\"count\":1", "\"count\":\"1\""),
                valid.replace("\"count\":1", "\"count\":2147483648"),
                " ".repeat(200 * 1024) + valid,
            )
            for (raw in invalid) {
                redis.setHash(JOURNAL_KEY, mapOf(player.toString() to raw))
                assertThrows(CompletionException::class.java) { store.load(player).join() }
                assertThrows(CompletionException::class.java) { store.recordCatch(player).join() }
                assertEquals(raw, redis.getHash(JOURNAL_KEY).getValue(player.toString()))
            }
            assertEquals(1, redis.saveOperations.size)
        }
    }

    @Test
    fun `failed load and failed write surface and a new attempt can recover`() {
        val redis = InMemoryRedis()
        val player = UUID.randomUUID()
        val catchId = UUID.randomUUID()
        withStore(redis) { store ->
            redis.failOnLoad = true
            assertThrows(CompletionException::class.java) { store.load(player).join() }
            assertThrows(CompletionException::class.java) { store.recordCatch(player, id = catchId).join() }
            redis.failOnLoad = false
            redis.failOnSave = true
            assertThrows(CompletionException::class.java) { store.recordCatch(player, id = catchId).join() }
            assertTrue(redis.getHash(JOURNAL_KEY).isEmpty())
            redis.failOnSave = false
            assertEquals(1, store.recordCatch(player, id = catchId).join().count)
        }
    }

    @Test
    fun `contention has a finite retry budget and returns a failure`() {
        val fake = InMemoryRedis()
        val casCalls = AtomicInteger()
        val redis = object : RedisOperations by fake {
            override fun compareAndSetMapEntry(
                key: String, mapKey: String, expectedValue: String?, replacementValue: String?,
            ): CompletableFuture<Boolean> {
                casCalls.incrementAndGet()
                return CompletableFuture.completedFuture(false)
            }
        }
        withStore(redis) { store ->
            val result = store.recordCatch(UUID.randomUUID())
            assertThrows(CompletionException::class.java) { result.orTimeout(5, TimeUnit.SECONDS).join() }
            assertTrue(result.isCompletedExceptionally)
            assertEquals(12, casCalls.get())
            assertTrue(fake.getHash(JOURNAL_KEY).isEmpty())
        }
    }

    @Test
    fun `drain waits for the accepted write after the caller cancelled its future`() {
        val fake = InMemoryRedis()
        val arrived = CompletableFuture<Void>()
        val release = CompletableFuture<Void>()
        val redis = object : RedisOperations by fake {
            override fun compareAndSetMapEntry(
                key: String, mapKey: String, expectedValue: String?, replacementValue: String?,
            ): CompletableFuture<Boolean> {
                arrived.complete(null)
                return release.thenCompose { fake.compareAndSetMapEntry(key, mapKey, expectedValue, replacementValue) }
            }
        }
        val player = UUID.randomUUID()
        val store = JournalStore(redis)
        try {
            val catch = store.recordCatch(player)
            arrived.get(5, TimeUnit.SECONDS)
            assertTrue(catch.cancel(true))
            val drained = store.drain()
            assertFalse(drained.isDone)
            val failure = assertThrows(CompletionException::class.java) { store.load(player).join() }
            assertInstanceOf(RejectedExecutionException::class.java, failure.cause)
            release.complete(null)
            drained.get(5, TimeUnit.SECONDS)
            assertEquals(1, fake.saveOperations.size)
        } finally {
            release.complete(null)
            store.drain().get(5, TimeUnit.SECONDS)
        }
    }

    @Test
    fun `overload is reported and an in-flight transport failure reaches the drain`() {
        val fake = InMemoryRedis()
        val response = CompletableFuture<List<String?>>()
        val redis = object : RedisOperations by fake {
            override fun loadMapEntries(key: String, vararg mapKeys: String) = response
        }
        val store = JournalStore(redis)
        try {
            val player = UUID.randomUUID()
            val first = store.recordCatch(player)
            val accepted = List(31) { store.load(player) }
            val overflow = assertThrows(CompletionException::class.java) { store.load(player).join() }
            assertInstanceOf(RejectedExecutionException::class.java, overflow.cause)
            assertFalse(first.isDone)
            assertTrue(accepted.none { it.isDone })

            val drained = store.drain()
            assertFalse(drained.isDone)
            val outage = IllegalStateException("Redis offline")
            response.completeExceptionally(outage)
            val failure = assertThrows(CompletionException::class.java) { drained.orTimeout(5, TimeUnit.SECONDS).join() }
            assertEquals(outage, failure.cause)
            assertTrue(first.isCompletedExceptionally && accepted.all { it.isCompletedExceptionally })
        } finally {
            response.complete(listOf(null))
            store.drain().handle { _, _ -> Unit }.get(5, TimeUnit.SECONDS)
        }
    }

    private inline fun withStore(redis: RedisOperations, test: (JournalStore) -> Unit) {
        val store = JournalStore(redis)
        try {
            test(store)
        } finally {
            store.drain().handle { _, _ -> Unit }.get(5, TimeUnit.SECONDS)
        }
    }

    private fun JournalStore.recordCatch(
        player: UUID,
        species: String = "carp",
        mm: Int = 200,
        spot: String = "lake",
        at: Long = 300,
        id: UUID = UUID.randomUUID(),
    ) = record(player, species, mm, spot, at, id)

    private class ConcurrentCas(private val fake: InMemoryRedis) : RedisOperations by fake {
        val casCalls = AtomicInteger()
        private val gate = CompletableFuture<Void>()

        override fun compareAndSetMapEntry(
            key: String, mapKey: String, expectedValue: String?, replacementValue: String?,
        ): CompletableFuture<Boolean> {
            if (casCalls.incrementAndGet() == 2) gate.complete(null)
            return gate.orTimeout(5, TimeUnit.SECONDS).thenCompose {
                fake.compareAndSetMapEntry(key, mapKey, expectedValue, replacementValue)
            }
        }
    }

    private companion object {
        const val JOURNAL_KEY = "arc:fishing:journal:v1"
    }
}
