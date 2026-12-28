package ru.arc.fishing

import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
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
        val defaults = FishingSettings.read(file)
        assertEquals(Fishery.SURVIVAL, defaults.fishery("world"))
        assertNull(defaults.fishery("rc_origin_spawn"))
        file.writeText("spawn-world: rc_origin_spawn\nsurvival-worlds: []\nillustrations: true\n")
        val hub = FishingSettings.read(file)
        assertEquals(Fishery.SPAWN, hub.fishery("rc_origin_spawn"))
        file.writeText("spawn-world: ''\nsurvival-worlds: [world, vanilla, world_iris_survival]\nillustrations: true\n")
        val survival = FishingSettings.read(file)
        assertNull(survival.fishery("rc_origin_spawn"))
        for (world in listOf("world", "vanilla", "world_iris_survival")) {
            assertEquals(Fishery.SURVIVAL, survival.fishery(world))
            assertNull(hub.fishery(world))
        }
        for (world in listOf("arcevents_fishing", "world_nether", "world_event", "rc_origin_spawn_2", "WORLD")) {
            assertNull(hub.fishery(world))
            assertNull(survival.fishery(world))
        }
        for (name in listOf("*", "ArcEvents_ocean", "rc_origin_spawn", "world*")) {
            assertThrows(IllegalArgumentException::class.java) { hub.copy(worlds = setOf(name)) }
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
    fun `Spawn keeps hundredths on the item and rounds to millimetres for the atlas`() {
        val sample = object : Random() {
            override fun nextBits(bitCount: Int): Int = error("Unexpected random draw")
            override fun nextDouble(from: Double, until: Double): Double {
                assertEquals(40.0, from)
                assertEquals(180.0, until)
                return 92.56
            }
            override fun nextInt(from: Int, until: Int): Int {
                assertEquals(400, from)
                assertEquals(1801, until)
                return 1800
            }
        }
        MockBukkitTestRuntime.open().use {
            val tuna = CatchItems.build(Species.TUNA, Fishery.SPAWN, sample)
            assertEquals(926, tuna.mm)
            val lore = requireNotNull(tuna.stack.itemMeta.lore())
            assertEquals("Длина %.2f см".format(92.56f), PlainTextComponentSerializer.plainText().serialize(lore[1]))
            assertEquals(1800, CatchItems.build(Species.TUNA, Fishery.SURVIVAL, sample).mm)
        }
    }

    @Test
    fun `every catch retains one model and its journal tags but only regular Spawn fish are sellable`() {
        MockBukkitTestRuntime.open().use {
            val plain = PlainTextComponentSerializer.plainText()
            val display = setOf(CatchItems.speciesKey, CatchItems.mmKey, CatchItems.versionKey)
            for (source in Fishery.entries) for (fish in Species.entries) {
                val sale = source == Fishery.SPAWN && fish != Species.SKOREN
                val item = CatchItems.build(fish, source, Random(130))
                val copy = item.stack.clone()
                assertEquals(1, copy.amount)
                assertEquals(Material.COD, copy.type)
                val meta = copy.itemMeta
                assertEquals(fish.title, plain.serialize(requireNotNull(meta.itemName())))
                assertEquals(listOf(fish.model.toFloat()), meta.customModelDataComponent.floats)
                if (fish == Species.SKOREN) assertEquals(CatchItems.pigModel, meta.itemModel)
                val tags = meta.persistentDataContainer
                assertEquals(1, tags.get(CatchItems.versionKey, PersistentDataType.INTEGER))
                assertEquals(fish.id, tags.get(CatchItems.speciesKey, PersistentDataType.STRING))
                assertTrue(item.mm in fish.minCm * 10..fish.maxCm * 10)
                assertEquals(item.mm, tags.get(CatchItems.mmKey, PersistentDataType.INTEGER))
                assertEquals(if (sale) display + CatchItems.spawnKey else display, tags.keys)
                val lore = requireNotNull(meta.lore()).map(plain::serialize)
                if (sale) {
                    assertEquals(1.toByte(), tags.get(CatchItems.spawnKey, PersistentDataType.BYTE))
                    assertEquals("Улов принимает Матео", lore.last())
                } else assertEquals("Трофей для витрины рыболова", lore.last())
            }
        }
        assertEquals("35 см", formatLength(350))
        assertEquals("35,1 см", formatLength(351))
    }
}
