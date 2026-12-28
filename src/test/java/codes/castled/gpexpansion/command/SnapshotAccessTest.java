package codes.castled.gpexpansion.command;

import codes.castled.gpexpansion.gp.GPBridge;
import codes.castled.gpexpansion.storage.ClaimSnapshotStore;
import codes.castled.gpexpansion.storage.ClaimSnapshotStore.SnapshotEntry;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SnapshotAccessTest {
    private final GPBridge gp = mock(GPBridge.class);
    private final ClaimSnapshotStore store = mock(ClaimSnapshotStore.class);
    private final Player player = mock(Player.class);
    private final UUID id = UUID.randomUUID();
    private final Object owned = new Object();
    private final Object child = new Object();
    private final Object other = new Object();
    private final SnapshotAccess access = new SnapshotAccess(gp, store, player);

    @BeforeEach
    void setup() {
        when(player.getUniqueId()).thenReturn(id);
        when(player.hasPermission(ClaimSnapshotStore.getPermission())).thenReturn(true);
        when(gp.getAllClaimsIncludingChildren()).thenReturn(List.of(owned, child, other));
        when(gp.getParentClaim(child)).thenReturn(Optional.of(owned));
        when(gp.isOwner(owned, id)).thenReturn(true);
        when(store.listClaimIdsWithSnapshots()).thenReturn(List.of("1", "2", "3", "4"));
        claim(owned, "1", "Mine");
        claim(child, "2", "Room");
        claim(other, "3", "Theirs");
        when(store.listSnapshots("4")).thenReturn(List.of(new SnapshotEntry("Orphan", 0)));
        when(store.removeSnapshot("4", "Orphan")).thenReturn(true);
    }

    private void claim(Object claim, String cid, String snapshot) {
        when(gp.getClaimId(claim)).thenReturn(Optional.of(cid));
        when(gp.findClaimById(cid)).thenReturn(Optional.of(claim));
        when(store.listSnapshots(cid)).thenReturn(List.of(new SnapshotEntry(snapshot, 0)));
        when(store.removeSnapshot(cid, snapshot)).thenReturn(true);
    }

    @Test
    void onlyOwnedClaimsAndTheirSubdivisionsAreVisible() {
        assertTrue(access.canManage(owned));
        assertTrue(access.canManage(child));
        assertFalse(access.canManage(other));
        assertEquals(List.of("1", "2"), access.visibleClaimIds());
        assertEquals(List.of("Mine", "Room"), access.completions(""));
        assertEquals(List.of("Room"), access.completions("rO"));
        assertFalse(access.remove("Theirs"));
        assertFalse(access.remove("Orphan"));
        assertFalse(access.remove("Missing"));
        verify(store, never()).listSnapshots("3");
        verify(store, never()).listSnapshots("4");
        verify(store, never()).removeSnapshot(anyString(), anyString());
        assertTrue(access.remove("Room"));
        verify(store).removeSnapshot("2", "Room");
        verify(store, never()).removeSnapshotById(anyString());
    }

    @Test
    void transferDuringIndexReadCancelsRemoval() {
        when(store.listSnapshots("1")).thenAnswer(invocation -> {
            when(gp.isOwner(owned, id)).thenReturn(false);
            return List.of(new SnapshotEntry("Mine", 0));
        });
        assertFalse(access.remove("Mine"));
        verify(store, never()).removeSnapshot(anyString(), anyString());
        assertTrue(access.visibleClaimIds().isEmpty());
    }

    @Test
    void administratorsCanAlsoCleanUpOrphans() {
        when(player.hasPermission("griefprevention.admin")).thenReturn(true);
        assertTrue(access.canManage(other));
        assertEquals(List.of("Mine", "Orphan", "Room", "Theirs"), access.completions(""));
        assertTrue(access.remove("Theirs"));
        assertTrue(access.remove("Orphan"));
        verify(store).removeSnapshot("4", "Orphan");
    }

    @Test
    void snapshotPermissionIsStillRequiredForAdmins() {
        when(player.hasPermission("griefprevention.admin")).thenReturn(true);
        when(player.hasPermission(ClaimSnapshotStore.getPermission())).thenReturn(false);
        assertFalse(access.canManage(owned));
        assertTrue(access.completions("").isEmpty());
        assertFalse(access.remove("Mine"));
        verify(store, never()).listClaimIdsWithSnapshots();
    }
}
