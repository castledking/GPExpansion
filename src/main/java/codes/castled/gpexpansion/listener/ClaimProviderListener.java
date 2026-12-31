package codes.castled.gpexpansion.listener;

import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.server.PluginDisableEvent;
import org.bukkit.plugin.Plugin;

/** A reloaded provider defines new Claim, ClaimPermission and PlayerData classes. */
public final class ClaimProviderListener implements Listener {
    private final Plugin expansion;

    public ClaimProviderListener(Plugin expansion) {
        this.expansion = expansion;
    }

    @EventHandler
    public void onDisable(PluginDisableEvent event) {
        if (!expansion.isEnabled()) return;
        var manager = expansion.getServer().getPluginManager();
        var provider = manager.getPlugin("GriefPrevention");
        if (provider == null) provider = manager.getPlugin("GriefPrevention3D");
        if (event.getPlugin() != provider) return;
        // The JVM cannot rebind already linked API types in this plugin's class loader.
        expansion.getLogger().info("The claim provider is stopping. Stopping GPExpansion with it. "
                + "Start both together on the next server start.");
        manager.disablePlugin(expansion);
    }
}
