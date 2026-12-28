package codes.castled.gpexpansion.gp;

import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import codes.castled.gpexpansion.GPExpansionPlugin;
import codes.castled.gpexpansion.command.ClaimCommand;
import codes.castled.gpexpansion.waypoint.WaypointBarMode;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * GP3D ClaimCommandAddon implementation. Registers with GP3D's addon registry when present,
 * adding our tab completions (e.g. [claimId] for abandon, list, transfer) to /claim subcommands.
 */
public class ClaimCommandAddonImpl {

    // One published binding. An old registry snapshot must never call a replacement plugin.
    private record Registration(GPExpansionPlugin plugin, Object proxy, Method unregister) {}
    private static volatile Registration registration;

    public static synchronized void register(GPExpansionPlugin plugin) {
        if (registration != null) {
            if (registration.plugin() == plugin) return;
            unregister();
        }
        try {
            Class<?> addonClass = Class.forName("com.griefprevention.api.ClaimCommandAddon");
            if (!addonClass.isInterface()) return;
            Class<?> registryClass = Class.forName("com.griefprevention.api.ClaimCommandAddonRegistry");
            Method unregister = registryClass.getMethod("unregister", addonClass);
            Object proxy = Proxy.newProxyInstance(addonClass.getClassLoader(), new Class<?>[]{addonClass},
                    ClaimCommandAddonImpl::invoke);
            registryClass.getMethod("register", addonClass).invoke(null, proxy);
            registration = new Registration(plugin, proxy, unregister);
            plugin.debug("Registered GP3D ClaimCommandAddon for enhanced tab completion and snapshot execution");
        } catch (ReflectiveOperationException | LinkageError | SecurityException ignored) {
            // The addon API is optional on vanilla GP and older GP3D versions.
        }
    }

    public static synchronized void unregister() {
        Registration old = registration;
        if (old == null) return;
        registration = null;
        try {
            old.unregister().invoke(null, old.proxy());
        } catch (ReflectiveOperationException | LinkageError | SecurityException ignored) {
            // The host may already be disabled. The old proxy is inert either way.
        }
    }

    private static Object invoke(Object proxy, Method method, Object[] args) {
        String name = method.getName();
        // Older GP3D registries call equals during both duplicate checks and removal.
        if (method.getDeclaringClass() == Object.class) {
            return switch (name) {
                case "equals" -> proxy == args[0];
                case "hashCode" -> System.identityHashCode(proxy);
                case "toString" -> "GPExpansion ClaimCommandAddon";
                default -> null;
            };
        }

        Registration current = registration;
        if (current != null && current.proxy() == proxy) {
            if ("getTabCompletions".equals(name)) {
                return getTabCompletions(current.plugin(), (CommandSender) args[0], (String) args[1],
                        (String) args[2], (String[]) args[3]);
            }
            if ("getSubcommandCompletions".equals(name)) {
                return getSubcommandCompletions((CommandSender) args[0], (String) args[1]);
            }
            if ("handleSubcommand".equals(name) && args != null && args.length == 1 && args[0] != null) {
                return handleContext(current.plugin(), args[0]);
            }
            // Preserve the older positional callback convention.
            String lower = name.toLowerCase(Locale.ROOT);
            if (args != null && args.length >= 4 && (lower.contains("execute") || lower.contains("handle"))
                    && args[0] instanceof CommandSender sender && args[1] instanceof String root
                    && args[2] instanceof String sub && isSnapshot(root, sub)
                    && (args[3] == null || args[3] instanceof String[])) {
                return handleSnapshot(current.plugin(), sender, (String[]) args[3]);
            }
            if (args != null && args.length >= 2 && lower.contains("handles")) {
                return args[0] instanceof String root && args[1] instanceof String sub && isSnapshot(root, sub);
            }
        }

        Class<?> type = method.getReturnType();
        if (type == boolean.class || type == Boolean.class) return false;
        if (type == List.class) return Collections.emptyList();
        return null;
    }

