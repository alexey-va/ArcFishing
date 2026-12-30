package ru.arc.fishing

import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import org.bukkit.Material
import org.bukkit.block.BlockFace
import org.bukkit.entity.Player
import org.bukkit.event.block.Action
import org.bukkit.event.player.PlayerFishEvent
import org.bukkit.event.player.PlayerFishEvent.State.CAUGHT_FISH
import org.bukkit.event.player.PlayerFishEvent.State.FISHING
import org.bukkit.event.player.PlayerInteractEvent
import org.bukkit.inventory.EquipmentSlot
import org.bukkit.inventory.ItemStack
import org.bukkit.plugin.java.JavaPlugin
import org.junit.jupiter.api.Test
import org.mockbukkit.mockbukkit.entity.FishHookMock
import org.mockbukkit.mockbukkit.entity.PlayerMock
import ru.arc.paper.testing.MockBukkitTestRuntime
import java.util.UUID

// MockBukkit loads this under its simple name, just like the optional production plugin.
open class ArcEcoJobs : JavaPlugin() {
    val receipts = mutableListOf<Triple<Player, UUID, Int>>()
    val fishCounts = mutableListOf<Int>()
    var fail = false

    fun recordFishingCatch(player: Player, hookId: UUID, vanillaExperience: Int) {
        receipts += Triple(player, hookId, vanillaExperience)
        fishCounts += player.inventory.all(Material.COD).size
        if (fail) error("Unavailable after accepting the catch")
    }
}

class FishingCatchTest {
    @Test
    fun `only the final item grants one receipt with the original bobber and XP before journal work`() = fishing {
        val jobs = paper.loadSimplePlugin(ArcEcoJobs::class.java)
        val hook = cast()
        val caught = catch(hook, xp = 4)
        caught.isCancelled shouldBe true
        caught.expToDrop shouldBe 0
        jobs.receipts.size shouldBe 0
        win()
        catch(hook)
        session.tick()
        jobs.receipts shouldBe listOf(Triple(player, hook.uniqueId, 4))
        jobs.fishCounts shouldBe listOf(1)
        journal shouldBe listOf(hook.uniqueId to 1)
        session.awarded shouldBe 1L
    }

    @Test
    fun `absent disabled and throwing providers leave delivery intact and never replay`() = fishing {
        catch(cast())
        win()
        val jobs = paper.loadSimplePlugin(ArcEcoJobs::class.java)
        jobs.fail = true
        val failed = cast()
        catch(failed)
        win()
        jobs.fail = false
        session.settings = FishingSettings(null, setOf(player.world.name), false)
        val recovered = cast()
        catch(recovered, Material.SALMON, xp = 0)
        win()
        paper.server.pluginManager.disablePlugin(jobs)
        catch(cast())
        win()
        jobs.receipts shouldBe listOf(Triple(player, failed.uniqueId, 5), Triple(player, recovered.uniqueId, 0))
        journal.size shouldBe 4
        player.inventory.all(Material.COD).size shouldBe 4
    }

    @Test
    fun `an older provider without the method cannot interrupt delivery`() = fishing {
        paper.createSimplePlugin("ArcEcoJobs")
        catch(cast())
        win()
        journal.size shouldBe 1
        player.inventory.all(Material.COD).size shouldBe 1
    }

    @Test
    fun `foreign cancelled vanilla lost full and closed catches never report a grant`() = fishing {
        val jobs = paper.loadSimplePlugin(ArcEcoJobs::class.java)
        val hook = cast()
        catch(bobber()).isCancelled shouldBe true
        catch(hook, cancelled = true)
        session.playing shouldBe 0
        catch(hook)
        repeat(320) { session.tick() }
        session.misses shouldBe 1L
        session.settings = FishingSettings(null, setOf(player.world.name), false)
        catch(cast(), Material.BOW).isCancelled shouldBe false
        catch(cast())
        // MockBukkit's firstEmpty scans the entire inventory, including equipment.
        for (slot in 1 until player.inventory.size) player.inventory.setItem(slot, ItemStack(Material.STONE))
        player.inventory.firstEmpty() shouldBe -1
        win()
        catch(cast())
        session.playing shouldBe 0
        player.inventory.clear(1)
        catch(cast())
        session.close()
        session.tick()
        jobs.receipts.size shouldBe 0
        journal.size shouldBe 0
        session.awarded shouldBe 0L
    }

    private fun fishing(test: Fixture.() -> Unit) = MockBukkitTestRuntime.open().use { paper ->
        mockkObject(Species.Companion) {
            every { Species.pick(any(), any(), any(), any()) } returns Species.GOLD
            val fixture = Fixture(paper)
            fixture.session.use { fixture.test() }
        }
    }

    private class Fixture(val paper: MockBukkitTestRuntime) {
        val player = object : PlayerMock(paper.server, "Angler") {
            // MockBukkit 26.3 has no implementation of native rod wear.
            override fun damageItemStack(slot: EquipmentSlot, amount: Int) = Unit
        }
        val journal = mutableListOf<Pair<UUID, Int>>()
        val session: FishingSession

        init {
            val plugin = paper.createSimplePlugin("FishingAtlas")
            paper.server.addPlayer(player)
            player.addAttachment(plugin, USE, true)
            player.inventory.setItemInMainHand(ItemStack(Material.FISHING_ROD))
            val anglers = mockk<Anglers>(relaxed = true)
            every { anglers.enabled(player, any()) } returns true
            every { anglers.load(player.uniqueId) } returns emptyMap()
            every { anglers.bait(player) } returns Bait.NONE
            every { anglers.record(player, any(), any(), any(), any()) } answers {
                val jobs = paper.server.pluginManager.getPlugin("ArcEcoJobs") as? ArcEcoJobs
                journal += lastArg<UUID>() to (jobs?.receipts?.size ?: 0)
            }
            session = FishingSession(plugin, anglers, FishingSettings(player.world.name, emptySet(), false))
            paper.server.pluginManager.registerEvents(session, plugin)
        }

        fun bobber() = FishHookMock(paper.server, UUID.randomUUID()).apply { location = player.location }

        fun cast() = bobber().also {
            paper.callEvent(PlayerFishEvent(player, null, it, EquipmentSlot.HAND, FISHING)).isCancelled shouldBe false
        }

        fun catch(hook: FishHookMock, type: Material = Material.COD, xp: Int = 5, cancelled: Boolean = false): PlayerFishEvent {
            val item = player.world.dropItem(player.location, ItemStack(type))
            return paper.callEvent(PlayerFishEvent(player, item, hook, EquipmentSlot.HAND, CAUGHT_FISH).apply {
                expToDrop = xp
                isCancelled = cancelled
            })
        }

        fun win() {
            session.playing shouldBe 1
            // The strike marker reaches the middle of every possible assisted target at this tick.
            repeat(38) { session.tick() }
            player.ticksLived += 38
            paper.callEvent(PlayerInteractEvent(player, Action.RIGHT_CLICK_AIR, player.inventory.itemInMainHand,
                null, BlockFace.SELF, EquipmentSlot.HAND))
            session.playing shouldBe 0
        }
    }
}
