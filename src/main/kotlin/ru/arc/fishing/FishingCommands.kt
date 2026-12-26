package ru.arc.fishing

import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import org.bukkit.command.Command
import org.bukkit.command.CommandSender
import org.bukkit.command.ConsoleCommandSender
import org.bukkit.command.RemoteConsoleCommandSender
import org.bukkit.command.TabExecutor
import org.bukkit.entity.Player
import org.bukkit.plugin.Plugin
import ru.arc.paper.menu.PaperDialogRuntime
import java.util.logging.Level

internal fun localConsole(sender: CommandSender) = sender is ConsoleCommandSender && sender !is RemoteConsoleCommandSender
internal fun canAdmin(sender: CommandSender) = localConsole(sender) || sender is Player && sender.isOnline && sender.hasPermission(ADMIN)

internal class FishingCommands(
    private val plugin: Plugin,
    private val anglers: Anglers,
    private val fishing: FishingSession,
    dialogs: PaperDialogRuntime,
) : TabExecutor {
    private val atlas = AtlasMenu(dialogs, ::snapshot, ::select, ::bait, ::toggle)

    private fun snapshot(p: Player): AtlasView {
        val source = fishing.settings.fishery(p).takeIf { p.hasPermission(USE) }
        val journal = anglers.load(p.uniqueId)
        return AtlasView(journal.orEmpty(), anglers.target(p), anglers.bait(p), anglers.enabled(p, source),
            source != null, fishing.spot(p), anglers.packed(p, fishing.settings.art), journal != null,
            canToggle = source == Fishery.SURVIVAL, busy = fishing.busy(p))
    }

    private fun select(p: Player, fish: Species?) {
        if (p.hasPermission(USE) && fishing.settings.fishery(p) != null) anglers.select(p, fish)
    }

    private fun bait(p: Player, bait: Bait) {
        if (!p.hasPermission(USE) || !anglers.enabled(p, fishing.settings.fishery(p))) return p.sendMessage(Messages["no"])
        if (fishing.busy(p)) return p.sendMessage(Messages["switch"])
        anglers.changeBait(p, bait)
        p.sendMessage("Наживка · ${bait.title}")
    }

    private fun toggle(p: Player) = mode(p, !anglers.enabled(p, fishing.settings.fishery(p)))

    private fun mode(p: Player, value: Boolean) {
        if (!p.hasPermission(USE) || fishing.settings.fishery(p) != Fishery.SURVIVAL) {
            p.sendMessage("Выбрать способ ловли можно в обычном мире Выживания.")
            return
        }
        if (fishing.busy(p)) return p.sendMessage(Messages["switch"])
        anglers.toggle(p, value)
    }

    override fun onCommand(sender: CommandSender, command: Command, label: String, args: Array<out String>): Boolean {
        val verb = args.firstOrNull()?.lowercase().orEmpty()
        if (verb == "debug") {
            if (localConsole(sender)) sender.sendMessage("ArcFishing v${plugin.pluginMeta.version} journal=${anglers.connected} " +
                "waiting=${fishing.waiting} playing=${fishing.playing} won=${fishing.awarded} lost=${fishing.misses} " +
                "item_errors=${fishing.failures} art=${fishing.settings.art} worlds=${fishing.settings.worlds.size}")
            else sender.sendMessage("Команда недоступна.")
            return true
        }
        if (verb == "admin" || verb == "reload" || sender !is Player) {
            if (!canAdmin(sender)) sender.sendMessage("Команда недоступна.")
            else if (verb == "reload") reload(sender)
            else sender.sendMessage("ArcFishing ${plugin.pluginMeta.version} · Атлас ${if (anglers.connected) "доступен" else "ждёт хранилище"}" +
                " · Забросов ${fishing.waiting} · Вываживают ${fishing.playing}\n/arcfishing reload — перечитать настройки")
            return true
        }
        if (!sender.hasPermission(USE)) {
            sender.sendMessage(Messages["no"])
            return true
        }
        val page = args.getOrNull(1)?.toIntOrNull()?.coerceIn(1, (Species.entries.size + 3) / 4) ?: 1
        when (verb) {
            "on", "off" -> mode(sender, verb == "on")
            "bait" -> {
                val value = args.getOrNull(1)?.toIntOrNull()?.let { Bait.entries.getOrNull(it) }
                if (value == null) sender.sendMessage(Bait.entries.joinToString("\n") { "/fish bait ${it.ordinal} — ${it.title}" })
                else bait(sender, value)
            }
            "text" -> text(sender, page)
            "", "page", "art", "plain" -> {
                if (verb == "art" || verb == "plain") anglers.images(sender, verb == "art")
                // Behind a proxy Paper can report a legacy protocol for a client already using dialogs.
                // ArcCore and ViaBackwards handle presentation. Only an explicit /fish text uses chat.
                atlas.open(sender, page - 1)
            }
            else -> sender.sendMessage("/fish — атлас · /fish text — список · /fish bait — наживки")
        }
        return true
    }

    private fun reload(sender: CommandSender) {
        try {
            val next = FishingSettings.read(plugin.dataFolder.resolve("config.yml"))
            fishing.close()
            fishing.settings = next
            sender.sendMessage("Настройки рыбалки обновлены.")
        } catch (failure: Exception) {
            plugin.logger.log(Level.WARNING, "Fishing settings rejected", failure)
            sender.sendMessage("Проверьте config.yml. Сохранены прежние настройки.")
        }
    }

    private fun text(p: Player, page: Int) {
        val view = snapshot(p)
        if (!view.ready) p.sendMessage(Messages["data"])
        p.sendMessage(Component.text("Атлас рыбака · $page / ${(Species.entries.size + 3) / 4}", NamedTextColor.AQUA))
        Species.entries.drop((page - 1) * 4).take(4).forEach {
            val best = view.journal[it.id]?.bestMm?.let(::formatLength) ?: "—"
            p.sendMessage("${view.name(it)} · ${it.spot.title} · ${it.bait.title} · $best")
        }
        if (page * 4 < Species.entries.size) p.sendMessage("/fish text ${page + 1} — дальше")
        if (view.canToggle) p.sendMessage(if (view.enabled) "/fish off — обычная ловля" else "/fish on — ловля по атласу")
        p.sendMessage("/fish bait — наживки · При поклёвке нажмите ПКМ. В игре используйте ЛКМ или ПКМ.")
    }

    override fun onTabComplete(sender: CommandSender, command: Command, alias: String, args: Array<out String>): List<String> {
        if (args.size != 1) return emptyList()
        return buildList {
            if (sender is Player && sender.hasPermission(USE)) {
                addAll(listOf("text", "art", "plain", "bait"))
                if (fishing.settings.fishery(sender) == Fishery.SURVIVAL) addAll(listOf("on", "off"))
            }
            if (canAdmin(sender)) addAll(listOf("admin", "reload"))
            if (localConsole(sender)) add("debug")
        }.filter { it.startsWith(args[0], ignoreCase = true) }
    }
}
