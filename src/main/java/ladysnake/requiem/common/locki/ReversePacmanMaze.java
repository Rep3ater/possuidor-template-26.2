package ladysnake.requiem.common.locki;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Random;
import java.util.Set;

/**
 * Pure simulation for Phenex's Reverse Pac-Man soul-extraction minigame.
 * <p>
 * The player controls the Hunter inside a demonic brain maze, chasing fleeing souls.
 * As time passes, the maze dynamically expands outward into larger rings while spawning
 * additional fleeing souls and synapse power nodes.
 */
public final class ReversePacmanMaze {
    public static final int INITIAL_RADIUS = 4;   // 9x9
    public static final int MAX_RADIUS = 14;      // 29x29
    public static final int EXPAND_INTERVAL_TICKS = 200; // 10 seconds at 20 TPS
    public static final int HUNTER_STEP_TICKS = 4;
    public static final int SOUL_STEP_TICKS = 5;
    public static final int EMPOWERED_DURATION_TICKS = 80;

    public enum Direction {
        NONE(0, 0),
        UP(0, -1),
        DOWN(0, 1),
        LEFT(-1, 0),
        RIGHT(1, 0);

        public final int dx;
        public final int dy;

        Direction(int dx, int dy) {
            this.dx = dx;
            this.dy = dy;
        }
    }

    public enum Tile {
        WALL,
        FLOOR,
        PELLET,
        POWER_NODE
    }

    public record Cell(int x, int y) {}

    public static final class FleeingSoul {
        public int x;
        public int y;
        public int prevX;
        public int prevY;
        public int empoweredTicks;
        public final int tintRgb;

        public FleeingSoul(int x, int y, int tintRgb) {
            this.x = x;
            this.y = y;
            this.prevX = x;
            this.prevY = y;
            this.tintRgb = tintRgb;
        }

        public boolean isEmpowered() {
            return this.empoweredTicks > 0;
        }
    }

    private final long seed;
    private final Random random;
    private final Map<Cell, Tile> grid = new HashMap<>();
    private final List<FleeingSoul> souls = new ArrayList<>();

    private int nextSoulColorIndex = 0;
    private int radius = INITIAL_RADIUS;
    private int expansionStage = 0;
    private int ticksElapsed = 0;
    private int hunterX = 0;
    private int hunterY = 0;
    private int prevHunterX = 0;
    private int prevHunterY = 0;
    private int hunterMoveAge = HUNTER_STEP_TICKS;
    private int soulMoveAge = SOUL_STEP_TICKS;
    private Direction activeDirection = Direction.NONE;
    private Direction queuedDirection = Direction.NONE;
    private int shields = 3;
    private int hurtCooldownTicks = 0;
    private int extractedCount = 0;
    private boolean finished = false;
    private boolean defeated = false;
    private String statusBanner = "Hunt fleeing souls! Maze expands over time.";

    public ReversePacmanMaze(long seed) {
        this.seed = seed;
        this.random = new Random(seed);
        generateInitialMaze();
    }

    private void generateInitialMaze() {
        for (int y = -radius; y <= radius; y++) {
            for (int x = -radius; x <= radius; x++) {
                grid.put(new Cell(x, y), Tile.WALL);
            }
        }
        carveBraidedRegion(0, 0, radius);
        grid.put(new Cell(0, 0), Tile.FLOOR);
        populateRingItems(0, radius, true);
        spawnFleeingSoul();
    }

    /**
     * Expands the maze outward by +2 cells on each side (increasing width & height by 4),
     * connects new corridors to the previous perimeter, and spawns more souls and nodes.
     */
    public boolean expandMaze() {
        if (radius >= MAX_RADIUS) {
            return false;
        }
        int oldRadius = radius;
        radius = Math.min(MAX_RADIUS, radius + 2);
        expansionStage++;

        for (int y = -radius; y <= radius; y++) {
            for (int x = -radius; x <= radius; x++) {
                grid.putIfAbsent(new Cell(x, y), Tile.WALL);
            }
        }

        // Open outer ring corridors at odd coordinates and breach into the previous inner ring.
        List<Cell> ringSeeds = new ArrayList<>();
        for (int y = -radius + 1; y <= radius - 1; y++) {
            for (int x = -radius + 1; x <= radius - 1; x++) {
                if (Math.abs(x) <= oldRadius && Math.abs(y) <= oldRadius) continue;
                if ((Math.abs(x) % 2 == 0) && (Math.abs(y) % 2 == 0)) {
                    ringSeeds.add(new Cell(x, y));
                }
            }
        }
        Collections.shuffle(ringSeeds, random);
        for (Cell seed : ringSeeds) {
            if (getTile(seed.x, seed.y) == Tile.WALL) {
                carveRingBranch(seed.x, seed.y, oldRadius);
            }
        }

        // Connect inner perimeter to new outer ring on all 4 sides so there are no isolated rings.
        connectPerimeter(oldRadius);
        populateRingItems(oldRadius + 1, radius, false);

        if (souls.isEmpty() && !finished) {
            spawnFleeingSoul();
        }
        statusBanner = "Maze expanded to " + getSize() + "x" + getSize() + "!";
        return true;
    }

