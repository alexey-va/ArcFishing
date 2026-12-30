package ru.arc.fishing

import com.destroystokyo.paper.event.player.PlayerAdvancementCriterionGrantEvent
import net.kyori.adventure.bossbar.BossBar
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import net.kyori.adventure.text.format.TextColor
import org.bukkit.GameMode
import org.bukkit.Material
import org.bukkit.NamespacedKey
import org.bukkit.Sound
import org.bukkit.entity.FishHook
import org.bukkit.entity.Item
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.block.Action
import org.bukkit.event.entity.PlayerDeathEvent
import org.bukkit.event.player.*
import org.bukkit.inventory.EquipmentSlot
import org.bukkit.inventory.ItemStack
import org.bukkit.plugin.Plugin
import org.bukkit.plugin.java.JavaPlugin
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Modifier
import java.util.UUID
import java.util.logging.Level
import kotlin.random.Random

internal const val USE = "arcfishing.use"
internal const val ADMIN = "arcfishing.admin"

private val fishyBusiness = NamespacedKey.minecraft("husbandry/fishy_business")
private val fishCriteria = setOf("cod", "salmon", "tropical_fish", "pufferfish")

internal fun replaces(source: Fishery, material: Material): Boolean =
    source == Fishery.SPAWN || material == Material.COD || material == Material.SALMON ||
        material == Material.TROPICAL_FISH || material == Material.PUFFERFISH

