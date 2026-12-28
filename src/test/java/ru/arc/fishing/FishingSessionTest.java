package ru.arc.fishing;

import org.bukkit.Material;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.FishHookMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;
import ru.arc.core.LifecycleTaskScope;
import ru.arc.core.TestTaskScheduler;
import ru.arc.paper.testing.MockBukkitTestRuntime;

import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class FishingSessionTest {
    @Test
    void spawnBlocksUnclaimedCatchesWhileSurvivalKeepsVanillaFishing() {
        try (var paper = MockBukkitTestRuntime.open();
             var tasks = new LifecycleTaskScope(new TestTaskScheduler(), true)) {
            var plugin = paper.createSimplePlugin("FishingAtlas");
            var player = paper.addPlayer("Angler");
            var world = player.getWorld().getName();
            var anglers = new Anglers(plugin, tasks);
            var spawn = new FishingSettings(world, Set.of(), true);
            try (var session = new FishingSession(plugin, anglers, spawn)) {
                paper.getServer().getPluginManager().registerEvents(session, plugin);
                player.getInventory().setItemInMainHand(new ItemStack(Material.FISHING_ROD));
                player.getInventory().setItemInOffHand(new ItemStack(Material.FISHING_ROD));
                var permission = player.addAttachment(plugin, "arcfishing.use", false);
                assertTrue(event(player, EquipmentSlot.HAND, PlayerFishEvent.State.FISHING).isCancelled());
                assertEquals(Messages.INSTANCE.get("no"), player.nextActionBar());
                permission.setPermission("arcfishing.use", true);
                assertTrue(event(player, EquipmentSlot.OFF_HAND, PlayerFishEvent.State.FISHING).isCancelled());
                assertEquals(Messages.INSTANCE.get("main-hand"), player.nextActionBar());
                // No Redis service, so even an authorised player cannot start an atlas game.
                assertTrue(event(player, EquipmentSlot.HAND, PlayerFishEvent.State.FISHING).isCancelled());
                assertEquals(Messages.INSTANCE.get("data"), player.nextActionBar());
                var stale = event(player, EquipmentSlot.HAND, PlayerFishEvent.State.CAUGHT_FISH);
                assertTrue(stale.isCancelled());
                assertEquals(0, stale.getExpToDrop());
                assertTrue(stale.getHook().isDead());
                session.setSettings(new FishingSettings(null, Set.of(world), true));
                for (boolean atlas : new boolean[]{false, true}) {
                    anglers.toggle(player, atlas);
                    for (var hand : new EquipmentSlot[]{EquipmentSlot.HAND, EquipmentSlot.OFF_HAND}) {
                        assertFalse(event(player, hand, PlayerFishEvent.State.FISHING).isCancelled());
                        var vanilla = event(player, hand, PlayerFishEvent.State.CAUGHT_FISH);
                        assertFalse(vanilla.isCancelled());
                        assertEquals(5, vanilla.getExpToDrop());
                        assertFalse(vanilla.getHook().isDead());
                    }
                }
                assertEquals(0, session.getWaiting());
                assertEquals(0, session.getAwarded());
            } finally {
                anglers.close().join();
            }
        }
    }

    private PlayerFishEvent event(PlayerMock player, EquipmentSlot hand, PlayerFishEvent.State state) {
        var hook = new FishHookMock(player.getServer(), UUID.randomUUID());
        var caught = state == PlayerFishEvent.State.CAUGHT_FISH
            ? player.getWorld().dropItem(player.getLocation(), new ItemStack(Material.COD)) : null;
        var event = new PlayerFishEvent(player, caught, hook, hand, state);
        event.setExpToDrop(5);
        player.getServer().getPluginManager().callEvent(event);
        return event;
    }
}
