package ru.arc.fishing

import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.TextColor
import net.kyori.adventure.text.format.TextDecoration
import org.bukkit.Material
import org.bukkit.NamespacedKey
import org.bukkit.inventory.ItemStack
import org.bukkit.persistence.PersistentDataType
import kotlin.math.roundToInt
import kotlin.random.Random

internal data class CatchItem(val stack: ItemStack, val mm: Int)

internal object CatchItems {
    val speciesKey = NamespacedKey("arcfishing", "species")
    val mmKey = NamespacedKey("arcfishing", "length_mm")
    val versionKey = NamespacedKey("arcfishing", "version")
    val spawnKey = NamespacedKey("arcfishing", "spawn")
    val pigModel = NamespacedKey("arc", "fishing/skoren")

    fun build(fish: Species, source: Fishery, random: Random = Random.Default): CatchItem {
        // Spawn samples continuous centimetres before rounding for the journal. Trophies use whole millimetres.
        val cm = if (source == Fishery.SPAWN && fish != Species.SKOREN)
            random.nextDouble(fish.minCm.toDouble(), fish.maxCm.toDouble()).toFloat() else null
        val mm = if (cm != null) (cm * 10f).roundToInt() else random.nextInt(fish.minCm * 10, fish.maxCm * 10 + 1)
        val stack = ItemStack(Material.COD)
        stack.editMeta { meta ->
            meta.itemName(ink(fish.title, fish.color))
            meta.setCustomModelDataComponent(meta.customModelDataComponent.apply { floats = listOf(fish.model.toFloat()) })
            if (fish == Species.SKOREN) meta.itemModel = pigModel
            val pdc = meta.persistentDataContainer
            pdc.set(speciesKey, PersistentDataType.STRING, fish.id)
            pdc.set(mmKey, PersistentDataType.INTEGER, mm)
            pdc.set(versionKey, PersistentDataType.INTEGER, 1)
            if (cm != null) {
                pdc.set(spawnKey, PersistentDataType.BYTE, 1)
                meta.lore(listOf(
                    Component.empty(),
                    ink("Длина ", 0xb8b8b8).append(ink("%.2f см".format(cm), 0xffffff)),
                    Component.empty(),
                    ink("Улов принимает ", 0xb8b8b8).append(ink("Матео", 0xffff55)),
                ))
            } else {
                meta.lore(buildList {
                    if (fish == Species.SKOREN) add(ink("Рыба-свинья", 0xffc7d8))
                    add(ink("Длина  ", 0xb8b8b8).append(ink(formatLength(mm), 0xffffff)))
                    add(ink("Трофей для витрины рыболова", 0x8ddedb))
                })
            }
        }
        return CatchItem(stack, mm)
    }

    private fun ink(value: String, rgb: Int) = Component.text(value, TextColor.color(rgb))
        .decoration(TextDecoration.ITALIC, false)
}
