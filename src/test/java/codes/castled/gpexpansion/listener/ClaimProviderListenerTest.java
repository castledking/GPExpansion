package codes.castled.gpexpansion.listener;

import org.bukkit.Server;
import org.bukkit.event.server.PluginDisableEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginManager;
import org.junit.jupiter.api.Test;

import java.util.logging.Logger;

import static org.mockito.Mockito.*;

class ClaimProviderListenerTest {
    @Test void stopsOnlyWithTheCurrentProviderIncludingItsBukkitAlias() {
        Plugin gpx = mock(Plugin.class);
        Plugin provider = mock(Plugin.class);
        Plugin unrelated = mock(Plugin.class);
        Server server = mock(Server.class);
        PluginManager manager = mock(PluginManager.class);
        when(gpx.getServer()).thenReturn(server);
        when(gpx.isEnabled()).thenReturn(true);
        when(gpx.getLogger()).thenReturn(Logger.getAnonymousLogger());
        when(server.getPluginManager()).thenReturn(manager);
        when(manager.getPlugin("GriefPrevention")).thenReturn(provider);
        var listener = new ClaimProviderListener(gpx);
        // Paper's event constructor queries the live server for the primary thread.
        PluginDisableEvent event = mock(PluginDisableEvent.class);
        when(event.getPlugin()).thenReturn(unrelated);
        listener.onDisable(event);
        verify(manager, never()).disablePlugin(any());
        when(event.getPlugin()).thenReturn(provider);
        listener.onDisable(event);
        verify(manager).disablePlugin(gpx);
        when(manager.getPlugin("GriefPrevention")).thenReturn(null);
        when(manager.getPlugin("GriefPrevention3D")).thenReturn(provider);
        listener.onDisable(event);
        verify(manager, times(2)).disablePlugin(gpx);
        when(gpx.isEnabled()).thenReturn(false);
        listener.onDisable(event);
        verify(manager, times(2)).disablePlugin(gpx);
    }
}