    private static boolean handleContext(GPExpansionPlugin plugin, Object context) {
        // Vanilla GP and older GP3D versions may lack ClaimCommandContext.
        Class<?> type = context.getClass();
        CommandSender sender;
        String[] tail;
        try {
            String root = (String) type.getMethod("getRootCommand").invoke(context);
            String sub = (String) type.getMethod("getSubcommand").invoke(context);
            if (!isSnapshot(root, sub)) return false;
            sender = (CommandSender) type.getMethod("getSender").invoke(context);
            tail = (String[]) type.getMethod("getArgs").invoke(context);
        } catch (ReflectiveOperationException | ClassCastException ignored) {
            return false;
        }
        return sender != null && handleSnapshot(plugin, sender, tail);
    }

    private static boolean isSnapshot(String root, String sub) {
        return "claim".equalsIgnoreCase(root) && "snapshot".equalsIgnoreCase(sub);
    }

    private static boolean handleSnapshot(GPExpansionPlugin plugin, CommandSender sender, String[] tail) {
        ClaimCommand cmd = plugin.getClaimCommand();
        if (cmd == null) return false;
        String[] fullArgs = new String[1 + (tail == null ? 0 : tail.length)];
        fullArgs[0] = "snapshot";
        if (tail != null) System.arraycopy(tail, 0, fullArgs, 1, tail.length);
        cmd.run(sender, "claim", "claim", fullArgs);
        return true;
    }