    private void carveBraidedRegion(int startX, int startY, int bound) {
        List<Cell> stack = new ArrayList<>();
        Cell start = new Cell(startX, startY);
        grid.put(start, Tile.FLOOR);
        stack.add(start);

        Direction[] dirs = {Direction.UP, Direction.DOWN, Direction.LEFT, Direction.RIGHT};
        while (!stack.isEmpty()) {
            Cell curr = stack.get(stack.size() - 1);
            List<Direction> candidates = new ArrayList<>(4);
            for (Direction d : dirs) {
                int nx = curr.x + d.dx * 2;
                int ny = curr.y + d.dy * 2;
                if (Math.abs(nx) < bound && Math.abs(ny) < bound && getTile(nx, ny) == Tile.WALL) {
                    candidates.add(d);
                }
            }
            if (!candidates.isEmpty()) {
                Direction chosen = candidates.get(random.nextInt(candidates.size()));
                grid.put(new Cell(curr.x + chosen.dx, curr.y + chosen.dy), Tile.FLOOR);
                Cell next = new Cell(curr.x + chosen.dx * 2, curr.y + chosen.dy * 2);
                grid.put(next, Tile.FLOOR);
                stack.add(next);
            } else {
                stack.remove(stack.size() - 1);
            }
        }

        // Braid dead ends so Pac-Man chasing has fun loops.
        for (int y = -bound + 1; y <= bound - 1; y += 2) {
            for (int x = -bound + 1; x <= bound - 1; x += 2) {
                if (getTile(x, y) == Tile.WALL) continue;
                int openNeighbors = 0;
                List<Direction> closed = new ArrayList<>();
                for (Direction d : dirs) {
                    if (isWalkable(x + d.dx, y + d.dy)) {
                        openNeighbors++;
                    } else if (Math.abs(x + d.dx * 2) < bound && Math.abs(y + d.dy * 2) < bound) {
                        closed.add(d);
                    }
                }
                if (openNeighbors <= 1 && !closed.isEmpty()) {
                    Direction d = closed.get(random.nextInt(closed.size()));
                    grid.put(new Cell(x + d.dx, y + d.dy), Tile.FLOOR);
                    grid.put(new Cell(x + d.dx * 2, y + d.dy * 2), Tile.FLOOR);
                }
            }
        }
    }

    private void carveRingBranch(int sx, int sy, int oldRadius) {
        List<Cell> stack = new ArrayList<>();
        Cell start = new Cell(sx, sy);
        grid.put(start, Tile.FLOOR);
        stack.add(start);
        Direction[] dirs = {Direction.UP, Direction.DOWN, Direction.LEFT, Direction.RIGHT};
        while (!stack.isEmpty()) {
            Cell curr = stack.get(stack.size() - 1);
            List<Direction> choices = new ArrayList<>(4);
            for (Direction d : dirs) {
                int nx = curr.x + d.dx * 2;
                int ny = curr.y + d.dy * 2;
                if (Math.abs(nx) < radius && Math.abs(ny) < radius
                        && (Math.abs(nx) > oldRadius || Math.abs(ny) > oldRadius)
                        && getTile(nx, ny) == Tile.WALL) {
                    choices.add(d);
                }
            }
            if (!choices.isEmpty()) {
                Direction d = choices.get(random.nextInt(choices.size()));
                grid.put(new Cell(curr.x + d.dx, curr.y + d.dy), Tile.FLOOR);
                Cell next = new Cell(curr.x + d.dx * 2, curr.y + d.dy * 2);
                grid.put(next, Tile.FLOOR);
                stack.add(next);
            } else {
                stack.remove(stack.size() - 1);
            }
        }
    }

