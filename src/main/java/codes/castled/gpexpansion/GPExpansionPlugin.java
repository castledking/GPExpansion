package codes.castled.gpexpansion;

import codes.castled.gpexpansion.command.CancelSetupCommand;
import codes.castled.gpexpansion.command.ClaimCommand;
import codes.castled.gpexpansion.command.ClaimFlyCommand;
import codes.castled.gpexpansion.command.ClaimInfoCommand;
import codes.castled.gpexpansion.command.GPXCommand;
import codes.castled.gpexpansion.command.MailboxCommand;
import codes.castled.gpexpansion.command.RentClaimCommand;
import codes.castled.gpexpansion.command.SellClaimCommand;
import codes.castled.gpexpansion.config.VersionManager;
import codes.castled.gpexpansion.claimfly.ClaimFlyManager;
import codes.castled.gpexpansion.setup.SetupWizardManager;
import codes.castled.gpexpansion.setup.SetupChatListener;
import codes.castled.gpexpansion.setup.SignAutoPasteListener;
import codes.castled.gpexpansion.gp.GPBridge;
import codes.castled.gpexpansion.listener.SignListener;
import codes.castled.gpexpansion.listener.MailboxListener;
import codes.castled.gpexpansion.listener.BanEnforcementListener;
import codes.castled.gpexpansion.command.PaperCommandWrapper;
import codes.castled.gpexpansion.permission.SignLimitManager;
import codes.castled.gpexpansion.sign.SignMoveManager;
import codes.castled.gpexpansion.scheduler.SchedulerAdapter;
import codes.castled.gpexpansion.platform.PlatformDetection; import codes.castled.gpexpansion.startup.StartupHeader; import codes.castled.gpexpansion.util.Config;
import codes.castled.gpexpansion.util.Messages;
import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.command.Command;
import org.bukkit.command.CommandMap;
import org.bukkit.entity.Player;

import java.util.Arrays;
import java.util.Collections;
import java.util.Locale;
import java.util.function.Supplier;

public final class GPExpansionPlugin extends JavaPlugin {

    private static GPExpansionPlugin instance;

    private codes.castled.gpexpansion.economy.EconomyManager economyManager;
    private codes.castled.gpexpansion.economy.TaxManager taxManager;
    private codes.castled.gpexpansion.sign.RentalSignManager rentalSignManager;
    private codes.castled.gpexpansion.scheduler.SchedulerFacade schedulerFacade;
    private codes.castled.gpexpansion.permission.PermissionService permissionService;
    private codes.castled.gpexpansion.reminder.RentalReminderService reminderService;
    private codes.castled.gpexpansion.confirm.ConfirmationService confirmationService;
    private codes.castled.gpexpansion.storage.ClaimDataStore claimDataStore;
    private codes.castled.gpexpansion.storage.ClaimSnapshotStore snapshotStore;
    private codes.castled.gpexpansion.gui.GUIManager guiManager;
    private SignLimitManager signLimitManager;
    private MailboxListener mailboxListener;
    private SetupWizardManager setupWizardManager;
    private codes.castled.gpexpansion.gui.DescriptionInputManager descriptionInputManager;
    private Messages messages;
    private codes.castled.gpexpansion.util.Config configManager;
    private VersionManager versionManager;
    private codes.castled.gpexpansion.permission.PermissionManager permissionManager;
    private ClaimCommand claimCommand;
    private boolean gp3dClaimMode;
    private codes.castled.gpexpansion.listener.SignDisplayListener signDisplayListener;
    private codes.castled.gpexpansion.scheduler.TaskHandle evictionDisplayTickTask;
    private ClaimFlyManager claimFlyManager;
    private codes.castled.gpexpansion.waypoint.ClaimWaypointManager claimWaypointManager;
    private codes.castled.gpexpansion.waypoint.WaypointModeStore waypointModeStore;
    private codes.castled.gpexpansion.integration.map.ClaimMapIntegrationsService claimMapIntegrationsService;
    private codes.castled.gpexpansion.transfer.ClaimTransferService claimTransferService;
    private codes.castled.gpexpansion.flags.ClaimFlagStore claimFlagStore;
    private codes.castled.gpexpansion.flags.ClaimFlagManager claimFlagManager;
    private codes.castled.gpexpansion.gui.ChatPromptManager chatPromptManager;
    private codes.castled.gpexpansion.market.MarketManager marketManager;

    public codes.castled.gpexpansion.waypoint.WaypointModeStore getWaypointModeStore() {
        return waypointModeStore;
    }
    private codes.castled.gpexpansion.pack.ClaimWaypointPackService claimWaypointPackService;
    private codes.castled.gpexpansion.listener.ClaimFlyListener claimFlyListener;
    private codes.castled.gpexpansion.api.ClaimMetadataService metadataService;
    private SignMoveManager signMoveManager;
    private long startupStartTime;

    public long getStartupStartTime() {
        return startupStartTime;
    }

    private void displayEnabledHeader() {
        try {
            StartupHeader startupHeader = new StartupHeader(this);
            String message = startupHeader.getRandomHeader();
            if (message == null) return;

            Bukkit.getConsoleSender().sendMessage(message);
        } catch (Exception e) {
            this.getLogger().warning("Failed to display enabled header: " + e.getMessage());
        }
    }

