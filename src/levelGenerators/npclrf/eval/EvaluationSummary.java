package levelGenerators.npclrf.eval;

import java.io.IOException;
import java.io.Writer;
import java.util.List;

import engine.core.MarioResult;
import engine.helper.GameStatus;

/** Average level structure once per map and gameplay results across all trials. */
final class EvaluationSummary {
    static final List<String> COLUMNS = List.of("dataset", "levels", "runs", "win_rate_pct",
            "mean_completion_pct", "mean_leniency", "mean_linearity", "mean_density");

    private final int levels;
    private final double leniency;
    private final double linearity;
    private final double density;
    private long runs;
    private long wins;
    private double completion;

    EvaluationSummary(List<LevelMetrics.Analysis> maps) {
        if (maps.isEmpty()) {
            throw new IllegalArgumentException("Summary needs at least one map.");
        }
        levels = maps.size();
        leniency = maps.stream().mapToDouble(map -> map.metrics().leniency()).average().orElseThrow();
        linearity = maps.stream().mapToDouble(map -> map.metrics().linearity()).average().orElseThrow();
        density = maps.stream().mapToDouble(map -> map.metrics().density()).average().orElseThrow();
    }

    void add(MarioResult result) {
        runs++;
        wins += result.getGameStatus() == GameStatus.WIN ? 1 : 0;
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
        Csv.row(output, COLUMNS.toArray());
        Csv.row(output, dataset, levels, runs, winRate(), meanCompletion(), leniency, linearity, density);
    }
}