    private void connectPerimeter(int oldRadius) {
        int seam = oldRadius;
        // Connect at even coordinates along all 4 sides of the old boundary.
        int openings = 0;
        for (int c = -oldRadius + 2; c <= oldRadius - 2; c += 2) {
            if (random.nextFloat() < 0.65F) {
                openSeam(c, -seam, 0, -1);
                openings++;
            }
            if (random.nextFloat() < 0.65F) {
                openSeam(c, seam, 0, 1);
                openings++;
            }
            if (random.nextFloat() < 0.65F) {
                openSeam(-seam, c, -1, 0);
                openings++;
            }
            if (random.nextFloat() < 0.65F) {
                openSeam(seam, c, 1, 0);
                openings++;
            }
        }
        if (openings == 0) {
            openSeam(0, -seam, 0, -1);
            openSeam(0, seam, 0, 1);
            openSeam(-seam, 0, -1, 0);
            openSeam(seam, 0, 1, 0);
        }
        // Also ensure every floor cell in the outer ring is reachable from (0,0) by bridging isolated pockets.
        Set<Cell> reachable = computeReachableFromHunter();
        Direction[] dirs = {Direction.UP, Direction.DOWN, Direction.LEFT, Direction.RIGHT};
        for (int y = -radius + 1; y <= radius - 1; y++) {
            for (int x = -radius + 1; x <= radius - 1; x++) {
                Cell cell = new Cell(x, y);
                if (isWalkable(x, y) && !reachable.contains(cell)) {
                    for (Direction d : dirs) {
                        int wx = x + d.dx;
                        int wy = y + d.dy;
                        int bx = x + d.dx * 2;
                        int by = y + d.dy * 2;
                        if (Math.abs(bx) < radius && Math.abs(by) < radius && reachable.contains(new Cell(bx, by))) {
                            grid.put(new Cell(wx, wy), Tile.FLOOR);
                            reachable = computeReachableFromHunter();
                            break;
                        }
                    }
                }
            }
        }
    }

    private void openSeam(int x, int y, int dx, int dy) {
        grid.put(new Cell(x, y), Tile.FLOOR);
        grid.put(new Cell(x - dx, y - dy), Tile.FLOOR);
        grid.put(new Cell(x + dx, y + dy), Tile.FLOOR);
    }

    private Set<Cell> computeReachableFromHunter() {
        Set<Cell> visited = new HashSet<>();
        Queue<Cell> queue = new ArrayDeque<>();
        Cell start = new Cell(hunterX, hunterY);
        visited.add(start);
        queue.add(start);
        Direction[] dirs = {Direction.UP, Direction.DOWN, Direction.LEFT, Direction.RIGHT};
        while (!queue.isEmpty()) {
            Cell c = queue.poll();
            for (Direction d : dirs) {
                Cell next = new Cell(c.x + d.dx, c.y + d.dy);
                if (!visited.contains(next) && isWalkable(next.x, next.y)) {
                    visited.add(next);
                    queue.add(next);
                }
            }
        }
        return visited;
    }

    private void populateRingItems(int minAbs, int maxAbs, boolean initial) {
        List<Cell> floorCells = new ArrayList<>();
        for (int y = -maxAbs + 1; y <= maxAbs - 1; y++) {
            for (int x = -maxAbs + 1; x <= maxAbs - 1; x++) {
                if (!initial && Math.abs(x) < minAbs && Math.abs(y) < minAbs) continue;
                if (x == hunterX && y == hunterY) continue;
                if (getTile(x, y) == Tile.FLOOR) {
                    floorCells.add(new Cell(x, y));
                }
            }
        }
        Collections.shuffle(floorCells, random);
        int powerCount = initial ? 2 : 2;
        int placedPower = 0;
        for (Cell c : floorCells) {
            if (placedPower < powerCount && Math.abs(c.x - hunterX) + Math.abs(c.y - hunterY) >= 3) {
                grid.put(c, Tile.POWER_NODE);
                placedPower++;
            } else if (random.nextFloat() < 0.45F) {
                grid.put(c, Tile.PELLET);
            }
        }
    }