    @Override
    public void onEnable() {
        instance = this;
        startupStartTime = System.currentTimeMillis();

        // Initialize config manager (handles defaults automatically)
        configManager = new codes.castled.gpexpansion.util.Config(this);
        configManager.load();
        
        // Initialize messages/lang system
        messages = new Messages(this);
        
        // Enable debug mode if configured
        if (configManager.isDebugEnabled()) {
            GPBridge.setDebug(true);
            debug("Debug mode enabled for GPBridge");
        }
        
        // Initialize managers
        economyManager = new codes.castled.gpexpansion.economy.EconomyManager(this);
        taxManager = new codes.castled.gpexpansion.economy.TaxManager(this);
        rentalSignManager = new codes.castled.gpexpansion.sign.RentalSignManager(this);
        schedulerFacade = new codes.castled.gpexpansion.scheduler.SchedulerFacade(this);
        permissionService = new codes.castled.gpexpansion.permission.PermissionService();

        // Load tax settings
        taxManager.loadTaxSettings();

        // Setup economy if Vault present
        economyManager.setupEconomy();
        permissionService.setupVaultPermission();

        // Initialize version manager and check for migrations
        versionManager = new VersionManager(this);
        versionManager.checkAndMigrateConfiguration();
        // VersionManager writes through JavaPlugin's FileConfiguration. Refresh the
        // dedicated config wrapper so first-start defaults and migrations apply now,
        // rather than only after the next server restart.
        configManager.reload();

        // Load stores
        claimDataStore = new codes.castled.gpexpansion.storage.ClaimDataStore(this);
        claimDataStore.load();
        snapshotStore = new codes.castled.gpexpansion.storage.ClaimSnapshotStore(this);

        // Initialize metadata service
        metadataService = codes.castled.gpexpansion.api.ClaimMetadataService.create(claimDataStore);
        
        // Initialize GUI manager
        guiManager = new codes.castled.gpexpansion.gui.GUIManager(this);
        claimTransferService = new codes.castled.gpexpansion.transfer.ClaimTransferService(this);
        chatPromptManager = new codes.castled.gpexpansion.gui.ChatPromptManager(this);

        // Built-in claim flags (no GPFlags required)
        claimFlagStore = new codes.castled.gpexpansion.flags.ClaimFlagStore(this);
        claimFlagStore.load();
        claimFlagManager = new codes.castled.gpexpansion.flags.ClaimFlagManager(this, claimFlagStore);

        // Claim Market manager (listings, purchase history, remote mailbox mail/letters)
        marketManager = new codes.castled.gpexpansion.market.MarketManager(this);
        marketManager.start();
        
        // Initialize sign limit manager
        signLimitManager = new codes.castled.gpexpansion.permission.SignLimitManager(this);
        claimFlyManager = new ClaimFlyManager(this);
        // Before the waypoint manager, which reads each viewer's bar mode from it; /claim bar needs it
        // even when waypoints are switched off.
        waypointModeStore = new codes.castled.gpexpansion.waypoint.WaypointModeStore(this);
        claimWaypointManager = new codes.castled.gpexpansion.waypoint.ClaimWaypointManager(this);

        // Initialize permission manager (handles dynamic gpx.player permissions)
        try {
            permissionManager = new codes.castled.gpexpansion.permission.PermissionManager(this);
        } catch (NoClassDefFoundError e) {
            permissionManager = null;
            debug("Vault classes not available - permission management features disabled");
        } catch (Exception e) {
            permissionManager = null;
            getLogger().warning("Failed to initialize PermissionManager: " + e.getMessage());
        }

        // Start reminder service
        reminderService = new codes.castled.gpexpansion.reminder.RentalReminderService(this);
        reminderService.start();

        // Start confirmation service
        confirmationService = new codes.castled.gpexpansion.confirm.ConfirmationService(this);

        // Register before the normal sign listeners so selection clicks are consumed first.
        Bukkit.getPluginManager().registerEvents(new codes.castled.gpexpansion.listener.ClaimProviderListener(this), this);
        signMoveManager = new SignMoveManager(this);
        Bukkit.getPluginManager().registerEvents(signMoveManager, this);
        if (signMoveManager.registerSignOpenHook()) {
            debug("- Registered sign-open popup suppression hook for SignMoveManager");
        }

        registerPluginCommands();

        if (Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            new codes.castled.gpexpansion.placeholder.GPXPlaceholderExpansion(this).register();
            debug("- Registered PlaceholderAPI placeholders (%gpx_*)");
        }

        // Register listeners
        debug("Registering event listeners...");
        
        SignListener signListener = new SignListener(this);
        Bukkit.getPluginManager().registerEvents(signListener, this);
        debug("- Registered SignListener: " + signListener.getClass().getName());
        
        mailboxListener = new MailboxListener(this);
        Bukkit.getPluginManager().registerEvents(mailboxListener, this);
        debug("- Registered MailboxListener: " + mailboxListener.getClass().getName());
        
        BanEnforcementListener banListener = new BanEnforcementListener(this);
        Bukkit.getPluginManager().registerEvents(banListener, this);
        debug("- Registered BanEnforcementListener: " + banListener.getClass().getName());
        
        codes.castled.gpexpansion.listener.CommandInterceptListener commandListener = 
            new codes.castled.gpexpansion.listener.CommandInterceptListener(this);
        Bukkit.getPluginManager().registerEvents(commandListener, this);
        debug("- Registered CommandInterceptListener: " + commandListener.getClass().getName());
        // Protect rent/buy signs and their supports from griefing and enforce deletion flow
        Bukkit.getPluginManager().registerEvents(new codes.castled.gpexpansion.listener.SignProtectionListener(this), this);
        // Prevent claim abandonment during active rentals / sold mailboxes / market listings
        Bukkit.getPluginManager().registerEvents(new codes.castled.gpexpansion.listener.ClaimAbandonListener(this), this);
        // Protect virtual-protocol mailbox containers and sync broken signs out of MarketManager
        Bukkit.getPluginManager().registerEvents(new codes.castled.gpexpansion.listener.MailboxContainerListener(this), this);
        // Market unread mail join notifications
        Bukkit.getPluginManager().registerEvents(marketManager, this);
        registerClaimFlagListeners();
        codes.castled.gpexpansion.gui.ChatPromptManager.ChatListener chatPromptListener =
            new codes.castled.gpexpansion.gui.ChatPromptManager.ChatListener(this, chatPromptManager);
        Bukkit.getPluginManager().registerEvents(chatPromptListener, this);
        chatPromptListener.registerPaperHook();
        // Join reminders
        Bukkit.getPluginManager().registerEvents(new codes.castled.gpexpansion.listener.ReminderJoinListener(this), this);
        // Dynamic sign display ([Renew], [Evicted] countdown, item scroll)
        signDisplayListener = new codes.castled.gpexpansion.listener.SignDisplayListener(this);
        Bukkit.getPluginManager().registerEvents(signDisplayListener, this);
        startEvictionDisplayTick();
        // Economy late-hook listener
        Bukkit.getPluginManager().registerEvents(new codes.castled.gpexpansion.listener.EconomyHookListener(this), this);
        // Claim flight listener
        claimFlyListener = new codes.castled.gpexpansion.listener.ClaimFlyListener(this);
        Bukkit.getPluginManager().registerEvents(claimFlyListener, this);
        debug("- Registered ClaimFlyListener for claim flight feature");
        // Claim waypoint markers (vanilla locator bar bowties)
        if (configManager.areClaimWaypointsEnabled()) {
            codes.castled.gpexpansion.listener.ClaimWaypointListener cwl =
                new codes.castled.gpexpansion.listener.ClaimWaypointListener(this);
            Bukkit.getPluginManager().registerEvents(cwl, this);
            if (cwl.registerPaperGameRuleHook()) {
                debug("- Registered WorldGameRuleChangeEvent hook for ClaimWaypointListener");
            }
            getServer().getMessenger().registerOutgoingPluginChannel(this,
                codes.castled.gpexpansion.waypoint.ClaimWaypointManager.CLAIM_DATA_CHANNEL);
            // CrowBar's claim key and /claim bar share one mode. Registered here, once: Paper only
            // tells clients which channels a plugin listens on as they join, and that announcement
            // is how CrowBar knows its claim key can ask for a new mode.
            getServer().getMessenger().registerOutgoingPluginChannel(this,
                codes.castled.gpexpansion.waypoint.ClaimWaypointManager.CLAIM_MODE_CHANNEL);
            getServer().getMessenger().registerIncomingPluginChannel(this,
                codes.castled.gpexpansion.waypoint.ClaimWaypointManager.CLAIM_MODE_CHANNEL,
                (channel, player, message) -> {
                    codes.castled.gpexpansion.waypoint.ClaimWaypointManager manager = claimWaypointManager;
                    if (manager != null) manager.handleModeRequest(player, message);
                });
            // Only unmodified clients need the pack; CrowBar pins the bowtie sprite itself.
            if (!configManager.areClaimWaypointsCrowbarOnly()) {
                claimWaypointPackService = new codes.castled.gpexpansion.pack.ClaimWaypointPackService(this);
                claimWaypointPackService.setup();
            }
            // Deferred so GP3D has finished loading its claim data before the first build.
            codes.castled.gpexpansion.scheduler.SchedulerAdapter.runLaterGlobal(
                this, claimWaypointManager::start, 40L);
            debug("- Registered ClaimWaypointListener for claim locator-bar waypoints");
        }
        // Claim teleport movement listener (cancels teleport if player moves during delay)
        if (configManager.isClaimTeleportCancelOnMove()) {
            Bukkit.getPluginManager().registerEvents(new codes.castled.gpexpansion.listener.ClaimTeleportListener(this, claimCommand), this);
            debug("- Registered ClaimTeleportListener for teleport movement detection");
        }
        registerAccrualListener();

        // Dynmap / BlueMap claim boundary markers (optional, late-hooking when the map
        // plugin enables after us).
        if (configManager.isDynmapIntegrationEnabled()
                || configManager.isBlueMapIntegrationEnabled()) {
            claimMapIntegrationsService = new codes.castled.gpexpansion.integration.map.ClaimMapIntegrationsService(this);
            claimMapIntegrationsService.start();
            debug("- Started map claim boundary integration (Dynmap/BlueMap)");
        }

        displayEnabledHeader();

        codes.castled.gpexpansion.scheduler.SchedulerAdapter.runLaterGlobal(
            this, () -> codes.castled.gpexpansion.sign.ExternalSignConflicts.logActiveConflicts(this), 1L);

        debug(() -> "GPExpansion enabled");
    }

