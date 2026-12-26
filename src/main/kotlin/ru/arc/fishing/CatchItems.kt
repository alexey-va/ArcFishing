package ru.arc.fishing

import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.TextColor
import net.kyori.adventure.text.format.TextDecoration
import org.bukkit.Material
import org.bukkit.NamespacedKey
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack
import org.bukkit.persistence.PersistentDataType
import kotlin.random.Random

internal data class CatchItem(val stack: ItemStack, val mm: Int)

internal object CatchItems {
    val speciesKey = NamespacedKey("arcfishing", "species")
    val mmKey = NamespacedKey("arcfishing", "length_mm")
    val versionKey = NamespacedKey("arcfishing", "version")
    val pigModel = NamespacedKey("arc", "fishing/skoren")

    fun build(player: Player, fish: Species, source: Fishery): CatchItem {
        val sellable = source == Fishery.SPAWN && fish != Species.SKOREN
        val catch = if (sellable) SpawnFishing.item(player, fish) else {
            val mm = Random.nextInt(fish.minCm * 10, fish.maxCm * 10 + 1)
            trophy(fish, mm)
        }
        check(catch.mm in fish.minCm * 10..fish.maxCm * 10 && catch.stack.amount == 1)
        stamp(catch, fish)
        return catch
    }

    fun trophy(fish: Species, mm: Int): CatchItem {
        require(mm in fish.minCm * 10..fish.maxCm * 10)
        val stack = ItemStack(Material.COD)
        stack.editMeta { meta ->
            meta.itemName(ink(fish.title, fish.color))
            meta.setCustomModelDataComponent(meta.customModelDataComponent.apply { floats = listOf(fish.model.toFloat()) })
            if (fish == Species.SKOREN) meta.itemModel = pigModel
            meta.lore(buildList {
                if (fish == Species.SKOREN) add(ink("Рыба-свинья", 0xffc7d8))
                add(ink("Длина  ", 0xb8b8b8).append(ink(formatLength(mm), 0xffffff)))
                add(ink("Трофей для витрины рыболова", 0x8ddedb))
            })
        }
        return CatchItem(stack, mm)
    }

    // These tags are only for display. Trade still requires a genuine CustomFishing item from Spawn.
    fun stamp(catch: CatchItem, fish: Species) {
        catch.stack.editMeta { meta ->
            val pdc = meta.persistentDataContainer
            pdc.set(speciesKey, PersistentDataType.STRING, fish.id)
            pdc.set(mmKey, PersistentDataType.INTEGER, catch.mm)
            pdc.set(versionKey, PersistentDataType.INTEGER, 1)
        }
    }

    private fun ink(value: String, rgb: Int) = Component.text(value, TextColor.color(rgb))
        .decoration(TextDecoration.ITALIC, false)
}