    private void spawnFleeingSoul() {
        List<Cell> candidates = new ArrayList<>();
        for (Map.Entry<Cell, Tile> entry : grid.entrySet()) {
            if (entry.getValue() == Tile.WALL) continue;
            Cell c = entry.getKey();
            int dist = Math.abs(c.x - hunterX) + Math.abs(c.y - hunterY);
            if (dist >= Math.max(3, radius - 1)) {
                candidates.add(c);
            }
        }
        if (candidates.isEmpty()) {
            for (Map.Entry<Cell, Tile> entry : grid.entrySet()) {
                if (entry.getValue() != Tile.WALL && (entry.getKey().x != hunterX || entry.getKey().y != hunterY)) {
                    candidates.add(entry.getKey());
                }
            }
        }
        if (!candidates.isEmpty()) {
            Cell chosen = candidates.get(random.nextInt(candidates.size()));
            int tint = SoulColorPalette.pickDistinctCoreRgb(seed, nextSoulColorIndex++);
            souls.add(new FleeingSoul(chosen.x, chosen.y, tint));
        }
    }

    public void setQueuedDirection(Direction dir) {
        if (dir != null && dir != Direction.NONE) {
            this.queuedDirection = dir;
            if (this.activeDirection == Direction.NONE) {
                this.activeDirection = dir;
            }
        }
    }

    /** Advances the minigame by one server/client simulation tick (20 TPS). */
    public void tick() {
        if (finished) return;
        ticksElapsed++;
        if (hurtCooldownTicks > 0) hurtCooldownTicks--;
        if (hunterMoveAge < HUNTER_STEP_TICKS) hunterMoveAge++;
        if (soulMoveAge < SOUL_STEP_TICKS) soulMoveAge++;

        if (ticksElapsed % EXPAND_INTERVAL_TICKS == 0) {
            expandMaze();
        }

        if (ticksElapsed % HUNTER_STEP_TICKS == 0) {
            stepHunter();
        }

        for (FleeingSoul soul : souls) {
            if (soul.empoweredTicks > 0) {
                soul.empoweredTicks--;
            }
        }

        if (ticksElapsed % SOUL_STEP_TICKS == 0) {
            stepSouls();
        }

        resolveCollisions();
    }

    private void stepHunter() {
        prevHunterX = hunterX;
        prevHunterY = hunterY;
        hunterMoveAge = 0;

        if (queuedDirection != Direction.NONE && isWalkable(hunterX + queuedDirection.dx, hunterY + queuedDirection.dy)) {
            activeDirection = queuedDirection;
        }
        if (activeDirection != Direction.NONE && isWalkable(hunterX + activeDirection.dx, hunterY + activeDirection.dy)) {
            hunterX += activeDirection.dx;
            hunterY += activeDirection.dy;
        }
    }

    private void stepSouls() {
        soulMoveAge = 0;
        Direction[] dirs = {Direction.UP, Direction.DOWN, Direction.LEFT, Direction.RIGHT};
        for (FleeingSoul soul : souls) {
            soul.prevX = soul.x;
            soul.prevY = soul.y;

            List<Direction> options = new ArrayList<>(4);
            for (Direction d : dirs) {
                if (isWalkable(soul.x + d.dx, soul.y + d.dy)) {
                    options.add(d);
                }
            }
            if (options.isEmpty()) continue;

            Direction best = options.get(0);
            int bestScore = soul.isEmpowered() ? Integer.MAX_VALUE : Integer.MIN_VALUE;
            for (Direction d : options) {
                int nx = soul.x + d.dx;
                int ny = soul.y + d.dy;
                int dist = Math.abs(nx - hunterX) + Math.abs(ny - hunterY);
                int score = dist * 10;
                // Avoid immediate backtracking unless cornered.
                if (nx == soul.prevX && ny == soul.prevY && options.size() > 1) {
                    score += soul.isEmpowered() ? 6 : -6;
                }
                Tile tile = getTile(nx, ny);
                if (!soul.isEmpowered()) {
                    if (tile == Tile.POWER_NODE) score += 14;
                    else if (tile == Tile.PELLET) score += 3;
                    score += random.nextInt(5);
                    if (score > bestScore) {
                        bestScore = score;
                        best = d;
                    }
                } else {
                    score -= random.nextInt(4);
                    if (score < bestScore) {
                        bestScore = score;
                        best = d;
                    }
                }
            }

            soul.x += best.dx;
            soul.y += best.dy;
            Cell landed = new Cell(soul.x, soul.y);
            Tile landedTile = grid.getOrDefault(landed, Tile.WALL);
            if (landedTile == Tile.PELLET) {
                grid.put(landed, Tile.FLOOR);
            } else if (landedTile == Tile.POWER_NODE) {
                grid.put(landed, Tile.FLOOR);
                soul.empoweredTicks = EMPOWERED_DURATION_TICKS;
                statusBanner = "A soul hit a Synapse Node! Dodge it!";
            }
        }
    }