    private void registerClaimFlagListeners() {
        codes.castled.gpexpansion.flags.ClaimFlagListener flagListener =
            new codes.castled.gpexpansion.flags.ClaimFlagListener(claimFlagManager);
        Bukkit.getPluginManager().registerEvents(flagListener, this);
        try {
            Bukkit.getPluginManager().registerEvents(new codes.castled.gpexpansion.flags.ClaimFlagGPListener(
                claimFlagManager, flagListener, claimFlagStore::save), this);
        } catch (NoClassDefFoundError | RuntimeException e) {
            getLogger().warning("This GriefPrevention build lacks the events needed for flags to override its protection ("
                + e.getMessage() + "); Deny flags still work, Allow flags on protected actions won't.");
        }
        debug("- Registered built-in claim flag listeners");
    }

    private boolean accrualListenerRegistered = false;

    private void registerAccrualListener() {
        if (accrualListenerRegistered) return;
        if (!Bukkit.getPluginManager().isPluginEnabled("GriefPrevention")) {
            if (Bukkit.getPluginManager().getPlugin("GriefPrevention") != null) {
                // GPExpansion loads BEFORE GriefPrevention; retry once GP finishes enabling.
                SchedulerAdapter.runLaterGlobal(this, this::registerAccrualListener, 1L);
            } else {
                debug("- Skipped AccrualListener because GriefPrevention is not installed");
            }
            return;
        }
        accrualListenerRegistered = true;

        try {
            Bukkit.getPluginManager().registerEvents(new codes.castled.gpexpansion.listener.AccrualListener(this), this);
            debug("- Registered AccrualListener for claim block accrual profiles");
        } catch (NoClassDefFoundError error) {
            getLogger().warning("- Skipped AccrualListener because this GriefPrevention build does not expose the required accrual events: " + error.getMessage());
        }
    }

