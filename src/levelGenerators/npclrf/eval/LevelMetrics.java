package levelGenerators.npclrf.eval;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import engine.core.MarioLevel;
import engine.helper.SpriteType;
import engine.helper.TileFeature;

/** Literature-based metrics adapted to this engine; exact definitions and sources are documented. */
final class LevelMetrics {
    private static final String KNOWN_TILES = " -MFyYEgGkKrRX#%|*Bb?@Q!12DSCULotT<>[]";

    record Metrics(int enemies, int gapColumns, double surfaceHeightStddev,
            double leniency, double linearity, double density, int gapCount, double meanGapWidth,
            int powerups, int ordinaryEnemies, int cannons, int flowerPipes, double terrainOccupancy) {}

    record Analysis(String map, int width, int height, int[] canonicalTiles, Metrics metrics) {
        String layoutKey() {
            return width + "x" + height + ":" + Arrays.toString(canonicalTiles);
        }
    }

    private LevelMetrics() {}

    static Analysis analyze(String source) {
        String map = source.replace("\r\n", "\n");
        String[] rows = map.split("\n");
        if (map.isBlank() || rows.length < 2 || rows[0].length() < 2) {
            throw new IllegalArgumentException("A level needs at least two columns and two rows.");
        }
        int width = rows[0].length();
        for (int y = 0; y < rows.length; y++) {
            if (rows[y].length() != width) {
                throw new IllegalArgumentException("Level rows have different widths (row " + (y + 1) + ").");
            }
            for (int x = 0; x < width; x++) {
                if (KNOWN_TILES.indexOf(rows[y].charAt(x)) < 0) {
                    throw new IllegalArgumentException("Unknown tile at column " + (x + 1) + ", row " + (y + 1) + ".");
                }
            }
        }
        // Rebuild with LF, including exactly one trailing newline, before hashing or simulation.
        map = String.join("\n", rows) + "\n";
        MarioLevel level = new MarioLevel(map, false);
        if (level.exitTileX <= 0) {
            throw new IllegalArgumentException("The exit must be after column zero (completion would be undefined).");
        }

        int height = rows.length;
        int[] canonical = new int[Math.multiplyExact(width, height)];
        int[] surfaces = new int[width];
        Arrays.fill(surfaces, -1);
        boolean[][] standable = new boolean[height][width];
        boolean[] hasSupport = new boolean[width];
        int ordinaryEnemies = 0;
        int cannons = 0;
        int flowerPipes = 0;
        int powerups = 0;
        int supportingTiles = 0;
        int standingPositions = 0;
        for (int x = 0; x < width; x++) {
            boolean previousBlocks = false;
            for (int y = 0; y < height; y++) {
                int tile = level.getBlock(x, y);
                SpriteType sprite = level.getSpriteType(x, y);
                // Parsed tile/sprite IDs account for aliases and count only actual pipe/cannon heads.
                canonical[y * width + x] = tile * 256 + sprite.getValue();
                if (x == level.marioTileX && y == level.marioTileY) {
                    canonical[y * width + x] |= 1 << 16;
                }
                if (x == level.exitTileX && y == level.exitTileY) {
                    canonical[y * width + x] |= 1 << 17;
                }
                var features = TileFeature.getTileType(tile);
                boolean supports = features.contains(TileFeature.BLOCK_ALL)
                        || features.contains(TileFeature.BLOCK_LOWER);
                if (supports) {
                    supportingTiles++;
                    hasSupport[x] = true;
                    if (y > 0 && !previousBlocks) {
                        surfaces[x] = y;
                        standable[y][x] = true;
                        standingPositions++;
                    }
                }
                previousBlocks = features.contains(TileFeature.BLOCK_ALL);
                if (sprite == SpriteType.ENEMY_FLOWER) {
                    flowerPipes++;
                } else if (sprite != SpriteType.NONE) {
                    ordinaryEnemies++;
                }
                if (features.contains(TileFeature.SPAWNER)) {
                    cannons++;
                }
                if (features.contains(TileFeature.SPECIAL) || features.contains(TileFeature.LIFE)) {
                    powerups++;
                }
            }
        }

        int surfaceCount = 0;
        double surfaceSum = 0;
        for (int surface : surfaces) {
            if (surface >= 0) {
                surfaceCount++;
                surfaceSum += surface;
            }
        }
        double mean = surfaceCount == 0 ? 0 : surfaceSum / surfaceCount;
        double squaredDifferences = 0;
        for (int surface : surfaces) {
            if (surface >= 0) {
                squaredDifferences += (surface - mean) * (surface - mean);
            }
        }
        double stddev = surfaceCount == 0 ? 0 : Math.sqrt(squaredDifferences / surfaceCount);
        int gaps = 0;
        int gapCount = 0;
        for (int x = 0; x < width; x++) {
            if (!hasSupport[x]) {
                gaps++;
                if (x == 0 || hasSupport[x - 1]) {
                    gapCount++;
                }
            }
        }
        double meanGapWidth = gapCount == 0 ? 0 : gaps / (double) gapCount;
        // Marino et al. (2015): rewards +1, enemies -1, cannons/flower pipes/gaps -0.5,
        // minus average gap width. We divide the raw score by width for length comparisons.
        double leniency = (powerups - ordinaryEnemies - 0.5 * (cannons + flowerPipes + gapCount)
                - meanGapWidth) / width;
        Metrics metrics = new Metrics(ordinaryEnemies + cannons + flowerPipes, gaps, stddev,
                leniency, linearity(standable), standingPositions / (double) width,
                gapCount, meanGapWidth, powerups, ordinaryEnemies, cannons, flowerPipes,
                supportingTiles / (double) canonical.length);
        return new Analysis(map, width, height, canonical, metrics);
    }

    /** Horn et al. (2014): OLS R-squared on both endpoints of each horizontal platform. */
    private static double linearity(boolean[][] standable) {
        List<double[]> points = new ArrayList<>();
        for (int y = 0; y < standable.length; y++) {
            int x = 0;
            while (x < standable[y].length) {
                if (!standable[y][x]) {
                    x++;
                    continue;
                }
                int left = x;
                while (x + 1 < standable[y].length && standable[y][x + 1]) {
                    x++;
                }
                points.add(new double[]{left, y});
                points.add(new double[]{x, y});
                x++;
            }
        }
        if (points.isEmpty()) {
            return 0;
        }
        double meanX = points.stream().mapToDouble(point -> point[0]).average().orElseThrow();
        double meanY = points.stream().mapToDouble(point -> point[1]).average().orElseThrow();
        double xx = 0;
        double yy = 0;
        double xy = 0;
        for (double[] point : points) {
            xx += (point[0] - meanX) * (point[0] - meanX);
            yy += (point[1] - meanY) * (point[1] - meanY);
            xy += (point[0] - meanX) * (point[1] - meanY);
        }
        if (yy == 0) {
            return 1; // A horizontal line fits exactly; define the constant-height R-squared case.
        }
        return xx == 0 ? 0 : Math.max(0, Math.min(1, xy * xy / (xx * yy)));
    }

    /** Fraction of cells with different parsed tile/sprite IDs; unequal sizes are not compared. */
    static double distance(Analysis first, Analysis second) {
        if (first.width() != second.width() || first.height() != second.height()) {
            throw new IllegalArgumentException("Tile distance requires matching dimensions.");
        }
        int differences = 0;
        for (int index = 0; index < first.canonicalTiles().length; index++) {
            if (first.canonicalTiles()[index] != second.canonicalTiles()[index]) {
                differences++;
            }
        }
        return differences / (double) first.canonicalTiles().length;
    }
}
