package ru.arc.fishing

import org.bukkit.Material
import org.bukkit.persistence.PersistentDataType
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import ru.arc.paper.testing.MockBukkitTestRuntime
import java.io.File
import kotlin.random.Random

class FisheryTest {
    @Test
    fun `only exact fishing worlds on the right backend are eligible`(@TempDir dir: File) {
        val file = dir.resolve("config.yml")
        file.writeBytes(requireNotNull(javaClass.getResourceAsStream("/config.yml")).use { it.readBytes() })
        val config = FishingSettings.read(file)
        assertEquals(Fishery.SPAWN, config.fishery("rc_origin_spawn", true, true))
        assertEquals(Fishery.SURVIVAL, config.fishery("world", false, false))
        assertNull(config.fishery("world", true, true))
        assertNull(config.fishery("world", true, false))
        assertNull(config.fishery("rc_origin_spawn", false, false))
        assertNull(config.fishery("rc_origin_spawn", true, false))
        for (world in listOf("arcevents_fishing", "world_nether", "world_event", "rc_origin_spawn_2", "WORLD")) {
            assertNull(config.fishery(world, true, true))
            assertNull(config.fishery(world, false, false))
        }
        for (name in listOf("*", "ArcEvents_ocean", "rc_origin_spawn", "world*")) {
            assertThrows(IllegalArgumentException::class.java) { config.copy(worlds = setOf(name)) }
        }
        file.writeText("spawn-world: hub\nsurvival-worlds: '*'\nillustrations: true\n")
        assertThrows(IllegalArgumentException::class.java) { FishingSettings.read(file) }
    }

    @Test
    fun `the pigfish requires beer and reeds with a separate roll before weighting`() {
        val zero = object : Random() { override fun nextBits(bitCount: Int) = 0 }
        val one = object : Random() { override fun nextBits(bitCount: Int) = if (bitCount == 0) 0 else 1 }
        for (water in Spot.entries) for (bait in Bait.entries) for (bite in Bite.entries) {
            val eligible = water == Spot.REEDS && bait == Bait.BEER
            assertEquals(eligible, Species.pick(water, bait, bite, zero) == Species.SKOREN)
            assertNotEquals(Species.SKOREN, Species.pick(water, bait, bite, one))
            assertTrue(Species.regular.all { it.weight(water, bait, bite) in 1..7 })
        }
        val trophyRoll = object : Random() {
            override fun nextBits(bitCount: Int): Int = error("Expected a bounded trophy roll")
            override fun nextInt(until: Int): Int {
                assertEquals(8, until)
                return 0
            }
        }
        assertEquals(Species.SKOREN, Species.pick(Spot.REEDS, Bait.BEER, Bite.NORMAL, trophyRoll))
        assertEquals(2, Bait.DOUGH.ordinal)
        assertEquals(5, Bait.BEER.ordinal)
        assertEquals(7, Species.WOODSKIP.weight(Spot.REEDS, Bait.DOUGH, Bite.DAWN))
        assertEquals(5, Species.WOODSKIP.weight(Spot.REEDS, Bait.BEER, Bite.DAWN))
        assertEquals(7, Species.PIKE.weight(Spot.REEDS, Bait.WORM, Bite.RAIN))
        assertEquals(1, Species.PIKE.weight(Spot.DEEP, Bait.NONE, Bite.NORMAL))
        assertEquals(17, Species.entries.map { it.id }.distinct().size)
        assertEquals(17, Species.entries.map { it.model }.distinct().size)
        assertEquals(ReelKind.entries.toSet(), Species.entries.map { it.kind }.toSet())
    }

    @Test
    fun `water depth daylight and the actual bobber position have priority over biome`() {
        assertEquals(Spot.CAVE, Water.habitat(47, 0, true, true, "river"))
        assertEquals(Spot.REEDS, Water.habitat(47, 1, true, true, "river"))
        assertEquals(Spot.DEEP, Water.habitat(48, 0, false, true, "river"))
        assertEquals(Spot.SEA, Water.habitat(63, 15, false, false, "warm_ocean"))
        assertEquals(Spot.RIVER, Water.habitat(63, 15, false, false, "frozen_river"))
        assertEquals(Spot.POND, Water.habitat(63, 15, false, false, "plains"))
        assertEquals(Bite.MOON, Bite.now(22999, 8, false))
        assertEquals(Bite.DAWN, Bite.now(23000, 8, false))
        assertEquals(Bite.RAIN, Bite.now(0, 0, true))
        assertEquals(Bite.NORMAL, Bite.now(1500, 1, false))
    }

    @Test
    fun `survival keeps treasure and junk while a hub cast always has one outcome`() {
        for (type in listOf(Material.BOW, Material.ENCHANTED_BOOK, Material.LEATHER_BOOTS, Material.LILY_PAD)) {
            assertFalse(replaces(Fishery.SURVIVAL, type))
            assertTrue(replaces(Fishery.SPAWN, type))
        }
        for (type in listOf(Material.COD, Material.SALMON, Material.TROPICAL_FISH, Material.PUFFERFISH)) {
            assertTrue(replaces(Fishery.SURVIVAL, type))
        }
    }

    @Test
    fun `each non-trade trophy retains its exact cabinet tags and one item`() {
        MockBukkitTestRuntime.open().use {
            for (fish in Species.entries) {
                val mm = fish.maxCm * 10 - 1
                val item = CatchItems.trophy(fish, mm)
                CatchItems.stamp(item, fish)
                val copy = item.stack.clone()
                assertEquals(1, copy.amount)
                assertEquals(Material.COD, copy.type)
                val meta = copy.itemMeta
                assertEquals(listOf(fish.model.toFloat()), meta.customModelDataComponent.floats)
                if (fish == Species.SKOREN) assertEquals(CatchItems.pigModel, meta.itemModel)
                val tags = meta.persistentDataContainer
                assertEquals(1, tags.get(CatchItems.versionKey, PersistentDataType.INTEGER))
                assertEquals(fish.id, tags.get(CatchItems.speciesKey, PersistentDataType.STRING))
                assertEquals(mm, tags.get(CatchItems.mmKey, PersistentDataType.INTEGER))
                assertEquals(setOf(CatchItems.speciesKey, CatchItems.mmKey, CatchItems.versionKey), tags.keys)
                assertThrows(IllegalArgumentException::class.java) { CatchItems.trophy(fish, fish.minCm * 10 - 1) }
            }
        }
        assertEquals("35 см", formatLength(350))
        assertEquals("35,1 см", formatLength(351))
    }
}