    @SuppressWarnings("unchecked")
    private void unregisterExistingClaimCommands() throws ReflectiveOperationException {
        Object mapObj = getServer().getClass().getMethod("getCommandMap").invoke(getServer());
        if (!(mapObj instanceof CommandMap)) return;
        CommandMap map = (CommandMap) mapObj;

        // Access knownCommands map reflectively (walk class hierarchy)
        Class<?> cls = map.getClass();
        java.lang.reflect.Field f = null;
        while (cls != null && f == null) {
            try {
                f = cls.getDeclaredField("knownCommands");
            } catch (NoSuchFieldException ignored) {
                cls = cls.getSuperclass();
            }
        }
        if (f == null) {
            getLogger().warning("Could not reflectively access knownCommands; cannot override /claim");
            return;
        }
        f.setAccessible(true);
        Object raw = f.get(map);
        if (!(raw instanceof java.util.Map)) return;
        java.util.Map<String, Command> known = (java.util.Map<String, Command>) raw;

        // Attempt to unregister both bare and namespaced entries
        String[] labels = new String[]{
                "claim",
                "griefprevention:claim",
                ("gpexpansion:claim"),
                // Also ensure we take over adminclaimlist
                "adminclaimlist",
                "adminclaimslist",
                "griefprevention:adminclaimlist",
                "griefprevention:adminclaimslist",
                ("gpexpansion:adminclaimlist"),
                ("gpexpansion:adminclaimslist")
        };
        for (String label : labels) {
            Command existing = known.get(label);
            if (existing != null) {
                try {
                    existing.unregister(map);
                } catch (Throwable ignored) { }
                known.remove(label);
                debug("Unregistered existing command label: " + label);
            }
        }
    }

    @SuppressWarnings("unchecked")
    private void unregisterExistingCommands(String... labels) throws ReflectiveOperationException {
        Object mapObj = getServer().getClass().getMethod("getCommandMap").invoke(getServer());
        if (!(mapObj instanceof CommandMap)) return;
        CommandMap map = (CommandMap) mapObj;

        Class<?> cls = map.getClass();
        java.lang.reflect.Field f = null;
        while (cls != null && f == null) {
            try {
                f = cls.getDeclaredField("knownCommands");
            } catch (NoSuchFieldException ignored) {
                cls = cls.getSuperclass();
            }
        }
        if (f == null) {
            getLogger().warning("Could not reflectively access knownCommands; cannot clean up duplicate command labels");
            return;
        }

        f.setAccessible(true);
        Object raw = f.get(map);
        if (!(raw instanceof java.util.Map)) return;
        java.util.Map<String, Command> known = (java.util.Map<String, Command>) raw;
        String pluginNamespace = getName().toLowerCase(Locale.ROOT);

        for (String label : Arrays.asList(labels)) {
            for (String key : Arrays.asList(label, pluginNamespace + ":" + label)) {
                Command existing = known.get(key);
                if (existing == null) continue;
                try {
                    existing.unregister(map);
                } catch (Throwable ignored) { }
                known.remove(key);
                debug("Unregistered existing command label: " + key);
            }
        }
    }

