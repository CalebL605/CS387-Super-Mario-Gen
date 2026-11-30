package levelGenerators.npclrf.eval;

import java.io.IOException;
import java.io.Writer;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import engine.core.MarioResult;
import engine.helper.GameStatus;

/** Structural means use each level once; gameplay means use every trial. */
final class EvaluationSummary {
    private final int levels;
    private final int staticPasses;
    private final int measuredStaticPasses;
    private final int uniqueLayouts;
    private final long comparablePairs;
    private final Double meanTileDistance;
    private final double leniency;
    private final double linearity;
    private final double density;
    private final int generationLevels;
    private final long totalRetries;
    private final long totalFallbacks;
    private final int reproducibleLevels;
    private long runs;
    private long wins;
    private long losses;
    private long timeouts;
    private double completion;

    EvaluationSummary(List<LevelMetrics.Analysis> maps, int staticPasses, int measuredStaticPasses) {
        this(maps, staticPasses, measuredStaticPasses,
                java.util.Collections.nCopies(maps.size(), GenerationStats.UNAVAILABLE));
    }

    EvaluationSummary(List<LevelMetrics.Analysis> maps, int staticPasses, int measuredStaticPasses,
            List<GenerationStats> generation) {
        if (maps.isEmpty() || maps.size() != generation.size()) {
            throw new IllegalArgumentException("Summary needs maps and one generation-stat entry per map.");
        }
        this.levels = maps.size();
        this.staticPasses = staticPasses;
        this.measuredStaticPasses = measuredStaticPasses;
        Set<String> layouts = new HashSet<>();
        double leniencySum = 0;
        double linearitySum = 0;
        double densitySum = 0;
        double distanceSum = 0;
        long pairs = 0;
        for (int index = 0; index < maps.size(); index++) {
            LevelMetrics.Analysis map = maps.get(index);
            layouts.add(map.layoutKey());
            leniencySum += map.metrics().leniency();
            linearitySum += map.metrics().linearity();
            densitySum += map.metrics().density();
            for (int previous = 0; previous < index; previous++) {
                LevelMetrics.Analysis other = maps.get(previous);
                if (map.width() == other.width() && map.height() == other.height()) {
                    distanceSum += LevelMetrics.distance(map, other);
                    pairs++;
                }
            }
        }
        uniqueLayouts = layouts.size();
        comparablePairs = pairs;
        meanTileDistance = pairs == 0 ? null : distanceSum / pairs;
        leniency = leniencySum / levels;
        linearity = linearitySum / levels;
        density = densitySum / levels;
        int known = 0;
        int reproducible = 0;
        long retries = 0;
        long fallbacks = 0;
        for (GenerationStats stats : generation) {
            if (stats.seed() != null) {
                known++;
                retries += stats.retries();
                fallbacks += stats.fallbacks();
                reproducible += stats.reproducible() ? 1 : 0;
            }
        }
        generationLevels = known;
        totalRetries = retries;
        totalFallbacks = fallbacks;
        reproducibleLevels = reproducible;
    }

    void add(MarioResult result) {
        runs++;
        wins += result.getGameStatus() == GameStatus.WIN ? 1 : 0;
        losses += result.getGameStatus() == GameStatus.LOSE ? 1 : 0;
        timeouts += result.getGameStatus() == GameStatus.TIME_OUT ? 1 : 0;
        completion += completionPercent(result);
    }

    static double completionPercent(MarioResult result) {
        return Math.max(0, Math.min(100, result.getCompletionPercentage() * 100.0));
    }

    double winRate() {
        return runs == 0 ? 0 : 100.0 * wins / runs;
    }

    double meanCompletion() {
        return runs == 0 ? 0 : completion / runs;
    }

    void write(Writer output, String dataset) throws IOException {
        Csv.row(output, "dataset", "levels", "runs", "wins", "losses", "timeouts", "win_rate_pct",
                "mean_completion_pct", "static_pass_rate_pct", "measured_static_pass_rate_pct",
                "mean_leniency", "mean_linearity", "mean_density", "unique_layouts", "unique_layout_ratio",
                "comparable_pairs", "mean_pairwise_tile_distance", "generation_stats_levels",
                "total_retries", "mean_retries", "total_fallbacks", "mean_fallbacks",
                "reproducible_levels", "reproducible_rate_pct");
        Csv.row(output, dataset, levels, runs, wins, losses, timeouts, winRate(), meanCompletion(),
                100.0 * staticPasses / levels, 100.0 * measuredStaticPasses / levels,
                leniency, linearity, density, uniqueLayouts, uniqueLayouts / (double) levels,
                comparablePairs, meanTileDistance, generationLevels,
                generationLevels == 0 ? null : totalRetries,
                generationLevels == 0 ? null : totalRetries / (double) generationLevels,
                generationLevels == 0 ? null : totalFallbacks,
                generationLevels == 0 ? null : totalFallbacks / (double) generationLevels,
                generationLevels == 0 ? null : reproducibleLevels,
                generationLevels == 0 ? null : 100.0 * reproducibleLevels / generationLevels);
    }

    void writeMarkdown(Writer output, String dataset) throws IOException {
        output.write("| Metric | Value |\n| --- | --- |\n");
        output.write("| Dataset | " + dataset.replace("|", "\\|").replace('\n', ' ').replace('\r', ' ') + " |\n");
        tableRow(output, "Levels", levels);
        tableRow(output, "Trials", runs);
        tableRow(output, "A* win rate (%)", winRate());
        tableRow(output, "Mean completion (%)", meanCompletion());
        tableRow(output, "Static pass rate, design (%)", 100.0 * staticPasses / levels);
        tableRow(output, "Static pass rate, measured (%)", 100.0 * measuredStaticPasses / levels);
        tableRow(output, "Mean weighted leniency", leniency);
        tableRow(output, "Mean linearity (R-squared)", linearity);
        tableRow(output, "Mean platform density", density);
        tableRow(output, "Unique layouts", uniqueLayouts);
        tableRow(output, "Comparable pairs", comparablePairs);
        tableRow(output, "Mean pairwise tile distance", meanTileDistance);
        tableRow(output, "Maps with verified generation statistics", generationLevels);
        tableRow(output, "Total retries", generationLevels == 0 ? null : totalRetries);
        tableRow(output, "Mean retries per verified map", generationLevels == 0 ? null : totalRetries / (double) generationLevels);
        tableRow(output, "Total flat fallbacks", generationLevels == 0 ? null : totalFallbacks);
        tableRow(output, "Mean flat fallbacks per verified map", generationLevels == 0 ? null : totalFallbacks / (double) generationLevels);
        tableRow(output, "Reproducible verified maps (%)", generationLevels == 0 ? null : 100.0 * reproducibleLevels / generationLevels);
    }

    private static void tableRow(Writer output, String name, Number value) throws IOException {
        String text = value == null ? "N/A" : value instanceof Double
                ? String.format(java.util.Locale.ROOT, "%.6f", value.doubleValue()) : value.toString();
        output.write("| " + name + " | " + text + " |\n");
    }
}
