package codes.castled.gpexpansion.command;

import codes.castled.gpexpansion.gp.GPBridge;
import codes.castled.gpexpansion.storage.ClaimSnapshotStore;
import org.bukkit.entity.Player;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/** One command or completion request. Never cache claim ownership between requests. */
record SnapshotAccess(GPBridge gp, ClaimSnapshotStore store, Player player) {
    private boolean owns(Object claim, UUID id) {
        return gp.isOwner(claim, id) || gp.getParentClaim(claim).filter(parent -> gp.isOwner(parent, id)).isPresent();
    }

    boolean canManage(Object claim) {
        return player.hasPermission(ClaimSnapshotStore.getPermission())
                && (player.hasPermission("griefprevention.admin") || owns(claim, player.getUniqueId()));
    }

    List<String> visibleClaimIds() {
        if (store == null || !player.hasPermission(ClaimSnapshotStore.getPermission())) return List.of();
        List<String> saved = store.listClaimIdsWithSnapshots();
        if (saved.isEmpty() || player.hasPermission("griefprevention.admin")) return saved;

        // One walk over live claims, including subdivisions. Orphaned snapshots stay admin-only.
        UUID id = player.getUniqueId();
        Set<String> owned = new HashSet<>();
        for (Object claim : gp.getAllClaimsIncludingChildren()) {
            if (owns(claim, id)) gp.getClaimId(claim).ifPresent(owned::add);
        }
        return saved.stream().filter(owned::contains).toList();
    }

    boolean remove(String snapshotId) {
        for (String claimId : visibleClaimIds()) {
            if (store.listSnapshots(claimId).stream().noneMatch(entry -> snapshotId.equals(entry.id))) continue;
            // Ownership may change while reading the indexes. Delete only from the matched claim.
            if (!player.hasPermission(ClaimSnapshotStore.getPermission())) return false;
            if (!player.hasPermission("griefprevention.admin")
                    && gp.findClaimById(claimId).filter(this::canManage).isEmpty()) return false;
            return store.removeSnapshot(claimId, snapshotId);
        }
        return false;
    }

    List<String> completions(String prefix) {
        String partial = prefix.toLowerCase(Locale.ROOT);
        return visibleClaimIds().stream()
                .flatMap(id -> store.listSnapshots(id).stream())
                .map(entry -> entry.id)
                .filter(id -> id != null && !id.isEmpty() && id.toLowerCase(Locale.ROOT).startsWith(partial))
                .distinct().sorted(String.CASE_INSENSITIVE_ORDER).limit(100).toList();
    }
}
