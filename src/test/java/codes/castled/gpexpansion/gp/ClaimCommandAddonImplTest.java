package codes.castled.gpexpansion.gp;

import codes.castled.gpexpansion.GPExpansionPlugin;
import codes.castled.gpexpansion.command.ClaimCommand;
import codes.castled.gpexpansion.gui.GUIManager;
import codes.castled.gpexpansion.listener.CommandInterceptListener;
import codes.castled.gpexpansion.storage.ClaimSnapshotStore;
import codes.castled.gpexpansion.util.Config;
import codes.castled.gpexpansion.util.Messages;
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
import java.util.Map;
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
    void colorUsesTheSamePermissionsAndArgumentsOnBothCommandPaths() {
        ClaimCommand standalone;
        try (var ignored = mockConstruction(GPBridge.class)) {
            standalone = new ClaimCommand(plugin);
        }
        when(player.hasPermission("griefprevention.claims")).thenReturn(true);
        assertFalse(addon.getSubcommandCompletions(player, "claim").contains("color"));
        assertTrue(addon.getTabCompletions(player, "claim", "color", new String[]{""}).isEmpty());
        assertTrue(standalone.completeTab(player, "claim", "claim", new String[]{"color", ""}).isEmpty());

        when(player.hasPermission("griefprevention.claim.color")).thenReturn(true);
        assertEquals(List.of("color"), ClaimCommandAddonRegistry.getAdditionalSubcommandCompletions(player, "claim", "CoLo"));
        assertEquals(List.of("color"), standalone.completeTab(player, "claim", "claim", new String[]{"COLO"}));
        assertEquals(17, addon.getTabCompletions(player, "claim", "color", new String[]{""}).size());
        assertEquals(List.of("red", "reset"), addon.getTabCompletions(player, "claim", "color", new String[]{"R"}));
        assertEquals(List.of("red", "reset"), standalone.completeTab(player, "claim", "claim", new String[]{"color", "r"}));
        assertTrue(addon.getTabCompletions(player, "claim", "color", new String[]{"red", ""}).isEmpty());
        when(player.hasPermission("griefprevention.claim.color.other")).thenReturn(true);
        assertEquals(List.of("[claimId]"), addon.getTabCompletions(player, "claim", "color", new String[]{"red", ""}));
        assertTrue(addon.getSubcommandCompletions(player, "aclaim").isEmpty());
        assertTrue(addon.getTabCompletions(player, "aclaim", "color", new String[]{""}).isEmpty());
    }

    @Test
    void aliasRoutesAddonCommandsOnlyAndPreservesArguments() {
        String[] args = {"#A1b2C3", "42"};
        assertFalse(addon.handleSubcommand(new ClaimCommandContext(player, "aclaim", "color", args, null)));
        assertFalse(addon.handleSubcommand(new ClaimCommandContext(player, "claim", "transfer", args, null)));
        assertFalse(addon.handleSubcommand(new ClaimCommandContext(player, "claim", "create", args, null)));
        assertTrue(addon.handleSubcommand(new ClaimCommandContext(player, "claim", "COLOR", args, null)));
        verify(command).run(player, "claim", "claim", new String[]{"color", "#A1b2C3", "42"});
        verifyNoMoreInteractions(command);
    }

    @Test
    void addonHelpAndCompletionRespectFeatureSettingsPermissionsAndUnload() throws Throwable {
        Config config = mock(Config.class);
        GUIManager gui = mock(GUIManager.class);
        Messages messages = mock(Messages.class);
        when(plugin.getMessages()).thenReturn(messages);
        when(messages.getRaw(anyString(), anyString())).thenAnswer(call -> call.getArgument(1));
        when(plugin.getConfigManager()).thenReturn(config);
        when(plugin.getGUIManager()).thenReturn(gui);
        when(player.hasPermission("griefprevention.claims")).thenReturn(true);
        when(player.hasPermission("griefprevention.claimfly.use")).thenReturn(true);
        when(player.hasPermission("griefprevention.claim.ban")).thenReturn(true);
        List<String> available = addon.getSubcommandCompletions(player, "claim");
        assertTrue(available.containsAll(List.of("collectrent", "ban")));
        for (String hidden : List.of("unban", "banlist", "name", "icon", "desc", "map", "fly", "color")) {
            assertFalse(available.contains(hidden), hidden);
        }

        // GPExpansion still compiles against GP3D versions predating the optional help callback.
        var proxy = Proxy.getInvocationHandler(addon);
        var help = HelpApi.class.getMethod("getSubcommandHelp", CommandSender.class, String.class);
        Object[] args = {player, "claim"};
        var before = (Map<?, ?>) proxy.invoke(addon, help, args);
        assertFalse(before.containsKey("color <color|#hex|reset>"));
        when(player.hasPermission("griefprevention.claim.color")).thenReturn(true);
        when(config.isClaimFlightEnabled()).thenReturn(true);
        when(gui.isGUIEnabled()).thenReturn(true);
        available = addon.getSubcommandCompletions(player, "claim");
        assertTrue(available.containsAll(List.of("map", "fly", "color", "gui", "menu")));
        var after = (Map<?, ?>) proxy.invoke(addon, help, args);
        assertTrue(after.keySet().containsAll(List.of("color <color|#hex|reset>", "map", "fly", "gui")));
        assertFalse(after.containsKey("menu"));
        assertEquals(Map.of(), proxy.invoke(addon, help, new Object[]{player, "aclaim"}));
        ClaimCommandAddonImpl.unregister();
        assertEquals(Map.of(), proxy.invoke(addon, help, args));
    }

    interface HelpApi {
        Map<String, String> getSubcommandHelp(CommandSender sender, String root);
    }

    @Test
    void legacyFourArgumentCallbackStillRoutesSnapshots() throws Throwable {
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
