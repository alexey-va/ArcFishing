package ru.arc.fishing

import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import net.momirealms.customfishing.api.BukkitCustomFishingPlugin
import net.momirealms.customfishing.api.event.RodCastEvent
import net.momirealms.customfishing.api.mechanic.context.Context
import org.bukkit.Material
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerFishEvent
import kotlin.math.roundToInt

/** This class is loaded only on Spawn. Cancelling RodCastEvent hands the original Paper bobber back to us. */
internal class SpawnFishing(private val handle: (PlayerFishEvent) -> Boolean) : Listener {
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    fun onCast(event: RodCastEvent) {
        val cast = event.bukkitPlayerFishEvent
        if (!cast.isCancelled && handle(cast)) event.isCancelled = true
    }

    companion object {
        fun item(player: Player, fish: Species): CatchItem {
            require(fish != Species.SKOREN)
            val items = BukkitCustomFishingPlugin.getInstance().itemManager
            val stack = checkNotNull(items.buildInternal(Context.player(player), fish.id)) { "Missing catch ${fish.id}" }
            check(stack.type == Material.COD && stack.amount == 1 && items.getCustomFishingItemID(stack) == fish.id)
            val cm = checkNotNull(items.getFishSize(stack))
            check(cm.isFinite() && cm >= fish.minCm && cm <= fish.maxCm)
            val meta = stack.itemMeta
            check(!meta.hasCustomName() && meta.customModelDataComponent.floats.singleOrNull() == fish.model.toFloat())
            check(PlainTextComponentSerializer.plainText().serialize(checkNotNull(meta.itemName())) == fish.title)
            return CatchItem(stack, (cm * 10f).roundToInt())
        }
    }
}
