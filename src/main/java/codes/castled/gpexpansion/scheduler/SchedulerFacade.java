package codes.castled.gpexpansion.scheduler;

import codes.castled.gpexpansion.GPExpansionPlugin;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import java.util.concurrent.CompletionStage;
import java.util.function.Consumer;

public class SchedulerFacade {

    private final GPExpansionPlugin plugin;

    public SchedulerFacade(GPExpansionPlugin plugin) {
        this.plugin = plugin;
    }

    public void runGlobal(Runnable task) {
        SchedulerAdapter.runGlobal(plugin, task);
    }

    public void runAtEntity(Player player, Runnable task) {
        SchedulerAdapter.runEntity(plugin, player, () -> {
            if (player.isValid()) {
                task.run();
            }
        }, () -> {});
    }

    public void teleportEntity(Player player, Location to) {
        teleportEntity((org.bukkit.entity.Entity) player, to);
    }

    /** Called on the player's scheduler. Continue there after the async move has actually completed. */
    public void teleportPlayer(Player player, Location to, Consumer<Boolean> completed) {
        if (!SchedulerAdapter.isFolia()) {
            completed.accept(player.teleport(to));
            return;
        }
        CompletionStage<?> move;
        try {
            move = (CompletionStage<?>) player.getClass().getMethod("teleportAsync", Location.class).invoke(player, to);
        } catch (ReflectiveOperationException | RuntimeException failure) {
            plugin.getLogger().warning("Could not start claim teleport: " + failure);
            completed.accept(false);
            return;
        }
        move.whenComplete((ok, error) -> {
            if (plugin.isEnabled()) runAtEntity(player, () -> completed.accept(error == null && Boolean.TRUE.equals(ok)));
        });
    }

    /** Same as {@link #teleportEntity(Player, Location)} for any entity - vehicles, mounts, items. */
    public void teleportEntity(org.bukkit.entity.Entity entity, Location to) {
        if (SchedulerAdapter.isFolia()) {
            try {
                entity.getClass().getMethod("teleportAsync", Location.class).invoke(entity, to);
            } catch (Throwable ignored) {
                try { entity.teleport(to); } catch (Throwable ignored2) {}
            }
        } else {
            try {
                entity.teleport(to);
            } catch (Throwable ignored) {}
        }
    }

    public void runAtLocation(Location loc, Runnable task) {
        SchedulerAdapter.runAtLocation(plugin, loc, task);
    }
}
