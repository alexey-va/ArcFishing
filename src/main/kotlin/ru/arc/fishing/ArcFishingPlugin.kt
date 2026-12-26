package ru.arc.fishing

import org.bukkit.event.Listener
import org.bukkit.plugin.java.JavaPlugin
import ru.arc.config.EmptyConfig
import ru.arc.core.PaperArcRuntime
import ru.arc.logging.ArcLogging
import ru.arc.logging.LoggingConfigSource
import ru.arc.logging.paper.PaperLoggingPlatform
import ru.arc.observability.RuntimeHealthContribution
import ru.arc.observability.RuntimeHealthState
import ru.arc.paper.menu.PaperDialogRuntime
import ru.arc.paper.runtime.PaperPluginHotload
import ru.arc.paper.runtime.PaperPluginRuntime
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionStage

class ArcFishingPlugin : JavaPlugin() {
    private val hotload = PaperPluginHotload(this, ::stop)
    private var runtime: PaperPluginRuntime? = null
    private var anglers: Anglers? = null
    private var drain = CompletableFuture.completedFuture<Void>(null)

    override fun onEnable() {
        check(drain.isDone && !drain.isCompletedExceptionally) { "Previous fishing generation is still draining" }
        hotload.beginGeneration()
        hotload.register()
        PaperArcRuntime.installScheduling(this)
        ArcLogging.install(PaperLoggingPlatform(name, name), LoggingConfigSource { EmptyConfig })
        val life = PaperPluginRuntime(this, "arc-fishing")
        runtime = life
        life.start("version" to pluginMeta.version)
        saveDefaultConfig()
        val settings = FishingSettings.read(dataFolder.resolve("config.yml"))
        val profiles = Anglers(this, life.tasks)
        anglers = profiles
        val dialogs = life.own(PaperDialogRuntime(this))
        val fishing = life.own(FishingSession(this, profiles, settings))
        val commands = FishingCommands(this, profiles, fishing, dialogs)
        requireNotNull(getCommand("arcfishing")).apply {
            setExecutor(commands)
            tabCompleter = commands
        }
        fun listen(listener: Listener) = server.pluginManager.registerEvents(listener, this)
        listen(fishing)
        val spawn = server.pluginManager.isPluginEnabled("CustomFishing")
        if (spawn) listen(SpawnFishing(fishing::claimSpawn))
        life.registerHealth("fishing") {
            RuntimeHealthContribution(
                state = if (profiles.connected) RuntimeHealthState.UP else RuntimeHealthState.DEGRADED,
                dependencies = mapOf("journal" to profiles.connected),
            )
        }
        life.reportHealthEvery(1200L)
        profiles.start()
        server.onlinePlayers.filter { it.hasPermission(USE) }.forEach { profiles.load(it.uniqueId) }
        life.tasks.runTimer(1L, 1L, fishing::tick)
        life.ready("spawn_items" to spawn, "species" to Species.entries.size)
    }

    private fun stop(): Map<String, CompletionStage<*>> {
        val life = runtime ?: return mapOf("journal" to drain)
        runtime = null
        drain = anglers?.close() ?: CompletableFuture.completedFuture(null)
        anglers = null
        try {
            hotload.retireGameplayRegistrations()
        } finally {
            try { life.close() } finally { ArcLogging.close() }
        }
        return mapOf("journal" to drain)
    }

    override fun onDisable() {
        try { hotload.prepare() } finally { hotload.close() }
    }
}