    /**
     * Tab completions for positions after the subcommand. GP3D must call this with
     * {@code args} = arguments after the subcommand only (e.g. for "/claim snapshot list "
     * use subcommand="snapshot", args=["list", ""]) so that sub-args for subcommands are addon-able.
     * If GP3D sometimes passes the subcommand as args[0], we normalize so logic uses only args after the subcommand.
     */
    private static List<String> getTabCompletions(GPExpansionPlugin plugin, CommandSender sender,
                                                   String rootCommand, String subcommand, String[] args) {
        if (!"claim".equalsIgnoreCase(rootCommand)) return Collections.emptyList();
        if (!(sender instanceof Player)) return Collections.emptyList();

        String sub = subcommand.toLowerCase(Locale.ROOT);
        // Normalize: if args starts with the subcommand (some GP3D pass full tail), use only what's after it
        if (args != null && args.length >= 1 && sub.equalsIgnoreCase(args[0])) {
            args = args.length == 1 ? new String[0] : Arrays.copyOfRange(args, 1, args.length);
        }
        List<String> out = new ArrayList<>();

        // Add [claimId] for subcommands that support claim ID as argument
        switch (sub) {
            case "info":
                if (args != null && args.length == 1) out.add("[claimId]");
                break;
            case "bar":
                if (sender.hasPermission("griefprevention.claim.bar") && args != null && args.length <= 1) {
                    String prefix = (args.length == 1 && args[0] != null) ? args[0].toLowerCase(Locale.ROOT) : "";
                    for (String mode : WaypointBarMode.ARGUMENTS) {
                        if (mode.toLowerCase(Locale.ROOT).startsWith(prefix)) {
                            out.add(mode);
                        }
                    }
                }
                break;
            case "movesign":
                if (args != null && args.length == 1 && "cancel".startsWith(args[0].toLowerCase(Locale.ROOT))) {
                    out.add("cancel");
                }
                break;
            case "abandon":
                if (args != null && args.length == 1) out.add("[claimId]");
                break;
            case "trust":
                if (args != null && args.length == 1) {
                    out.add("[claimId]");
                    out.add("build");
                    out.add("access");
                    out.add("containers");
                    out.add("manage");
                }
                if (args != null && args.length == 2) {
                    String second = args[1] == null ? "" : args[1].toLowerCase(Locale.ROOT);
                    if ("build".startsWith(second)) out.add("build");
                    if ("access".startsWith(second)) out.add("access");
                    if ("containers".startsWith(second)) out.add("containers");
                    if ("manage".startsWith(second)) out.add("manage");
                    if ("[claimid]".startsWith(second)) out.add("[claimId]");
                }
                if (args != null && args.length == 3) out.add("[claimId]");
                break;
            case "untrust":
            case "containertrust":
            case "accesstrust":
            case "permissiontrust":
                if (args != null && args.length == 2) out.add("[claimId]");
                break;
            case "evict":
                if (args != null && args.length <= 1) {
                    String prefix = (args.length == 1) ? args[0].toLowerCase(Locale.ROOT) : "";
                    for (String s : Arrays.asList("cancel", "status", "mailbox", "[claimId]", "[player]")) {
                        if (s.toLowerCase(Locale.ROOT).startsWith(prefix)) out.add(s);
                    }
                } else if (args != null && args.length == 2 && "mailbox".equalsIgnoreCase(args[0])) {
                    out.add("<mailboxId>");
                }
                break;
            case "removelisting":
                if (args != null && args.length <= 1) {
                    out.add("<claimId>");
                }
                break;
            case "market":
            case "shop":
            case "listed":
                break;
            case "cancelrent":
                if (sender.hasPermission("griefprevention.claim.cancelrent")
                        && (sender.hasPermission("griefprevention.claim.cancelrent.anywhere")
                        || sender.hasPermission("griefprevention.claim.cancelrent.other"))
                        && args != null && args.length == 1) {
                    out.add("[claimId]");
                }
                break;
            case "globallist":
            case "gui":
            case "menu":
                break;
            case "tp":
            case "teleport":
                if (args != null && args.length == 1) {
                    // Could add claim IDs from player's claims
                    out.add("<claimId>");
                }
                break;
            case "global":
                if (args != null && args.length == 2) out.add("[claimId]");
                break;
            case "resize":
                if (args != null && args.length == 1) out.add("<blocks>");
                break;
            case "flags":
                if (sender.hasPermission("griefprevention.claim.gui.flags")) {
                    if (args != null && args.length == 1) out.add("[claimId]");
                }
                break;
            case "options":
                if (sender.hasPermission("griefprevention.claim.gui.options")) {
                    if (args != null && args.length == 1) out.add("[claimId]");
                }
                break;
            case "restrictsubclaim":
            case "explosions":
            case "icon":
                if (args != null && args.length == 1) out.add("[claimId]");
                break;
            case "name":
            case "desc":
            case "description":
                if (args != null && args.length == 1) out.add("<value>");
                if (args != null && args.length == 2) out.add("[claimId]");
                break;
            case "ban":
            case "unban":
            case "banlist":
                if ("ban".equals(sub) || "unban".equals(sub)) {
                    if (args != null && args.length == 2) out.add("<player>");
                    if (args != null && args.length == 3) out.add("[claimId]");
                } else {
                    if (args != null && args.length == 1) out.add("[claimId]");
                }
                break;
            case "transfer":
                if (args != null && args.length == 1) out.add("<player>");
                if (args != null && args.length == 2) out.add("[claimId]");
                break;
            case "snapshot":
                if (!sender.hasPermission(codes.castled.gpexpansion.storage.ClaimSnapshotStore.getPermission()))
                    break;
                // args = arguments after "snapshot". Don't show list/remove/create again when user already typed one.
                String firstSubArg = (args != null && args.length >= 1 && args[0] != null) ? args[0].trim().toLowerCase(Locale.ROOT) : "";
                boolean alreadyHasAction = "list".equals(firstSubArg) || "remove".equals(firstSubArg) || "create".equals(firstSubArg);
                boolean completingFirstSubArg = args == null || args.length == 0 || (args.length >= 1 && !alreadyHasAction);
                if (completingFirstSubArg) {
                    String prefix = (args != null && args.length >= 1 && args[0] != null) ? args[0].toLowerCase(Locale.ROOT) : "";
                    for (String action : Arrays.asList("list", "remove", "create")) {
                        if (action.toLowerCase(Locale.ROOT).startsWith(prefix)) out.add(action);
                    }
                }
                if (args != null && args.length >= 1 && "list".equals(firstSubArg)) {
                    String prefix2 = (args.length >= 2 && args[1] != null ? args[1] : "").toLowerCase(Locale.ROOT);
                    if ("all".startsWith(prefix2)) out.add("all");
                    if ("[claimid]".startsWith(prefix2)) out.add("[claimId]");
                }
                if (args != null && args.length >= 1 && "remove".equals(firstSubArg)) {
                    String prefix2 = (args.length >= 2 && args[1] != null ? args[1] : "").toLowerCase(Locale.ROOT);
                    if (plugin.getSnapshotStore() != null) {
                        java.util.List<String> allIds = new java.util.ArrayList<>();
                        for (String cid : plugin.getSnapshotStore().listClaimIdsWithSnapshots()) {
                            for (codes.castled.gpexpansion.storage.ClaimSnapshotStore.SnapshotEntry e : plugin.getSnapshotStore().listSnapshots(cid)) {
                                if (e.id != null && !e.id.isEmpty() && e.id.toLowerCase(Locale.ROOT).startsWith(prefix2))
                                    allIds.add(e.id);
                            }
                        }
                        for (String id : allIds.stream().distinct().sorted(String.CASE_INSENSITIVE_ORDER).limit(100).collect(java.util.stream.Collectors.toList()))
                            out.add(id);
                    }
                    if (out.isEmpty()) out.add("<snapshotId>");
                }
                if ("create".equals(firstSubArg) && args.length <= 2)
                    out.add("[claimId]");
                break;
            default:
                break;
        }
        return out;
    }