    private void registerPluginCommands() {
        ClaimCommand claimCommand = new ClaimCommand(this);
        boolean gp3dPresent = new codes.castled.gpexpansion.gp.GPBridge().isGP3D();
        if (gp3dPresent) {
            try {
                unregisterClaimlistCommands();
            } catch (Exception e) {
                getLogger().warning("Failed to unregister claimlist for takeover: " + e.getMessage());
            }
            codes.castled.gpexpansion.gp.ClaimCommandAddonImpl.register(this);
            debug("GP3D detected: GPExpansion takes claimslist/claimlist for enhanced display, intercepts /claim list");
        } else {
            try {
                unregisterExistingClaimCommands();
            } catch (Exception e) {
                getLogger().warning("Failed to proactively unregister existing /claim: " + e.getMessage());
            }
        }

        this.claimCommand = claimCommand;
        this.gp3dClaimMode = gp3dPresent;

        Command wrapper = new PaperCommandWrapper(
                this,
                "claim",
                "Unified GriefPrevention claim command",
                "/claim <sub>",
                java.util.Arrays.asList("claims"),
                claimCommand,
                claimCommand
        );
        Command adminClaimListWrapper = new PaperCommandWrapper(
                this,
                "adminclaimlist",
                "Show expanded admin claims list (with IDs and subclaims)",
                "/adminclaimlist",
                java.util.Arrays.asList("adminclaimslist"),
                claimCommand,
                claimCommand
        );
        Command claimsListWrapper = new PaperCommandWrapper(
                this,
                "claimslist",
                "Show your claims list (with IDs and names)",
                "/claimslist [player]",
                java.util.Arrays.asList("claimlist"),
                claimCommand,
                claimCommand
        );
        Command globalClaimWrapper = new PaperCommandWrapper(
                this,
                "globalclaim",
                "Toggle or set global listing for a claim",
                "/globalclaim [true|false] [claimId]",
                java.util.Arrays.asList("toggleglobal"),
                claimCommand,
                claimCommand
        );
        Command globalClaimListWrapper = new PaperCommandWrapper(
                this,
                "globalclaimlist",
                "Open the global claim list",
                "/globalclaimlist",
                java.util.Arrays.asList("globalclaimslist"),
                claimCommand,
                claimCommand
        );
        Command approveClaimWrapper = new PaperCommandWrapper(
                this,
                "approveclaim",
                "Approve a pending global claim listing",
                "/approveclaim <claimId>",
                java.util.Arrays.asList("aclaim"),
                claimCommand,
                claimCommand
        );
        Command cancelRentWrapper = new PaperCommandWrapper(
                this,
                "cancelrent",
                "Cancel your active rental",
                "/cancelrent [claimId]",
                Collections.emptyList(),
                claimCommand,
                claimCommand
        );

        CommandMap map = null;
        try {
            Object mapObj = getServer().getClass().getMethod("getCommandMap").invoke(getServer());
            if (mapObj instanceof CommandMap) {
                map = (CommandMap) mapObj;
            }
        } catch (ReflectiveOperationException e) {
            getLogger().severe("Failed to get CommandMap: " + e.getMessage());
        }

        if (map == null) {
            getLogger().severe("Could not obtain CommandMap to register commands");
            return;
        }

        try {
            unregisterExistingCommands(
                    "gpx",
                    "claiminfo",
                    "moveclaimsign",
                    "globalclaim",
                    "globalclaimlist",
                    "globalclaimslist",
                    "approveclaim",
                    "aclaim",
                    "cancelrent",
                    "claimfly",
                    "claimtp",
                    "setclaimspawn",
                    "resizeclaim",
                    "claimmap",
                    "claimbar",
                    "claimmarket",
                    "claimshop",
                    "gpxconfirm",
                    "mailbox",
                    "rentclaim",
                    "sellclaim",
                    "cancelsetup"
            );
        } catch (ReflectiveOperationException e) {
            getLogger().warning("Failed to clean up duplicate command labels: " + e.getMessage());
        }

        try {
            java.lang.reflect.Method reg = JavaPlugin.class.getMethod("registerCommand", Command.class);
            if (!gp3dPresent) reg.invoke(this, wrapper);
            reg.invoke(this, adminClaimListWrapper);
            reg.invoke(this, claimsListWrapper);
            reg.invoke(this, globalClaimWrapper);
            reg.invoke(this, globalClaimListWrapper);
            reg.invoke(this, approveClaimWrapper);
            reg.invoke(this, cancelRentWrapper);
        } catch (NoSuchMethodException missing) {
            if (!gp3dPresent) map.register("gpexpansion", wrapper);
            map.register("gpexpansion", adminClaimListWrapper);
            map.register("gpexpansion", claimsListWrapper);
            map.register("gpexpansion", globalClaimWrapper);
            map.register("gpexpansion", globalClaimListWrapper);
            map.register("gpexpansion", approveClaimWrapper);
            map.register("gpexpansion", cancelRentWrapper);
        } catch (ReflectiveOperationException e) {
            getLogger().severe("Failed to register core commands: " + e.getMessage());
        }

        codes.castled.gpexpansion.command.ConfirmCommand confirm = new codes.castled.gpexpansion.command.ConfirmCommand(this);
        Command confirmWrapper = new PaperCommandWrapper(
                this,
                "gpxconfirm",
                "Confirm GPExpansion actions",
                "/gpxconfirm [accept|cancel]",
                Collections.emptyList(),
                confirm,
                confirm
        );
        registerRuntimeCommand(map, confirmWrapper);

        GPXCommand gpxCommand = new GPXCommand(this);
        Command gpxWrapper = new PaperCommandWrapper(
                this,
                "gpx",
                "GPExpansion admin commands",
                "/gpx <subcommand>",
                Collections.emptyList(),
                gpxCommand,
                gpxCommand
        );
        registerRuntimeCommand(map, gpxWrapper);

        ClaimFlyCommand claimFlyCommand = new ClaimFlyCommand(this);
        Command claimFlyWrapper = new PaperCommandWrapper(
                this,
                "claimfly",
                "Toggle or manage claim flight time",
                "/claimfly [add|check|reset|take|set] [players] [time]",
                java.util.Collections.emptyList(),
                claimFlyCommand,
                claimFlyCommand
        );
        registerRuntimeCommand(map, claimFlyWrapper);

        setupWizardManager = new SetupWizardManager(this);

        SetupChatListener setupChatListener = new SetupChatListener(this, setupWizardManager);
        Bukkit.getPluginManager().registerEvents(setupChatListener, this);
        if (setupChatListener.registerPaperHook()) {
            debug("- Registered AsyncChatEvent hook for SetupChatListener");
        }
        debug("- Registered SetupChatListener for wizard commands");

        descriptionInputManager = new codes.castled.gpexpansion.gui.DescriptionInputManager(this);
        codes.castled.gpexpansion.gui.DescriptionChatListener descChatListener =
            new codes.castled.gpexpansion.gui.DescriptionChatListener(this, descriptionInputManager);
        Bukkit.getPluginManager().registerEvents(descChatListener, this);
        if (descChatListener.registerPaperHook()) {
            debug("- Registered AsyncChatEvent hook for DescriptionChatListener");
        }
        debug("- Registered DescriptionChatListener for claim descriptions");

        // Chat we capture for wizards/description input must not leak into Discord relay.
        new codes.castled.gpexpansion.listener.DiscordSRVChatCaptureBridge(this, player -> {
            java.util.UUID playerId = player.getUniqueId();
            return setupWizardManager.hasActiveSession(playerId) || descriptionInputManager.hasPending(playerId)
                || chatPromptManager.hasPending(playerId);
        }).register();

        MailboxCommand mailboxCommand = new MailboxCommand(this);
        mailboxCommand.setWizardManager(setupWizardManager);
        Command mailboxWrapper = new PaperCommandWrapper(
                this,
                "mailbox",
                "Mailbox management command",
                "/mailbox <subcommand>",
                Collections.emptyList(),
                mailboxCommand,
                mailboxCommand
        );
        registerRuntimeCommand(map, mailboxWrapper);

        RentClaimCommand rentClaimCommand = new RentClaimCommand(this, setupWizardManager);
        Command rentClaimWrapper = new PaperCommandWrapper(
                this,
                "rentclaim",
                "Start rental sign setup wizard",
                "/rentclaim [claimId]",
                Collections.emptyList(),
                rentClaimCommand,
                rentClaimCommand
        );
        registerRuntimeCommand(map, rentClaimWrapper);

        SellClaimCommand sellClaimCommand = new SellClaimCommand(this, setupWizardManager);
        Command sellClaimWrapper = new PaperCommandWrapper(
                this,
                "sellclaim",
                "Start sell sign setup wizard",
                "/sellclaim [claimId]",
                Collections.emptyList(),
                sellClaimCommand,
                sellClaimCommand
        );
        registerRuntimeCommand(map, sellClaimWrapper);

        ClaimInfoCommand claimInfoCommand = new ClaimInfoCommand(this);
        Command claimInfoWrapper = new PaperCommandWrapper(
                this,
                "claiminfo",
                "Show detailed claim information",
                "/claiminfo [claimId]",
                Collections.emptyList(),
                claimInfoCommand,
                claimInfoCommand
        );
        registerRuntimeCommand(map, claimInfoWrapper);

        Command moveClaimSignWrapper = new PaperCommandWrapper(
                this,
                "moveclaimsign",
                "Move a managed claim or mailbox sign",
                "/moveclaimsign [cancel]",
                Collections.emptyList(),
                signMoveManager,
                null
        );
        registerRuntimeCommand(map, moveClaimSignWrapper);

        CancelSetupCommand cancelSetupCommand = new CancelSetupCommand(setupWizardManager);
        Command cancelSetupWrapper = new PaperCommandWrapper(
                this,
                "cancelsetup",
                "Cancel setup wizard or auto-paste mode",
                "/cancelsetup",
                Collections.emptyList(),
                cancelSetupCommand,
                cancelSetupCommand
        );
        registerRuntimeCommand(map, cancelSetupWrapper);

        Command claimTpWrapper = new PaperCommandWrapper(
                this,
                "claimtp",
                "Teleport to a claim",
                "/claimtp <claimId> [player]",
                Collections.emptyList(),
                claimCommand,
                claimCommand
        );
        registerRuntimeCommand(map, claimTpWrapper);

        Command setClaimSpawnWrapper = new PaperCommandWrapper(
                this,
                "setclaimspawn",
                "Set the teleport spawn point for a claim",
                "/setclaimspawn",
                Collections.emptyList(),
                claimCommand,
                claimCommand
        );
        registerRuntimeCommand(map, setClaimSpawnWrapper);

        Command expandClaimWrapper = new PaperCommandWrapper(
                this,
                "resizeclaim",
                "Open the claim resize menu or forward a resize request",
                "/resizeclaim [blocks]",
                java.util.Collections.emptyList(),
                claimCommand,
                claimCommand
        );
        registerRuntimeCommand(map, expandClaimWrapper);

        Command claimMapWrapper = new PaperCommandWrapper(
                this,
                "claimmap",
                "Open the claim map editor for the claim you are standing in",
                "/claimmap",
                java.util.Collections.emptyList(),
                claimCommand,
                claimCommand
        );
        registerRuntimeCommand(map, claimMapWrapper);

        Command claimBarWrapper = new PaperCommandWrapper(
                this,
                "claimbar",
                "Choose which claims appear on your locator bar",
                "/claimbar [own|trusted|both|off]",
                java.util.Collections.emptyList(),
                claimCommand,
                claimCommand
        );
        registerRuntimeCommand(map, claimBarWrapper);

        Command claimMarketWrapper = new PaperCommandWrapper(
                this,
                "claimmarket",
                "Open the Claim Market GUI",
                "/claimmarket",
                java.util.Arrays.asList("claimshop"),
                claimCommand,
                claimCommand
        );
        registerRuntimeCommand(map, claimMarketWrapper);

        // /buyclaimblocks - opens the hopper confirmation GUI (migrated from GP3D).
        // Unregister any prior owner (GP3D itself or other plugins) first so our
        // handler wins the command dispatch.
        try {
            unregisterExistingCommands("buyclaimblocks");
        } catch (ReflectiveOperationException e) {
            getLogger().warning("Failed to clean up existing /buyclaimblocks registration: " + e.getMessage());
        }
        codes.castled.gpexpansion.command.BuyClaimBlocksCommand buyCommand =
                new codes.castled.gpexpansion.command.BuyClaimBlocksCommand(this);
        Command buyWrapper = new PaperCommandWrapper(
                this,
                "buyclaimblocks",
                "Purchase additional claim blocks (opens confirmation GUI)",
                "/buyclaimblocks <amount>",
                java.util.Collections.emptyList(),
                buyCommand,
                buyCommand
        );
        registerRuntimeCommand(map, buyWrapper);

        SignAutoPasteListener autoPasteListener = new SignAutoPasteListener(this, setupWizardManager);
        Bukkit.getPluginManager().registerEvents(autoPasteListener, this);
        debug("- Registered SignAutoPasteListener for auto-paste mode");
        syncCommandTree();
        debug("Registered /claim, /claimmap, /adminclaimlist, /gpx, /rentclaim, /sellclaim, /cancelsetup commands under GPExpansion");
    }

