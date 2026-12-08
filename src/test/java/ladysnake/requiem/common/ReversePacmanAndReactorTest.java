package ladysnake.requiem.common;

import ladysnake.requiem.common.locki.PlayerOrbitingSoulManager;
import ladysnake.requiem.common.locki.ReversePacmanMaze;
import ladysnake.requiem.common.locki.ReversePacmanMaze.Cell;
import ladysnake.requiem.common.locki.ReversePacmanMaze.Direction;
import ladysnake.requiem.common.locki.SoulColorPalette;
import ladysnake.requiem.common.locki.SoulReactorMath;
import ladysnake.requiem.compat.PixelgoreCompat;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReversePacmanAndReactorTest {
    @Test
    void mazeGrowsLargerAsTimePassesAndStaysConnected() {
        ReversePacmanMaze maze = new ReversePacmanMaze(42L);
        assertEquals(9, maze.getSize());
        assertEquals(1, maze.getSouls().size());
        assertTrue(maze.isWalkable(0, 0));

        for (int i = 0; i < ReversePacmanMaze.EXPAND_INTERVAL_TICKS; i++) {
            maze.tick();
        }
        assertEquals(13, maze.getSize());
        assertEquals(1, maze.getSouls().size(), "Every brain should hold only a single soul");

        for (int i = 0; i < ReversePacmanMaze.EXPAND_INTERVAL_TICKS; i++) {
            maze.tick();
        }
        assertEquals(17, maze.getSize());
        assertEquals(1, maze.getSouls().size(), "Every brain should still have only one soul");

        Set<Cell> visited = new HashSet<>();
        Queue<Cell> queue = new ArrayDeque<>();
        Cell start = new Cell(maze.getHunterX(), maze.getHunterY());
        visited.add(start);
        queue.add(start);
        Direction[] dirs = {Direction.UP, Direction.DOWN, Direction.LEFT, Direction.RIGHT};
        while (!queue.isEmpty()) {
            Cell c = queue.poll();
            for (Direction d : dirs) {
                Cell next = new Cell(c.x() + d.dx, c.y() + d.dy);
                if (!visited.contains(next) && maze.isWalkable(next.x(), next.y())) {
                    visited.add(next);
                    queue.add(next);
                }
            }
        }
        int r = maze.getRadius();
        for (int y = -r; y <= r; y++) {
            for (int x = -r; x <= r; x++) {
                if (maze.isWalkable(x, y)) {
                    assertTrue(visited.contains(new Cell(x, y)), "Unreachable cell at " + x + "," + y);
                }
            }
        }
    }

    @Test
    void matchesExactReleasePhraseAndRejectsPartialInput() {
        assertTrue(SoulReactorMath.matchesReleasePhrase("Release ae8a9925-8936-4627-a7e7-2926f4b780c6"));
        assertTrue(SoulReactorMath.matchesReleasePhrase("  release ae8a9925-8936-4627-a7e7-2926f4b780c6  "));
        assertFalse(SoulReactorMath.matchesReleasePhrase("ae8a9925-8936-4627-a7e7-2926f4b780c6"));
        assertFalse(SoulReactorMath.matchesReleasePhrase("Release 00000000-0000-0000-0000-000000000000"));
    }

    @Test
    void agitationIncreasesSpeedAndFeGeneration() {
        float baseSpeed = SoulReactorMath.computeSoulSpeed(0.0F);
        float highSpeed = SoulReactorMath.computeSoulSpeed(2.5F);
        assertTrue(highSpeed > baseSpeed);

        int baseBounce = SoulReactorMath.computeBounceFe(0.0F);
        int highBounce = SoulReactorMath.computeBounceFe(2.5F);
        assertTrue(highBounce > baseBounce);

        int baseTrickle = SoulReactorMath.computeTrickleFe(0.0F);
        int highTrickle = SoulReactorMath.computeTrickleFe(2.5F);
        assertTrue(highTrickle > baseTrickle);
    }

    @Test
    void soulsVaryInTintAndInterpolateSmoothlyInMaze() {
        Set<Integer> distinctColors = new HashSet<>();
        for (int i = 0; i < 8; i++) {
            int rgb = SoulColorPalette.pickDistinctCoreRgb(12345L, i);
            distinctColors.add(rgb);
            SoulColorPalette.SoulColors palette = SoulColorPalette.derive(rgb);
            assertTrue(palette.shellRgb() != palette.coreRgb());
            assertTrue(palette.outlineRgb() != palette.shellRgb());
        }
        assertEquals(8, distinctColors.size(), "Expected each soul index to produce a distinct tint");

        ReversePacmanMaze maze = new ReversePacmanMaze(99L);
        Direction moveDir = null;
        for (Direction d : new Direction[]{Direction.RIGHT, Direction.LEFT, Direction.DOWN, Direction.UP}) {
            if (maze.isWalkable(d.dx, d.dy)) {
                moveDir = d;
                break;
            }
        }
        assertTrue(moveDir != null);
        maze.setQueuedDirection(moveDir);
        for (int t = 0; t < ReversePacmanMaze.HUNTER_STEP_TICKS; t++) {
            maze.tick();
        }
        float midX = maze.getInterpolatedHunterX(0.5F);
        float midY = maze.getInterpolatedHunterY(0.5F);
        float targetX = maze.getHunterX();
        float targetY = maze.getHunterY();
        assertTrue(Math.abs(midX - targetX) > 0.1F || Math.abs(midY - targetY) > 0.1F,
            "Expected hunter position to smoothly interpolate toward target grid cell");
    }

    @Test
    void orbitingSoulSnapshotPreservesOriginAndHeldState() {
        UUID sourceId = UUID.randomUUID();
        UUID soulId = UUID.randomUUID();
        PixelgoreCompat.BrainOrigin origin = new PixelgoreCompat.BrainOrigin(sourceId, "Subject", true, true);
        PlayerOrbitingSoulManager.OrbitingSoul soul =
            new PlayerOrbitingSoulManager.OrbitingSoul(soulId, origin, 0x33CCAA);

        assertEquals(soulId, soul.soulId());
        assertEquals(0x33CCAA, soul.tintRgb());
        assertEquals(sourceId, soul.origin().sourceUuid());
        assertEquals("Subject", soul.origin().sourceName());
        assertTrue(soul.origin().trapsPlayer());

        PlayerOrbitingSoulManager.PlayerSoulSnapshot empty = PlayerOrbitingSoulManager.PlayerSoulSnapshot.EMPTY;
        assertTrue(empty.isEmpty());

        PlayerOrbitingSoulManager.PlayerSoulSnapshot snap =
            new PlayerOrbitingSoulManager.PlayerSoulSnapshot(List.of(soul), soul);
        assertFalse(snap.isEmpty());
        assertEquals(1, snap.orbiting().size());
        assertEquals(soul, snap.held());
    }
}
