package levelGenerators.npclrf.eval;

import java.math.BigInteger;
import java.nio.file.Path;
import java.util.regex.Pattern;

import engine.core.MarioLevelModel;
import engine.core.MarioTimer;
import levelGenerators.npclrf.LevelGenerator;

/** Regeneration proves the provenance of counts; saved maps alone contain no retry history. */
record GenerationStats(Long seed, Integer retries, Integer fallbacks, Boolean reproducible) {
    private static final Pattern NUMBERED_LEVEL = Pattern.compile("lvl-(\\d+)\\.txt");
    static final GenerationStats UNAVAILABLE = new GenerationStats(null, null, null, null);

    static GenerationStats verify(Path file, LevelMetrics.Analysis saved, Long firstSeed) {
        if (firstSeed == null) {
            return UNAVAILABLE;
        }
        var match = NUMBERED_LEVEL.matcher(file.getFileName().toString());
        if (!match.matches() || new BigInteger(match.group(1)).signum() == 0) {
            throw new IllegalArgumentException("--seed requires lvl-N.txt filenames with N >= 1: " + file);
        }
        long seed;
        try {
            seed = BigInteger.valueOf(firstSeed).add(new BigInteger(match.group(1)))
                    .subtract(BigInteger.ONE).longValueExact();
        } catch (ArithmeticException exception) {
            throw new IllegalArgumentException("Seed for " + file + " is outside the Java long range.", exception);
        }
        LevelGenerator generator = new LevelGenerator(seed);
        String regenerated = generate(generator, saved);
        LevelGenerator.Stats stats = generator.lastStats();
        if (!saved.map().equals(regenerated)) {
            throw new IllegalArgumentException("Seed " + seed + " does not reproduce " + file
                    + ". Check --seed, dimensions, and generator version; counts cannot be assigned to this map.");
        }
        generator.setRandomSeed(seed);
        if (!regenerated.equals(generate(generator, saved))) {
            throw new IllegalArgumentException("Seed " + seed + " is not reproducible for " + file);
        }
        return new GenerationStats(seed, stats.retries(), stats.fallbacks(), true);
    }

    private static String generate(LevelGenerator generator, LevelMetrics.Analysis saved) {
        return generator.getGeneratedLevel(new MarioLevelModel(saved.width(), saved.height()), new MarioTimer(100000));
    }
}