/** Only a claimed native bobber can start a game. The map entry is removed before awarding anything. */
internal class FishingSession(
    private val plugin: Plugin,
    private val anglers: Anglers,
    var settings: FishingSettings,
) : Listener, AutoCloseable {
    private class Cast(val hook: FishHook, val source: Fishery, val slot: Int, val bait: Bait) {
        var water: Water? = null
        var bitten = false
        var criterion: String? = null
    }
    private class Fight(
        val cast: Cast, val player: Player, val fish: Species, val rod: ItemStack, val game: ReelGame, val packed: Boolean,
        val vanillaExperience: Int,
    ) {
        val hint = BossBar.bossBar(game.hint(packed), 1f, BossBar.Color.BLUE, BossBar.Overlay.PROGRESS)
        var lastClick = player.ticksLived
        var lastBar = game.hud(packed)
    }

    private val casts = mutableMapOf<UUID, Cast>()
    private val fights = mutableMapOf<UUID, Fight>()
    private var jobsWarning = false
    val waiting get() = casts.size
    val playing get() = fights.size
    var awarded = 0L
        private set
    var misses = 0L
        private set
    var failures = 0L
        private set

    fun busy(p: Player) = p.uniqueId in casts || p.uniqueId in fights
    fun spot(p: Player) = (casts[p.uniqueId] ?: fights[p.uniqueId]?.cast)?.water?.spot

    private fun canPlay(p: Player, source: Fishery): Boolean =
        p.isOnline && !p.isDead && p.gameMode != GameMode.SPECTATOR && p.hasPermission(USE) &&
            settings.fishery(p) == source && anglers.enabled(p, source)

    private fun onCast(event: PlayerFishEvent) {
        val p = event.player
        val source = settings.fishery(p) ?: return
        val failure = when {
            event.hand != EquipmentSlot.HAND || p.inventory.itemInMainHand.type != Material.FISHING_ROD -> "main-hand"
            !canPlay(p, source) || p.uniqueId in fights -> "no"
            anglers.load(p.uniqueId) == null -> "data"
            else -> null
        }
        if (failure != null) {
            if (source == Fishery.SPAWN) event.isCancelled = true
            if (source == Fishery.SPAWN || failure == "data") p.sendActionBar(Messages[failure])
            return
        }
        casts[p.uniqueId] = Cast(event.hook, source, p.inventory.heldItemSlot, anglers.bait(p))
    }

    @EventHandler(priority = EventPriority.MONITOR)
    fun onCancelledCast(event: PlayerFishEvent) {
        if (event.state != PlayerFishEvent.State.FISHING || !event.isCancelled) return
        val id = event.player.uniqueId
        if (casts[id]?.hook == event.hook) casts.remove(id)
    }

    // Paper fires the rod criterion before CAUGHT_FISH, even when that catch is later cancelled.
    // Hold only the original vanilla criterion for the exact bobber that started this game.
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    fun onCriterion(event: PlayerAdvancementCriterionGrantEvent) {
        val cast = casts[event.player.uniqueId] ?: return
        if (!cast.bitten || event.advancement.key != fishyBusiness || event.criterion !in fishCriteria ||
            event.player.fishHook != cast.hook) return
        event.isCancelled = true
        cast.criterion = event.criterion
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    fun onFishing(event: PlayerFishEvent) {
        if (event.state == PlayerFishEvent.State.FISHING) return onCast(event)
        val p = event.player
        val id = p.uniqueId
        val cast = casts[id]?.takeIf { it.hook == event.hook }
        if (cast == null) {
            // A bobber cast before activation or reload must not bypass the Spawn game.
            if (event.state == PlayerFishEvent.State.CAUGHT_FISH && settings.fishery(p) == Fishery.SPAWN) {
                event.isCancelled = true
                event.expToDrop = 0
                event.hook.remove()
            }
            return
        }
        when (event.state) {
            PlayerFishEvent.State.LURED -> Unit
            PlayerFishEvent.State.BITE -> {
                cast.bitten = true
                p.sendActionBar(Messages["bite"])
            }
            PlayerFishEvent.State.FAILED_ATTEMPT -> {
                cast.bitten = false
                cast.criterion = null
            }
            PlayerFishEvent.State.CAUGHT_FISH -> {
                val caught = event.caught as? Item ?: return
                if (!replaces(cast.source, caught.itemStack.type)) {
                    casts.remove(id)
                    return
                }
                // Cancel native fish and XP even if the player just lost the permission or changed rods.
                val vanillaExperience = event.expToDrop
                event.isCancelled = true
                event.expToDrop = 0
                casts.remove(id)
                val water = Water.sample(event.hook.location)
                cast.water = water
                event.hook.remove()
                if (!canPlay(p, cast.source) || p.inventory.heldItemSlot != cast.slot ||
                    p.inventory.itemInMainHand.type != Material.FISHING_ROD || id in fights) return
                if (p.inventory.firstEmpty() < 0) {
                    p.sendActionBar(Messages["full"])
                    return
                }
                val fish = Species.pick(water.spot, cast.bait, water.bite, Random.Default)
                val practice = (anglers.load(id)?.values?.sumOf { it.count.toLong() } ?: 0L) < 3L
                val game = ReelGame(fish.kind, Random.nextInt(), practice)
                val fight = Fight(cast, p, fish, p.inventory.itemInMainHand.clone(), game,
                    anglers.packed(p, settings.art), vanillaExperience)
                fights[id] = fight
                p.showBossBar(fight.hint)
                p.sendActionBar(fight.lastBar)
                p.playSound(p.location, Sound.ENTITY_FISHING_BOBBER_SPLASH, .5f, 1.15f)
            }
            else -> casts.remove(id)
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    fun interact(event: PlayerInteractEvent) {
        val p = event.player
        val fight = fights[p.uniqueId] ?: return
        if (event.action == Action.PHYSICAL) return
        // Paper pre-cancels left clicks into air. Consume both hand packets but count the main hand once.
        event.isCancelled = true
        if (event.hand != EquipmentSlot.HAND || p.ticksLived - fight.lastClick < 2) return
        fight.lastClick = p.ticksLived
        if (!valid(fight)) return cancel(p)
        // Check a strike against the frame already on screen. Pulls change the next simulation step.
        // Rendering a second moving frame here would make two packets arrive together after a click.
        val result = fight.game.click()
        if (result != ReelState.RUNNING) advance(fight, result)
    }

    private fun valid(fight: Fight): Boolean {
        val p = fight.player
        return p.world == fight.cast.hook.world && p.inventory.heldItemSlot == fight.cast.slot &&
            p.inventory.itemInMainHand == fight.rod && canPlay(p, fight.cast.source)
    }

    fun tick() {
        if (casts.isNotEmpty()) for ((id, cast) in casts.toMap()) {
            val p = plugin.server.getPlayer(id)
            if (p == null || !cast.hook.isValid || p.world != cast.hook.world) {
                casts.remove(id)
                continue
            }
            if (cast.water == null && !cast.bitten && cast.hook.isInWater) {
                val water = Water.sample(cast.hook.location)
                cast.water = water
                val target = anglers.target(p)
                val info = when {
                    target == null -> "${water.spot.title} · ${cast.bait.title} · ${water.bite.title}"
                    target.spot != water.spot -> "${water.spot.title} · Ищите место «${target.spot.title}»"
                    target.bait != cast.bait -> "${water.spot.title} · Попробуйте наживку «${target.bait.title}»"
                    else -> "${water.spot.title} · Место и наживка подходят!"
                }
                p.sendActionBar(Component.text(info, NamedTextColor.AQUA))
            }
        }
        if (fights.isEmpty()) return
        for (fight in fights.values.toList()) {
            if (!valid(fight)) cancel(fight.player)
            else advance(fight, fight.game.tick())
        }
    }

    private fun advance(fight: Fight, result: ReelState) {
        val p = fight.player
        if (result == ReelState.RUNNING) {
            val hud = fight.game.hud(fight.packed)
            if (fight.lastBar != hud) {
                p.sendActionBar(hud)
                fight.lastBar = hud
            }
            return
        }
        if (!fights.remove(p.uniqueId, fight)) return
        p.hideBossBar(fight.hint)
        if (p.gameMode != GameMode.CREATIVE) p.damageItemStack(EquipmentSlot.HAND, 1)
        if (result == ReelState.LOST) {
            misses++
            p.sendActionBar(fight.game.hud(fight.packed))
            return
        }
        val slot = p.inventory.firstEmpty()
        if (slot < 0) {
            p.sendActionBar(Messages["full"])
            return
        }
        val fish = fight.fish
        val catch = try {
            CatchItems.build(fish, fight.cast.source)
        } catch (e: Exception) {
            return itemFailure(p, fish, e)
        } catch (e: LinkageError) {
            return itemFailure(p, fish, e)
        }
        if (p.inventory.getItem(slot)?.type?.isAir == false) {
            p.sendActionBar(Messages["full"])
            return
        }
        p.inventory.setItem(slot, catch.stack)
        awarded++
        val hookId = fight.cast.hook.uniqueId
        notifyJobs(p, hookId, fight.vanillaExperience)
        anglers.record(p, fish, catch.mm, checkNotNull(fight.cast.water).spot, hookId)
        fight.cast.criterion?.let { criterion ->
            val advancement = plugin.server.getAdvancement(fishyBusiness) ?: return@let
            val progress = p.getAdvancementProgress(advancement)
            if (!progress.isDone && criterion in progress.remainingCriteria) progress.awardCriteria(criterion)
        }
        p.sendActionBar(Component.text("${fish.title} · ${formatLength(catch.mm)}", TextColor.color(fish.color)))
        if (fish == Species.SKOREN) p.playSound(p.location, Sound.ENTITY_PIG_AMBIENT, .9f, 1.3f)
        else p.playSound(p.location, Sound.ENTITY_FISHING_BOBBER_RETRIEVE, .6f, 1.1f)
    }

    /** The item is already in the inventory. Never replay a possibly accepted call, even on a journal retry. */
    private fun notifyJobs(player: Player, hookId: UUID, vanillaExperience: Int) {
        try {
            // Look up the current generation on each grant. Retain neither the plugin nor its class loader.
            val jobs = plugin.server.pluginManager.getPlugin("ArcEcoJobs") as? JavaPlugin ?: return
            if (!jobs.isEnabled) return
            val report = jobs.javaClass.getMethod("recordFishingCatch", Player::class.java, UUID::class.java, Integer.TYPE)
            check(report.returnType == Void.TYPE && !Modifier.isStatic(report.modifiers))
            report.invoke(jobs, player, hookId, vanillaExperience)
            jobsWarning = false
        } catch (failure: Exception) {
            val cause = (failure as? InvocationTargetException)?.targetException ?: failure
            if (cause is VirtualMachineError || cause is ThreadDeath) throw cause
            if (cause is InterruptedException) Thread.currentThread().interrupt()
            warnJobs(cause)
        } catch (failure: LinkageError) {
            warnJobs(failure)
        }
    }

    private fun warnJobs(failure: Throwable) {
        if (jobsWarning) return
        jobsWarning = true
        plugin.logger.warning("ArcEcoJobs.recordFishingCatch failed (${failure.javaClass.simpleName}), no retry")
    }

    private fun itemFailure(p: Player, fish: Species, error: Throwable) {
        failures++
        plugin.logger.log(Level.SEVERE, "Could not build ${fish.id} catch", error)
        p.sendMessage(Messages["failed"])
    }

    private fun cancel(p: Player) {
        casts.remove(p.uniqueId)?.hook?.takeIf { it.isValid }?.remove()
        fights.remove(p.uniqueId)?.let {
            p.hideBossBar(it.hint)
            p.sendActionBar(Messages["stopped"])
        }
    }

    @EventHandler fun join(e: PlayerJoinEvent) { if (e.player.hasPermission(USE)) anglers.load(e.player.uniqueId) }
    @EventHandler fun quit(e: PlayerQuitEvent) { cancel(e.player); anglers.leave(e.player.uniqueId) }
    @EventHandler fun died(e: PlayerDeathEvent) = cancel(e.entity)
    @EventHandler fun world(e: PlayerChangedWorldEvent) = cancel(e.player)
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    fun held(e: PlayerItemHeldEvent) = cancel(e.player)
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    fun swapped(e: PlayerSwapHandItemsEvent) = cancel(e.player)
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    fun teleported(e: PlayerTeleportEvent) { if (busy(e.player)) cancel(e.player) }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    fun changed(e: PlayerGameModeChangeEvent) = cancel(e.player)

    override fun close() {
        casts.values.forEach { if (it.hook.isValid) it.hook.remove() }
        casts.clear()
        fights.values.toList().forEach { cancel(it.player) }
    }
}
