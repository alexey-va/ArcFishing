package ru.arc.fishing

import org.bukkit.plugin.Plugin
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import ru.arc.paper.api.ArcRedisSettings
import ru.arc.paper.redis.PaperRedisClient
import ru.arc.paper.redis.PaperRedisServiceProvider
import ru.arc.paper.testing.MockBukkitTestRuntime
import ru.arc.testing.containers.RedisTestService
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

class JournalRedisIntegrationTest {
    @Test
    fun `spawn and survival read and update the same journal over Redis`() {
        RedisTestService.start().use { redis ->
            MockBukkitTestRuntime.open().use { paper ->
                val host = paper.createSimplePlugin("ARC")
                val consumer = paper.createSimplePlugin("ArcFishing")
                val provider = PaperRedisServiceProvider(host)
                val settings = ArcRedisSettings(redis.endpoint.host, redis.endpoint.port, null, null)
                try {
                    val player = UUID.randomUUID()
                    val catchId = UUID.randomUUID()
                    val first = JournalEntry(1, 200, FIRST_AT, "Пруд у спавна", FIRST_AT)
                    provider.configurePrimary(settings, "spawn")
                    withJournal(consumer) { spawn ->
                        assertTrue(spawn.probe().await())
                        assertTrue(spawn.load(player).await().isEmpty())
                        assertEquals(first, spawn.record(player, "carp", 200, first.firstSpot, FIRST_AT, catchId).await())

                        provider.configurePrimary(settings, "survival")
                        withJournal(consumer) { survival ->
                            assertEquals(2, provider.diagnostics().connectionGroups)
                            assertTrue(survival.probe().await())
                            assertEquals(mapOf("carp" to first), survival.load(player).await())
                            assertEquals(first, survival.record(player, "carp", 200, first.firstSpot, FIRST_AT, catchId).await())

                            val better = first.copy(count = 2, bestMm = 340, bestAt = FIRST_AT + 1_000)
                            assertEquals(better, survival.record(player, "carp", 340, "Река", better.bestAt, UUID.randomUUID()).await())
                            assertEquals(mapOf("carp" to better), spawn.load(player).await())

                            val third = better.copy(count = 3)
                            assertEquals(third, spawn.record(player, "carp", 290, first.firstSpot, FIRST_AT + 2_000, UUID.randomUUID()).await())
                            assertEquals(mapOf("carp" to third), survival.load(player).await())
                        }
                    }
                } finally {
                    provider.closeAsync().await()
                }
            }
        }
    }

    private inline fun withJournal(consumer: Plugin, test: (JournalStore) -> Unit) {
        PaperRedisClient.openPrimary(consumer).use { client ->
            client.init()
            val store = JournalStore(client)
            try {
                test(store)
            } finally {
                store.drain().await()
            }
        }
    }

    private fun <T> CompletableFuture<T>.await(): T = get(10, TimeUnit.SECONDS)

    private companion object {
        const val FIRST_AT = 1_700_000_000_000L
    }
}