    private void syncCommandTree() {
        try {
            java.lang.reflect.Method sync = getServer().getClass().getMethod("syncCommands");
            sync.invoke(getServer());
        } catch (ReflectiveOperationException e) {
            getLogger().warning("Failed to sync command tree after dynamic registration: " + e.getMessage());
        }

        for (Player player : Bukkit.getOnlinePlayers()) {
            try {
                if (player != null) {
                    player.updateCommands();
                }
            } catch (Throwable ignored) { }
        }
    }

    private void registerRuntimeCommand(CommandMap map, Command command) {
        try {
            java.lang.reflect.Method reg = JavaPlugin.class.getMethod("registerCommand", Command.class);
            reg.invoke(this, command);
        } catch (NoSuchMethodException missing) {
            map.register("gpexpansion", command);
        } catch (ReflectiveOperationException e) {
            getLogger().warning("Falling back to CommandMap registration for /" + command.getName() + ": " + e.getMessage());
            map.register("gpexpansion", command);
        }
    }

    /** Starts a periodic task (every 1 second) that updates eviction countdowns for all online players, even when standing still. */
    @SuppressWarnings("all")
    private void startEvictionDisplayTick() {
        if (signDisplayListener == null) return;
        if (evictionDisplayTickTask != null) {
            evictionDisplayTickTask.cancel();
        }
        // Run every 20 ticks (1 second); for each player run sign update on their entity region (Folia-safe)
        evictionDisplayTickTask = SchedulerAdapter.runRepeatingGlobal(this, () -> {
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.isValid() && p.getWorld() != null) {
                    schedulerFacade.runAtEntity(p, () -> signDisplayListener.tickEvictionDisplays(p));
                }
            }
        }, 20L, 20L);
    }

    /** Unregister claimlist and adminclaimlist so our enhanced display takes over (used when sharing /claim with GP3D) */
    @SuppressWarnings("unchecked")
    private void unregisterClaimlistCommands() throws ReflectiveOperationException {
        Object mapObj = getServer().getClass().getMethod("getCommandMap").invoke(getServer());
        if (!(mapObj instanceof CommandMap)) return;
        CommandMap map = (CommandMap) mapObj;
        Class<?> cls = map.getClass();
        java.lang.reflect.Field f = null;
        while (cls != null && f == null) {
            try {
                f = cls.getDeclaredField("knownCommands");
            } catch (NoSuchFieldException ignored) {
                cls = cls.getSuperclass();
            }
        }
        if (f == null) return;
        f.setAccessible(true);
        Object raw = f.get(map);
        if (!(raw instanceof java.util.Map)) return;
        java.util.Map<String, Command> known = (java.util.Map<String, Command>) raw;
        for (String label : new String[]{
            "claimlist", "claimslist", "griefprevention:claimlist", "griefprevention:claimslist", "gpexpansion:claimlist", "gpexpansion:claimslist",
            "adminclaimlist", "adminclaimslist", "griefprevention:adminclaimlist", "griefprevention:adminclaimslist", "gpexpansion:adminclaimlist", "gpexpansion:adminclaimslist"
        }) {
            Command existing = known.get(label);
            if (existing != null) {
                try { existing.unregister(map); } catch (Throwable ignored) {}
                known.remove(label);
            }
        }
    }

    @Override
    public void onDisable() {
        if (gp3dClaimMode) {
            codes.castled.gpexpansion.gp.ClaimCommandAddonImpl.unregister();
        }
        if (reminderService != null) {
            reminderService.stop();
        }
        if (claimWaypointManager != null) {
            claimWaypointManager.shutdown();
        }
        if (evictionDisplayTickTask != null) {
            evictionDisplayTickTask.cancel();
            evictionDisplayTickTask = null;
        }
        if (claimDataStore != null) {
            claimDataStore.save();
        }
        if (claimFlagStore != null) {
            claimFlagStore.save();
        }
        if (marketManager != null) {
            marketManager.shutdown();
        }
        if (claimFlyManager != null) {
            claimFlyManager.save();
        }
        if (claimMapIntegrationsService != null) {
            claimMapIntegrationsService.stop();
            claimMapIntegrationsService = null;
        }
        getLogger().info(() -> "GPExpansion disabled");
    }

    public codes.castled.gpexpansion.storage.ClaimSnapshotStore getSnapshotStore() {
        return snapshotStore;
    }
    
    /**
     * Get the messages/lang manager.
     */
    public Messages getMessages() {
        return messages;
    }
    
    /**
     * Reload config and language files.
     */
    public void reloadAll() {
        reloadConfig();
        messages.loadLanguageFile();
        
        // Reload config (read-only; missing keys are only injected on startup/migration)
        configManager.reload();
        
        // Reload consolidated claim data store
        claimDataStore.reload();
        
        // Reload GUI configurations
        guiManager.reload();

        // Reload flag settings (values are saved on every change, so the file is current)
        if (claimFlagManager != null) {
            claimFlagManager.reloadSettings();
        }
        if (marketManager != null) {
            marketManager.reload();
        }
        
        // Re-apply debug setting
        GPBridge.setDebug(configManager.isDebugEnabled());
        
        // Reload tax settings
        taxManager.loadTaxSettings();
        
        // Reload permission manager (updates gpx.player children)
        if (permissionManager != null) {
            permissionManager.reload();
        }

        // Reload sign limit config and clear cached limits
        if (signLimitManager != null) {
            signLimitManager.reloadConfig();
        }

        // Delivery and enable/disable changes must update existing clients immediately.
        if (claimWaypointManager != null) {
            claimWaypointManager.rebuildAll();
        }

        // Restart map integrations so config toggles (and enable/disable) take effect.
        if (claimMapIntegrationsService != null) {
            claimMapIntegrationsService.stop();
            claimMapIntegrationsService = null;
        }
        if (configManager.isDynmapIntegrationEnabled()
                || configManager.isBlueMapIntegrationEnabled()) {
            claimMapIntegrationsService = new codes.castled.gpexpansion.integration.map.ClaimMapIntegrationsService(this);
            claimMapIntegrationsService.start();
        }
        codes.castled.gpexpansion.sign.ExternalSignConflicts.logActiveConflicts(this);
    }

    public codes.castled.gpexpansion.permission.PermissionManager getPermissionManager() {
        return permissionManager;
    }

    /**
     * Get the consolidated claim data store
     */
    public codes.castled.gpexpansion.storage.ClaimDataStore getClaimDataStore() {
        return claimDataStore;
    }

    public SignMoveManager getSignMoveManager() {
        return signMoveManager;
    }

    /** Claim command handler (for CommandInterceptListener when sharing with GP3D) */
    public ClaimCommand getClaimCommand() {
        return claimCommand;
    }

    /** True when GP3D is present and we share /claim - only intercept our subcommands */
    public boolean isGp3dClaimMode() {
        return gp3dClaimMode;
    }
    
    public codes.castled.gpexpansion.flags.ClaimFlagStore getClaimFlagStore() {
        return claimFlagStore;
    }

    public codes.castled.gpexpansion.flags.ClaimFlagManager getClaimFlagManager() {
        return claimFlagManager;
    }

    public codes.castled.gpexpansion.gui.ChatPromptManager getChatPromptManager() {
        return chatPromptManager;
    }

    public codes.castled.gpexpansion.transfer.ClaimTransferService getClaimTransferService() {
        return claimTransferService;
    }

    public codes.castled.gpexpansion.market.MarketManager getMarketManager() {
        return marketManager;
    }

    public codes.castled.gpexpansion.gui.GUIManager getGUIManager() {
        return guiManager;
    }

    public codes.castled.gpexpansion.gui.DescriptionInputManager getDescriptionInputManager() {
        return descriptionInputManager;
    }
    
    public SignLimitManager getSignLimitManager() {
        return signLimitManager;
    }

    public codes.castled.gpexpansion.waypoint.ClaimWaypointManager getClaimWaypointManager() {
        return claimWaypointManager;
    }

    /** Null when claim waypoints are CrowBar-only or disabled, since no pack is needed then. */
    public codes.castled.gpexpansion.pack.ClaimWaypointPackService getClaimWaypointPackService() {
        return claimWaypointPackService;
    }

    public ClaimFlyManager getClaimFlyManager() {
        return claimFlyManager;
    }

    public codes.castled.gpexpansion.listener.ClaimFlyListener getClaimFlyListener() {
        return claimFlyListener;
    }

    public codes.castled.gpexpansion.reminder.RentalReminderService getReminderService() {
        return reminderService;
    }

    public codes.castled.gpexpansion.confirm.ConfirmationService getConfirmationService() {
        return confirmationService;
    }

    public MailboxListener getMailboxListener() {
        return mailboxListener;
    }

    public codes.castled.gpexpansion.util.Config getConfigManager() {
        return configManager;
    }

    public void debug(String message) {
        if (configManager != null && configManager.isDebugEnabled()) {
            getLogger().info(message);
        }
    }

    public void debug(Supplier<String> message) {
        if (configManager != null && configManager.isDebugEnabled()) {
            getLogger().info(message);
        }
    }
    
    // New manager getters
    
    public codes.castled.gpexpansion.economy.EconomyManager getEconomyManager() {
        return economyManager;
    }
    
    public codes.castled.gpexpansion.economy.TaxManager getTaxManager() {
        return taxManager;
    }
    
    public codes.castled.gpexpansion.sign.RentalSignManager getRentalSignManager() {
        return rentalSignManager;
    }
    
    public codes.castled.gpexpansion.scheduler.SchedulerFacade getSchedulerFacade() {
        return schedulerFacade;
    }
    
    public codes.castled.gpexpansion.permission.PermissionService getPermissionService() {
        return permissionService;
    }

    public static GPExpansionPlugin getInstance() {
        return instance;
    }

    public codes.castled.gpexpansion.api.ClaimMetadataService getMetadataService() {
        return metadataService;
    }
}
