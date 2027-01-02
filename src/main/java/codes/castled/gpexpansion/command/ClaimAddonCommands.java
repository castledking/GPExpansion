package codes.castled.gpexpansion.command;

import codes.castled.gpexpansion.GPExpansionPlugin;
import codes.castled.gpexpansion.market.MarketManager;
import codes.castled.gpexpansion.storage.ClaimSnapshotStore;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** GPExpansion-owned commands shared by standalone completion and GP3D's addon callbacks. */
public final class ClaimAddonCommands {
    private ClaimAddonCommands() {}

    private record Entry(String usage, String description, String permission, String... aliases) {
        String name() {
            int end = usage.indexOf(' ');
            return end < 0 ? usage : usage.substring(0, end);
        }
    }

    private static final List<Entry> COMMANDS = List.of(
            new Entry("gui", "Open the claim menu.", "griefprevention.claims", "menu"),
            new Entry("!", "Return to the last claim menu.", "griefprevention.claim.gui.return"),
            new Entry("info [claimId]", "View claim details.", "griefprevention.claiminfo"),
            new Entry("name <name>", "Rename a claim.", "griefprevention.claim.name"),
            new Entry("color <color|#hex|reset>", "Set the waypoint and map color.", "griefprevention.claim.color"),
            new Entry("desc <description>", "Set the claim description.", "griefprevention.claim.description"),
            new Entry("icon", "Use the held item as the claim icon.", "griefprevention.claim.icon"),
            new Entry("bar [own|trusted|both|off]", "Choose which claims appear on the locator bar.", "griefprevention.claim.bar"),
            new Entry("map", "Open the claim map editor.", "griefprevention.claims"),
            new Entry("fly", "Toggle claim flight.", "griefprevention.claimfly.use"),
            new Entry("movesign [cancel]", "Move a claim sign.", null),
            new Entry("flags [claimId]", "Open claim flags.", "griefprevention.claim.gui.flags"),
            new Entry("options [claimId]", "Open claim options.", "griefprevention.claim.gui.options"),
            new Entry("resize [blocks]", "Resize your claim.", "griefprevention.claims"),
            new Entry("adminlist", "List admin claims.", "griefprevention.adminclaimslist"),
            new Entry("ban <player|public> [claimId]", "Ban a player from a claim.", "griefprevention.claim.ban"),
            new Entry("unban <player|public> [claimId]", "Remove a claim ban.", "griefprevention.claim.unban"),
            new Entry("banlist [claimId]", "List claim bans.", "griefprevention.claim.banlist"),
            new Entry("evict [claimId]", "Start an eviction notice.", "griefprevention.evict"),
            new Entry("cancelrent [claimId]", "Cancel your rental.", "griefprevention.claim.cancelrent"),
            new Entry("collectrent", "Collect pending rent.", null),
            new Entry("global [true|false] [claimId]", "Change the claim's public listing.", "griefprevention.claim.toggleglobal"),
            new Entry("globallist", "Browse public claims.", "griefprevention.claim.gui.globallist"),
            new Entry("market [search]", "Browse claims on the market.", MarketManager.PERM_MARKET, "shop"),
            new Entry("listed [claimId]", "View your listings.", MarketManager.PERM_LISTED),
            new Entry("removelisting <listingKey|claimId>", "Remove a sale listing.", null),
            new Entry("tp <claimId>", "Teleport to a claim.", "griefprevention.claim.teleport", "teleport"),
            new Entry("setspawn [claimId]", "Set a claim's teleport destination.", "griefprevention.claim.setspawn"),
            new Entry("snapshot <list|create|remove>", "Manage claim snapshots.", ClaimSnapshotStore.getPermission())
    );

    private static final Set<String> NAMES;

    static {
        Set<String> names = new HashSet<>();
        for (Entry entry : COMMANDS) {
            names.add(entry.name());
            names.addAll(List.of(entry.aliases()));
        }
        NAMES = Set.copyOf(names);
    }

    public static Set<String> names() {
        return NAMES;
    }

    public static List<String> names(GPExpansionPlugin plugin, CommandSender sender) {
        List<String> names = new ArrayList<>();
        for (Entry entry : COMMANDS) {
            if (!visible(entry, plugin, sender)) continue;
            names.add(entry.name());
            names.addAll(List.of(entry.aliases()));
        }
        return names;
    }

    public static Map<String, String> help(GPExpansionPlugin plugin, CommandSender sender) {
        Map<String, String> rows = new LinkedHashMap<>();
        for (Entry entry : COMMANDS) {
            if (!visible(entry, plugin, sender)) continue;
            String usage = entry.usage();
            if (entry.name().equals("color") && sender.hasPermission("griefprevention.claim.color.other")) {
                usage += " [claimId]";
            }
            rows.put(usage, plugin.getMessages().getRaw("commands.claim-help." + entry.name(), entry.description()));
        }
        return rows;
    }

    private static boolean visible(Entry entry, GPExpansionPlugin plugin, CommandSender sender) {
        if (entry.permission() != null && !sender.hasPermission(entry.permission())) return false;
        if (!(sender instanceof Player)) return entry.name().equals("snapshot") || entry.name().equals("adminlist");
        return switch (entry.name()) {
            case "gui", "!", "map", "flags", "options", "listed" -> guiEnabled(plugin);
            case "fly" -> plugin.getConfigManager().isClaimFlightEnabled();
            case "global" -> plugin.getConfigManager().isGlobalClaimsEnabled();
            case "globallist" -> guiEnabled(plugin) && plugin.getConfigManager().isGlobalClaimsEnabled();
            case "market" -> guiEnabled(plugin) && plugin.getConfigManager().isMarketEnabled();
            case "removelisting" -> sender.hasPermission(MarketManager.PERM_EDIT)
                    || sender.hasPermission(MarketManager.PERM_ADMIN)
                    || sender.hasPermission("griefprevention.admin")
                    || sender.hasPermission("griefprevention.sign.admin");
            case "movesign" -> sender.hasPermission("griefprevention.sign.move.rent")
                    || sender.hasPermission("griefprevention.sign.move.sell")
                    || sender.hasPermission("griefprevention.sign.move.mailbox")
                    || sender.hasPermission("griefprevention.sign.move.global")
                    || sender.hasPermission("griefprevention.sign.move.self-mailbox");
            default -> true;
        };
    }

    private static boolean guiEnabled(GPExpansionPlugin plugin) {
        return plugin.getGUIManager() != null && plugin.getGUIManager().isGUIEnabled();
    }
}
