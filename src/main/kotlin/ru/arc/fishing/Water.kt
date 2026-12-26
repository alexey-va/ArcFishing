package ru.arc.fishing

import org.bukkit.Location
import org.bukkit.Material
import org.bukkit.configuration.file.YamlConfiguration
import org.bukkit.entity.Player
import java.io.File

internal enum class Fishery { SPAWN, SURVIVAL }

internal data class FishingSettings(val spawn: String, val worlds: Set<String>, val art: Boolean) {
    init {
        require(spawn !in worlds && (worlds + spawn).all {
            it.matches(Regex("[a-zA-Z0-9_-]{1,64}")) && !it.startsWith("arcevents", ignoreCase = true)
        }) { "Choose exact, distinct, non-arena fishing worlds" }
    }

    // Only the hub hosts the legacy item provider. Its auxiliary 'world' is not Survival.
    fun fishery(world: String, hasProvider: Boolean, enabled: Boolean): Fishery? = when {
        world == spawn && hasProvider && enabled -> Fishery.SPAWN
        !hasProvider && world in worlds -> Fishery.SURVIVAL
        else -> null
    }

    fun fishery(player: Player): Fishery? {
        val provider = player.server.pluginManager.getPlugin("CustomFishing")
        return fishery(player.world.name, provider != null, provider?.isEnabled == true)
    }

    companion object {
        fun read(file: File): FishingSettings {
            val root = YamlConfiguration().apply { load(file) }
            require(root.isString("spawn-world") && root.isList("survival-worlds") && root.isBoolean("illustrations"))
            val worlds = root.getList("survival-worlds")!!.map { require(it is String); it }
            return FishingSettings(root.getString("spawn-world")!!, worlds.toSet(), root.getBoolean("illustrations"))
        }
    }
}

internal data class Water(val spot: Spot, val bite: Bite) {
    companion object {
        /** This is the bobber's water, not the angler's biome. Never generate a neighbouring chunk. */
        fun sample(location: Location): Water {
            val world = location.world
            val x = location.blockX
            val z = location.blockZ
            val surface = location.blockY.coerceIn(world.minHeight, world.maxHeight - 1)
            fun type(dx: Int, y: Int, dz: Int): Material? {
                if (y !in world.minHeight until world.maxHeight ||
                    !world.isChunkLoaded((x + dx) shr 4, (z + dz) shr 4)) return null
                return world.getBlockAt(x + dx, y, z + dz).type
            }
            val y = if (type(0, surface, 0) != Material.WATER && type(0, surface - 1, 0) == Material.WATER)
                surface - 1 else surface
            val block = world.getBlockAt(x, y, z)
            val reeds = (-2..2).any { dx -> (-2..2).any { dz ->
                (y..y + 1).any { h -> when (type(dx, h, dz)) {
                    Material.SUGAR_CANE, Material.LILY_PAD -> true
                    else -> false
                } }
            } }
            val spot = habitat(y, block.lightFromSky.toInt(), reeds,
                (0..5).all { type(0, y - it, 0) == Material.WATER }, block.biome.key.key)
            return Water(spot, Bite.now(world.time, world.fullTime / 24000L, world.hasStorm()))
        }

        fun habitat(y: Int, sky: Int, reeds: Boolean, deep: Boolean, biome: String) = when {
            y < 48 && sky == 0 -> Spot.CAVE
            reeds -> Spot.REEDS
            deep -> Spot.DEEP
            "ocean" in biome || "beach" in biome || biome == "stony_shore" -> Spot.SEA
            "river" in biome -> Spot.RIVER
            else -> Spot.POND
        }
    }
}