    private static List<String> getSubcommandCompletions(CommandSender sender, String rootCommand) {
        if (!"claim".equalsIgnoreCase(rootCommand)) return Collections.emptyList();

        List<String> out = new ArrayList<>();
        if (sender.hasPermission("griefprevention.claims")) {
            out.add("gui");
            out.add("menu");
            out.add("name");
            out.add("desc");
            out.add("icon");
        }
        if (sender.hasPermission("griefprevention.claiminfo")) {
            out.add("info");
        }
        if (sender.hasPermission("griefprevention.claim.bar")) {
            out.add("bar");
        }
        if (sender.hasPermission("griefprevention.sign.move.rent")
                || sender.hasPermission("griefprevention.sign.move.sell")
                || sender.hasPermission("griefprevention.sign.move.mailbox")
                || sender.hasPermission("griefprevention.sign.move.global")
                || sender.hasPermission("griefprevention.sign.move.self-mailbox")) {
            out.add("movesign");
        }
        if (sender.hasPermission("griefprevention.claim.gui.return")) {
            out.add("!");
        }
        if (sender.hasPermission("griefprevention.claim.gui.flags")) {
            out.add("flags");
        }
        if (sender.hasPermission("griefprevention.claim.gui.options")) {
            out.add("options");
            out.add("resize");
        }
        if (sender.hasPermission("griefprevention.adminclaimslist")) {
            out.add("adminlist");
        }
        if (sender.hasPermission("griefprevention.transferclaim")) {
            out.add("transfer");
        }
        if (sender.hasPermission("griefprevention.claim.ban")) {
            out.add("ban");
            out.add("unban");
            out.add("banlist");
        }
        if (sender.hasPermission("griefprevention.evict")) {
            out.add("evict");
        }
        if (sender.hasPermission("griefprevention.claim.cancelrent")) {
            out.add("cancelrent");
        }
        if (sender.hasPermission("griefprevention.claim.toggleglobal")) {
            out.add("global");
        }
        if (sender.hasPermission("griefprevention.claim.gui.globallist")) {
            out.add("globallist");
        }
        if (sender.hasPermission(codes.castled.gpexpansion.market.MarketManager.PERM_MARKET)) {
            out.add("market");
            out.add("shop");
        }
        if (sender.hasPermission(codes.castled.gpexpansion.market.MarketManager.PERM_LISTED)) {
            out.add("listed");
            out.add("removelisting");
        }
        if (sender.hasPermission("griefprevention.claim.teleport")) {
            out.add("tp");
            out.add("teleport");
        }
        if (sender.hasPermission("griefprevention.claim.setspawn")) {
            out.add("setspawn");
        }
        if (sender.hasPermission(codes.castled.gpexpansion.storage.ClaimSnapshotStore.getPermission())) {
            out.add("snapshot");
        }
        return out;
    }
}