    private void resolveCollisions() {
        List<FleeingSoul> respawnQueue = new ArrayList<>();
        for (FleeingSoul soul : souls) {
            boolean sameCell = soul.x == hunterX && soul.y == hunterY;
            boolean crossed = soul.x == prevHunterX && soul.y == prevHunterY
                && soul.prevX == hunterX && soul.prevY == hunterY;
            if (!sameCell && !crossed) continue;

            if (soul.isEmpowered()) {
                if (hurtCooldownTicks == 0) {
                    shields--;
                    hurtCooldownTicks = 30;
                    soul.empoweredTicks = 0;
                    respawnQueue.add(soul);
                    if (shields <= 0) {
                        finished = true;
                        defeated = true;
                        statusBanner = "Overwhelmed! Extracted " + extractedCount + " soul(s).";
                        break;
                    } else {
                        statusBanner = "Empowered soul struck! Shields left: " + shields;
                    }
                }
            } else {
                extractedCount = 1;
                finished = true;
                statusBanner = "Soul extracted!";
                respawnQueue.add(soul);
                break;
            }
        }
        if (!respawnQueue.isEmpty()) {
            souls.removeAll(respawnQueue);
        }
    }

    public Tile getTile(int x, int y) {
        return grid.getOrDefault(new Cell(x, y), Tile.WALL);
    }

    public boolean isWalkable(int x, int y) {
        return getTile(x, y) != Tile.WALL;
    }

    public int getRadius() {
        return radius;
    }

    public int getSize() {
        return radius * 2 + 1;
    }

    public int getExpansionStage() {
        return expansionStage;
    }

    public int getTicksElapsed() {
        return ticksElapsed;
    }

    public int getTicksUntilNextExpansion() {
        if (radius >= MAX_RADIUS) return 0;
        return EXPAND_INTERVAL_TICKS - (ticksElapsed % EXPAND_INTERVAL_TICKS);
    }

    public int getHunterX() {
        return hunterX;
    }

    public int getHunterY() {
        return hunterY;
    }

    public Direction getActiveDirection() {
        return activeDirection;
    }

    public float getHunterStepAlpha(float partialTick) {
        float t = (hunterMoveAge + Math.max(0.0F, Math.min(1.0F, partialTick))) / (float) HUNTER_STEP_TICKS;
        return Math.max(0.0F, Math.min(1.0F, t));
    }

    public float getInterpolatedHunterX(float partialTick) {
        float a = getHunterStepAlpha(partialTick);
        return prevHunterX + (hunterX - prevHunterX) * a;
    }

    public float getInterpolatedHunterY(float partialTick) {
        float a = getHunterStepAlpha(partialTick);
        return prevHunterY + (hunterY - prevHunterY) * a;
    }

    public float getSoulStepAlpha(float partialTick) {
        float t = (soulMoveAge + Math.max(0.0F, Math.min(1.0F, partialTick))) / (float) SOUL_STEP_TICKS;
        return Math.max(0.0F, Math.min(1.0F, t));
    }

    public float getInterpolatedSoulX(FleeingSoul soul, float partialTick) {
        float a = getSoulStepAlpha(partialTick);
        return soul.prevX + (soul.x - soul.prevX) * a;
    }

    public float getInterpolatedSoulY(FleeingSoul soul, float partialTick) {
        float a = getSoulStepAlpha(partialTick);
        return soul.prevY + (soul.y - soul.prevY) * a;
    }

    public int getShields() {
        return shields;
    }

    public int getHurtCooldownTicks() {
        return hurtCooldownTicks;
    }

    public int getExtractedCount() {
        return extractedCount;
    }

    public boolean isFinished() {
        return finished;
    }

    public boolean isDefeated() {
        return defeated;
    }

    public String getStatusBanner() {
        return statusBanner;
    }

    public List<FleeingSoul> getSouls() {
        return Collections.unmodifiableList(souls);
    }
}
