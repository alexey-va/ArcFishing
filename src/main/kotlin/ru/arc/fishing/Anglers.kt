package ru.arc.fishing

import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.TextColor
import org.bukkit.NamespacedKey
import org.bukkit.entity.Player
import org.bukkit.event.player.PlayerResourcePackStatusEvent.Status
import org.bukkit.persistence.PersistentDataType
import org.bukkit.plugin.Plugin
import ru.arc.core.BoundedAsyncExecutor
import ru.arc.core.LifecycleTaskScope
import ru.arc.core.whenCompleteSync
import ru.arc.paper.api.ArcRedisService
import ru.arc.paper.redis.PaperRedisClient
import java.util.UUID
import java.util.concurrent.CompletableFuture

/** Player preferences belong to the local player file. The actual field guide travels between backends. */
internal class Anglers(private val plugin: Plugin, private val tasks: LifecycleTaskScope) {
    private val worker = BoundedAsyncExecutor("arc-fishing-open", capacity = 1)
    private var opening: CompletableFuture<PaperRedisClient>? = null
    private var store: JournalStore? = null
    private class Profile {
        var loading = false
        var entries: Journal? = null
    }
    private val online = mutableMapOf<UUID, Profile>()
    @Volatile var connected = false
        private set
    private val mode = NamespacedKey(plugin, "enabled")
    private val goal = NamespacedKey(plugin, "target")
    private val lure = NamespacedKey(plugin, "bait")
    private val artwork = NamespacedKey(plugin, "images")

    fun start() {
        connect()
        tasks.runTimer(200, 200) {
            if (store == null && opening == null) connect()
            else if (!connected) store?.let(::probe)
        }
    }

    private fun probe(storage: JournalStore) {
        storage.probe().whenCompleteSync(tasks) { ok, _ ->
            if (ok == true && !connected) {
                connected = true
                plugin.logger.info("Fishing journal connected")
                online.keys.toList().forEach(::load)
            }
        }
    }

    private fun connect() {
        val service = plugin.server.servicesManager.load(ArcRedisService::class.java) ?: return
        val attempt = worker.submit {
            val client = PaperRedisClient.openPrimary(service, "ArcFishing")
            try {
                client.retainDuringShutdown()
                client.init()
                client
            } catch (failure: Throwable) {
                client.close()
                throw failure
            }
        }
        opening = attempt
        attempt.whenCompleteSync(tasks) { client, failure ->
            if (client == null) {
                opening = null
                plugin.logger.warning("Fishing journal offline, retrying in 10 s (${failure?.javaClass?.simpleName})")
            } else {
                store = JournalStore(client).also(::probe)
            }
        }
    }

    fun load(id: UUID): Journal? {
        val profile = online.getOrPut(id) { Profile() }
        val storage = store ?: return null
        if (connected && !profile.loading && profile.entries == null) {
            profile.loading = true
            storage.load(id).whenCompleteSync(tasks) { journal, error ->
                if (online[id] !== profile) return@whenCompleteSync
                profile.loading = false
                profile.entries = journal
                if (error != null) {
                    if (opening?.getNow(null)?.isConnected() != true) connected = false
                    plugin.logger.warning("Fishing journal read failed (${error.javaClass.simpleName})")
                }
            }
        }
        return profile.entries
    }

    fun leave(id: UUID) { online.remove(id) }

    fun record(player: Player, fish: Species, mm: Int, spot: Spot, catchId: UUID) {
        val id = player.uniqueId
        val now = System.currentTimeMillis()
        val storage = checkNotNull(store)
        fun save() = storage.record(id, fish.id, mm, spot.title, now, catchId)
        // Retry only the idempotent journal update. The item has already been delivered exactly once.
        save().exceptionallyCompose { save() }.whenCompleteSync(tasks) { entry, failure ->
            val current = online[id]
            if (entry == null) {
                if (opening?.getNow(null)?.isConnected() != true) connected = false
                plugin.logger.warning("Fishing journal write unconfirmed (${failure?.javaClass?.simpleName})")
                current?.entries = null
                if (player.isOnline) player.sendMessage(Messages["saved"])
                return@whenCompleteSync
            }
            val journal = current?.entries ?: return@whenCompleteSync
            val old = journal[fish.id]
            if (old != null && old.count >= entry.count) return@whenCompleteSync
            current.entries = journal + (fish.id to entry)
            if (!player.isOnline) return@whenCompleteSync
            val reason = when {
                entry.count == 1 -> "Новый вид · ${current.entries!!.size} из ${Species.entries.size}"
                entry.bestAt == now && entry.bestMm == mm -> "Личный рекорд · ${formatLength(mm)}"
                else -> return@whenCompleteSync
            }
            player.sendMessage(Component.text(reason, TextColor.color(0xffda7a))
                .append(Component.text("  ${fish.title} ›", TextColor.color(fish.color)))
                .clickEvent(net.kyori.adventure.text.event.ClickEvent.runCommand("/arcfishing page ${fish.ordinal / ATLAS_PAGE_SIZE + 1}")))
            player.playSound(player.location, org.bukkit.Sound.BLOCK_NOTE_BLOCK_BELL, .65f, 1.4f)
        }
    }

    fun enabled(player: Player, fishery: Fishery?): Boolean = when (fishery) {
        Fishery.SPAWN -> true
        Fishery.SURVIVAL -> player.persistentDataContainer.get(mode, PersistentDataType.BYTE) == 1.toByte()
        null -> false
    }

    fun toggle(player: Player, value: Boolean) {
        player.persistentDataContainer.set(mode, PersistentDataType.BYTE, if (value) 1 else 0)
        player.sendMessage(Messages[if (value) "atlas" else "classic"])
    }

    fun images(player: Player, value: Boolean) =
        player.persistentDataContainer.set(artwork, PersistentDataType.BYTE, if (value) 1 else 0)

    fun packed(player: Player, art: Boolean): Boolean {
        if (!art) return false
        val explicit = player.persistentDataContainer.get(artwork, PersistentDataType.BYTE)
        if (explicit != null) return explicit == 1.toByte()
        // The network proxy can deliver the pack before backend login. Honour the network preference in that case.
        return when (player.resourcePackStatus) {
            Status.SUCCESSFULLY_LOADED -> true
            null -> player.hasPermission("arc.apply-rp")
            else -> false
        }
    }

    fun target(player: Player): Species? {
        val value = player.persistentDataContainer.get(goal, PersistentDataType.STRING) ?: return null
        return Species.entries.find { it.id == value }
    }

    fun select(player: Player, fish: Species?) {
        if (fish == null) player.persistentDataContainer.remove(goal)
        else player.persistentDataContainer.set(goal, PersistentDataType.STRING, fish.id)
    }

    fun bait(player: Player): Bait {
        val name = player.persistentDataContainer.get(lure, PersistentDataType.STRING) ?: return Bait.NONE
        return Bait.entries.find { it.name == name } ?: Bait.NONE
    }

    fun changeBait(player: Player, bait: Bait) =
        player.persistentDataContainer.set(lure, PersistentDataType.STRING, bait.name)

    fun close(): CompletableFuture<Void> {
        connected = false
        online.clear()
        val drain = store?.drain() ?: CompletableFuture.completedFuture(null)
        val released = opening?.handle { client, _ -> client?.closeAfter(drain) ?: drain }?.thenCompose { it } ?: drain
        return CompletableFuture.allOf(released, worker.closeAsync())
    }
}
