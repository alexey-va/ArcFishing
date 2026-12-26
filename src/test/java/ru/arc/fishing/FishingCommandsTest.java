package ru.arc.fishing;

import kotlin.Unit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;
import ru.arc.core.LifecycleTaskScope;
import ru.arc.core.TestTaskScheduler;
import ru.arc.paper.menu.PaperDialogRuntime;
import ru.arc.paper.testing.MockBukkitTestRuntime;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

class FishingCommandsTest {
    @Test
    void proxyProtocolDoesNotTurnTheAtlasIntoChat() {
        try (var paper = MockBukkitTestRuntime.open();
             var tasks = new LifecycleTaskScope(new TestTaskScheduler(), true)) {
            var plugin = paper.createSimplePlugin("FishingAtlas");
            var player = new PlayerMock(paper.getServer(), "AtlasPlayer") {
                @Override public int getProtocolVersion() { return -1; }
            };
            paper.getServer().addPlayer(player);
            player.addAttachment(plugin, "arcfishing.use", true);
            var command = new Command("arcfishing") {
                @Override public boolean execute(CommandSender sender, String label, String[] args) {
                    throw new AssertionError("Unexpected redispatch");
                }
            };
            var opened = new ArrayList<String>();
            var anglers = new Anglers(plugin, tasks);
            var settings = new FishingSettings("rc_origin_spawn", Set.of(), true);
            try (var session = new FishingSession(plugin, anglers, settings);
                 var dialogs = new PaperDialogRuntime(plugin, (viewer, screen, registration) -> {
                     opened.add(screen.getId());
                     return Unit.INSTANCE;
                 })) {
                anglers.images(player, true);
                var commands = new FishingCommands(plugin, anglers, session, dialogs);
                commands.onCommand(player, command, "fish", new String[0]);
                commands.onCommand(player, command, "arcfishing", new String[]{"page", "5"});
                assertEquals(List.of("fishing.atlas", "fishing.atlas"), opened);
                commands.onCommand(player, command, "fish", new String[]{"text"});
                assertEquals(2, opened.size());
            } finally {
                anglers.close().join();
            }
        }
    }
}
