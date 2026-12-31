package codes.castled.gpexpansion.util;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Behavior-preservation checks for the Folia region-ownership guards: with no Folia
 * server present the guards are inert and the safe-location search behaves as before.
 */
class SafeTeleportUtilTest {

    private World world;

    @BeforeEach
    void flatStoneFloor() {
        world = mock(World.class);
        when(world.getMinHeight()).thenReturn(-64);
        when(world.getMaxHeight()).thenReturn(320);
        when(world.getLogicalHeight()).thenReturn(320);
        when(world.getHighestBlockYAt(anyInt(), anyInt())).thenReturn(63);
        when(world.getBlockAt(anyInt(), anyInt(), anyInt())).thenAnswer(invocation -> {
            int y = invocation.getArgument(1);
            Block block = mock(Block.class);
            when(block.getType()).thenReturn(y <= 63 ? Material.STONE : Material.AIR);
            return block;
        });
    }

    @Test
    void safeDestinationLandsOnFloor() {
        Location destination = SafeTeleportUtil.getSafeDestination(new Location(world, 10, 64, -5));
        assertNotNull(destination);
        assertEquals(10.5, destination.getX(), 0.001);
        assertEquals(64.0, destination.getY(), 0.001);
        assertEquals(-4.5, destination.getZ(), 0.001);
    }

    @Test
    void highestTeleportYIsAboveFloor() {
        assertEquals(64, SafeTeleportUtil.getHighestTeleportY(world, 3, 7));
    }

    @Test
    void spawnSafetyRequiresGround() {
        assertTrue(SafeTeleportUtil.isLocationSafeForSpawn(new Location(world, 0, 64, 0)));
        assertFalse(SafeTeleportUtil.isLocationSafeForSpawn(new Location(world, 0, 100, 0)));
    }
}
