package codes.castled.gpexpansion.gp;

import codes.castled.gpexpansion.GPExpansionPlugin;
import codes.castled.gpexpansion.command.ClaimCommand;
import codes.castled.gpexpansion.listener.CommandInterceptListener;
import codes.castled.gpexpansion.storage.ClaimSnapshotStore;
import com.griefprevention.api.ClaimCommandAddon;
import com.griefprevention.api.ClaimCommandAddonRegistry;
import com.griefprevention.api.ClaimCommandContext;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ClaimCommandAddonImplTest {
    private GPExpansionPlugin plugin;
    private ClaimCommand command;
    private Player player;
    private ClaimCommandAddon addon;

    @BeforeEach
    void register() {
        plugin = mock(GPExpansionPlugin.class);
        command = mock(ClaimCommand.class);
        player = mock(Player.class);
        when(plugin.getClaimCommand()).thenReturn(command);
        when(plugin.isGp3dClaimMode()).thenReturn(true);
        when(player.hasPermission(ClaimSnapshotStore.getPermission())).thenReturn(true);
        try (var registry = mockStatic(ClaimCommandAddonRegistry.class, CALLS_REAL_METHODS)) {
            ClaimCommandAddonImpl.register(plugin);
            ClaimCommandAddonImpl.register(plugin);
            var captured = ArgumentCaptor.forClass(ClaimCommandAddon.class);
            registry.verify(() -> ClaimCommandAddonRegistry.register(captured.capture()), times(1));
            addon = captured.getValue();
        }
    }

    @AfterEach
    void unregister() {
        ClaimCommandAddonImpl.unregister();
    }

    @Test
    void registryCanRemoveTheExactProxyAndOldCallbacksStayInactiveAfterReload() {
        assertEquals(addon, addon);
        assertFalse(addon.equals(null));
        assertEquals(System.identityHashCode(addon), addon.hashCode());
        assertNotNull(addon.toString());
        assertEquals(List.of("snapshot"), roots());
        ClaimCommandAddonImpl.unregister();
        assertTrue(roots().isEmpty());
        ClaimCommandAddonImpl.register(plugin);
        assertFalse(addon.handleSubcommand(snapshot("list")));
        assertTrue(addon.getSubcommandCompletions(player, "claim").isEmpty());
        assertTrue(ClaimCommandAddonRegistry.handleAddonSubcommand(snapshot("list")));
        verify(command).run(player, "claim", "claim", new String[]{"snapshot", "list"});
    }

    @Test
    void replacingThePluginRevokesThePreviousBinding() {
        GPExpansionPlugin replacement = mock(GPExpansionPlugin.class);
        ClaimCommand replacementCommand = mock(ClaimCommand.class);
        when(replacement.getClaimCommand()).thenReturn(replacementCommand);
        ClaimCommandAddonImpl.register(replacement);
        assertFalse(addon.handleSubcommand(snapshot("list")));
        assertTrue(ClaimCommandAddonRegistry.handleAddonSubcommand(snapshot("list")));
        verify(replacementCommand).run(player, "claim", "claim", new String[]{"snapshot", "list"});
        verifyNoInteractions(command);
    }

    @Test
    void contextPreservesTheArgumentTailAndIgnoresOtherCommands() {
        assertFalse(addon.handleSubcommand(new ClaimCommandContext(player, "aclaim", "snapshot", new String[0], null)));
        assertFalse(addon.handleSubcommand(new ClaimCommandContext(player, "claim", "other", new String[0], null)));
        assertTrue(ClaimCommandAddonRegistry.handleAddonSubcommand(snapshot("remove", "AbC")));
        verify(command).run(player, "claim", "claim", new String[]{"snapshot", "remove", "AbC"});
        verifyNoMoreInteractions(command);
    }

    @Test
    void literalRootIsInterceptedOnceAndAliasesReachGp3dWithTheCanonicalRoot() {
        CommandInterceptListener listener;
        try (var ignored = mockConstruction(GPBridge.class)) {
            listener = new CommandInterceptListener(plugin);
        }
        PlayerCommandPreprocessEvent literal = new PlayerCommandPreprocessEvent(player, "/claim snapshot list", Set.of());
        listener.onPreprocess(literal);
        assertTrue(literal.isCancelled());
        verify(command).run(player, "claim", "claim", new String[]{"snapshot", "list"});

        PlayerCommandPreprocessEvent alias = new PlayerCommandPreprocessEvent(player, "/land snapshot create 42", Set.of());
        listener.onPreprocess(alias);
        assertFalse(alias.isCancelled());
        // UnifiedCommandHandler passes canonical command names even for configured aliases.
        assertTrue(ClaimCommandAddonRegistry.handleAddonSubcommand(snapshot("create", "42")));
        verify(command).run(player, "claim", "claim", new String[]{"snapshot", "create", "42"});
        verifyNoMoreInteractions(command);
    }

    @Test
    void legacyFourArgumentCallbackStillRoutesOnlySnapshots() throws Throwable {
        var handler = Proxy.getInvocationHandler(addon);
        var method = LegacyApi.class.getMethod("executeSubcommand", CommandSender.class, String.class,
                String.class, String[].class);
        assertEquals(false, handler.invoke(addon, method, new Object[]{player, "claim", "other", null}));
        assertEquals(true, handler.invoke(addon, method, new Object[]{player, "claim", "snapshot", null}));
        verify(command).run(player, "claim", "claim", new String[]{"snapshot"});
        verifyNoMoreInteractions(command);
    }

    @Test
    void snapshotSuggestionsRequirePermissionAndKeepTheTrailingEmptyArgument() {
        assertEquals(List.of("create"), addon.getTabCompletions(player, "claim", "snapshot", new String[]{"cr"}));
        assertEquals(List.of("all", "[claimId]"), addon.getTabCompletions(player, "claim", "snapshot", new String[]{"list", ""}));
        assertEquals(List.of("[claimId]"), addon.getTabCompletions(player, "claim", "snapshot", new String[]{"create", ""}));
        when(player.hasPermission(ClaimSnapshotStore.getPermission())).thenReturn(false);
        assertTrue(roots().isEmpty());
        assertTrue(addon.getTabCompletions(player, "claim", "snapshot", new String[]{""}).isEmpty());
    }

    private List<String> roots() {
        return ClaimCommandAddonRegistry.getAdditionalSubcommandCompletions(player, "claim", "snap");
    }

    private ClaimCommandContext snapshot(String... tail) {
        return new ClaimCommandContext(player, "claim", "snapshot", tail, null);
    }

    interface LegacyApi {
        boolean executeSubcommand(CommandSender sender, String root, String subcommand, String[] args);
    }
}
