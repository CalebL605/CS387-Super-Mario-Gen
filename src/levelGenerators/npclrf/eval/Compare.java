package levelGenerators.npclrf.eval;

import java.io.IOException;
import java.io.PrintStream;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/** Rebuilds comparison tables from completed Evaluate outputs without running the agent again. */
public final class Compare {
    private static final List<String> SETTINGS = List.of("metric_version", "agent", "agent_step_budget_ms",
            "game_time_seconds", "mario_state", "visuals", "runs_per_level");

    private Compare() {}

    public static void main(String[] args) {
        try {
            run(args, System.out);
        } catch (IllegalArgumentException | IOException exception) {
            System.err.println("Comparison failed: " + exception.getMessage());
            System.exit(1);
        }
    }

    static void run(String[] args, PrintStream output) throws IOException {
        Path directory = Path.of("results").toAbsolutePath().normalize();
        List<Path> paths = new ArrayList<>();
        for (int index = 0; index < args.length; index++) {
            if (args[index].equals("--help") || args[index].equals("-h")) {
                output.println("Usage: java -cp out levelGenerators.npclrf.eval.Compare [--out <directory>] <dataset.summary.csv>...");
                output.println("Requires completed, compatible Evaluate outputs and their trial CSV/metadata sidecars.");
                output.println("Writes comparison.csv, comparison.md, and trial-summary.csv; existing outputs are replaced.");
                return;
            }
            if (args[index].equals("--out")) {
                if (++index == args.length || args[index].isBlank()) {
                    throw new IllegalArgumentException("Missing directory after --out.");
                }
                directory = Path.of(args[index]).toAbsolutePath().normalize();
            } else if (args[index].startsWith("--")) {
                throw new IllegalArgumentException("Unknown option " + args[index]);
            } else {
                paths.add(Path.of(args[index]).toAbsolutePath().normalize());
            }
        }
        if (paths.isEmpty()) {
            throw new IllegalArgumentException("Supply at least one dataset.summary.csv file; use --help for usage.");
        }
        List<Dataset> datasets = new ArrayList<>();
        Set<String> names = new HashSet<>();
        List<Path> inputs = new ArrayList<>();
        for (Path path : paths) {
            Dataset dataset = load(path);
            if (!names.add(dataset.summary().get("dataset"))) {
                throw new IllegalArgumentException("Duplicate dataset label: " + dataset.summary().get("dataset"));
            }
            if (!datasets.isEmpty()) {
                if (!dataset.header().equals(datasets.get(0).header())) {
                    throw new IllegalArgumentException("Summary schemas differ: " + path);
                }
                for (String setting : SETTINGS) {
                    if (!dataset.settings().get(setting).equals(datasets.get(0).settings().get(setting))) {
                        throw new IllegalArgumentException("Evaluation setting differs: " + setting + " in " + path);
                    }
                }
            }
            datasets.add(dataset);
            inputs.add(path);
            inputs.add(sibling(path, ".csv"));
            inputs.add(sibling(path, ".metadata.txt"));
        }
        List<Path> outputs = List.of(directory.resolve("comparison.csv"), directory.resolve("comparison.md"),
                directory.resolve("trial-summary.csv"));
        for (Path destination : outputs) {
            for (Path input : inputs) {
                if (destination.equals(input) || Files.exists(destination) && Files.isSameFile(destination, input)) {
                    throw new IllegalArgumentException("Comparison would overwrite its source: " + input);
                }
            }
        }
        Files.createDirectories(directory);
        try (Writer writer = Files.newBufferedWriter(outputs.get(0), StandardCharsets.UTF_8)) {
            List<String> header = new ArrayList<>(datasets.get(0).header());
            header.addAll(List.of("maps_won_every_trial", "maps_won_some_trials", "maps_won_no_trials"));
            Csv.row(writer, header.toArray());
            for (Dataset dataset : datasets) {
                List<Object> values = new ArrayList<>(dataset.header().stream().map(dataset.summary()::get).toList());
                values.addAll(List.of(dataset.alwaysWon(), dataset.mixed(), dataset.neverWon()));
                Csv.row(writer, values.toArray());
            }
        }
        try (Writer writer = Files.newBufferedWriter(outputs.get(2), StandardCharsets.UTF_8)) {
            Csv.row(writer, "dataset", "trial", "levels", "wins", "win_rate_pct", "mean_completion_pct");
            for (Dataset dataset : datasets) {
                for (var entry : dataset.trials().entrySet()) {
                    Trial trial = entry.getValue();
                    Csv.row(writer, dataset.summary().get("dataset"), entry.getKey(), trial.levels, trial.wins,
                            100.0 * trial.wins / trial.levels, trial.completion / trial.levels);
                }
            }
        }
        try (Writer writer = Files.newBufferedWriter(outputs.get(1), StandardCharsets.UTF_8)) {
            writeMarkdown(writer, datasets);
        }
        output.printf("Compared %d datasets; trial totals and structural means match the summaries.%n", datasets.size());
        for (Path path : outputs) {
            output.println(path);
        }
    }

    private record Dataset(List<String> header, Map<String, String> summary, Map<String, String> settings,
            Map<Integer, Trial> trials, long alwaysWon, long mixed, long neverWon) {}

    private static final class Trial {
        int levels;
        int wins;
        double completion;
    }

    private static Dataset load(Path path) throws IOException {
        List<List<String>> table = readCsv(path);
        if (table.size() != 2) {
            throw new IllegalArgumentException("Expected one summary row: " + path);
        }
        Map<String, String> summary = row(table.get(0), table.get(1));
        requireColumns(summary, List.of("dataset", "levels", "runs", "wins", "losses", "timeouts", "win_rate_pct",
                "mean_completion_pct", "mean_leniency", "mean_linearity", "mean_density", "static_pass_rate_pct",
                "measured_static_pass_rate_pct", "unique_layouts", "comparable_pairs", "mean_pairwise_tile_distance"));
        Map<String, String> settings = new HashMap<>();
        for (String line : Files.readAllLines(sibling(path, ".metadata.txt"), StandardCharsets.UTF_8)) {
            int split = line.indexOf('=');
            if (split > 0) {
                settings.put(line.substring(0, split), line.substring(split + 1));
            }
        }
        if (!"true".equals(settings.get("completed"))) {
            throw new IllegalArgumentException("Evaluation is incomplete: " + path);
        }
        if (!"npclrf-literature-v2".equals(settings.get("metric_version"))) {
            throw new IllegalArgumentException("Expected npclrf-literature-v2 metrics: " + path);
        }
        for (String key : SETTINGS) {
            if (!settings.containsKey(key)) {
                throw new IllegalArgumentException("Missing metadata setting " + key + ": " + path);
            }
        }
        int runsPerLevel = Integer.parseInt(settings.get("runs_per_level"));
        if (runsPerLevel < 1) {
            throw new IllegalArgumentException("Invalid runs_per_level: " + path);
        }
        List<List<String>> raw = readCsv(sibling(path, ".csv"));
        requireColumns(row(raw.get(0), raw.get(0)), List.of("dataset", "level", "map_sha256", "trial", "status",
                "completion_pct", "leniency", "linearity", "density"));
        Map<Integer, Trial> trials = new TreeMap<>();
        Set<String> seen = new HashSet<>();
        Map<String, Map<String, String>> levels = new LinkedHashMap<>();
        Map<String, Integer> levelWins = new HashMap<>();
        int wins = 0;
        int losses = 0;
        int timeouts = 0;
        double completion = 0;
        for (int index = 1; index < raw.size(); index++) {
            Map<String, String> entry = row(raw.get(0), raw.get(index));
            int trialNumber = Integer.parseInt(entry.get("trial"));
            String level = entry.get("level");
            if (!summary.get("dataset").equals(entry.get("dataset")) || trialNumber < 1 || trialNumber > runsPerLevel
                    || !seen.add(level + "\n" + trialNumber)) {
                throw new IllegalArgumentException("Invalid or duplicate trial in " + path);
            }
            Map<String, String> previous = levels.putIfAbsent(level, entry);
            if (previous != null) {
                for (String key : List.of("map_sha256", "leniency", "linearity", "density")) {
                    if (!previous.get(key).equals(entry.get(key))) {
                        throw new IllegalArgumentException("Map or metrics changed between trials: " + level);
                    }
                }
            }
            String status = entry.get("status");
            if (!List.of("WIN", "LOSE", "TIME_OUT").contains(status)) {
                throw new IllegalArgumentException("Invalid game status: " + status);
            }
            boolean won = status.equals("WIN");
            levelWins.merge(level, won ? 1 : 0, Integer::sum);
            wins += won ? 1 : 0;
            losses += status.equals("LOSE") ? 1 : 0;
            timeouts += status.equals("TIME_OUT") ? 1 : 0;
            double percent = number(entry, "completion_pct");
            if (percent < 0 || percent > 100) {
                throw new IllegalArgumentException("Completion is outside 0-100: " + level);
            }
            completion += percent;
            Trial trial = trials.computeIfAbsent(trialNumber, ignored -> new Trial());
            trial.levels++;
            trial.wins += won ? 1 : 0;
            trial.completion += percent;
        }
        int count = raw.size() - 1;
        if (count == 0 || count != (long) levels.size() * runsPerLevel) {
            throw new IllegalArgumentException("Missing trials in " + path);
        }
        check(summary, "levels", levels.size());
        check(summary, "runs", count);
        check(summary, "wins", wins);
        check(summary, "losses", losses);
        check(summary, "timeouts", timeouts);
        check(summary, "win_rate_pct", 100.0 * wins / count);
        check(summary, "mean_completion_pct", completion / count);
        for (String metric : List.of("leniency", "linearity", "density")) {
            double mean = levels.values().stream().mapToDouble(entry -> number(entry, metric)).average().orElseThrow();
            check(summary, "mean_" + metric, mean);
        }
        long alwaysWon = levelWins.values().stream().filter(value -> value == runsPerLevel).count();
        long mixed = levelWins.values().stream().filter(value -> value > 0 && value < runsPerLevel).count();
        return new Dataset(table.get(0), summary, settings, trials, alwaysWon, mixed, levels.size() - alwaysWon - mixed);
    }

    private static void check(Map<String, String> summary, String key, double expected) {
        if (Math.abs(number(summary, key) - expected) > 0.00001) {
            throw new IllegalArgumentException("Summary " + key + " does not match the trial CSV.");
        }
    }

    private static double number(Map<String, String> row, String key) {
        String value = row.get(key);
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Missing numeric column " + key);
        }
        double parsed = Double.parseDouble(value);
        if (!Double.isFinite(parsed)) {
            throw new IllegalArgumentException("Nonfinite value in " + key);
        }
        return parsed;
    }

    private static Path sibling(Path summary, String suffix) {
        String name = summary.getFileName().toString();
        if (!name.endsWith(".summary.csv")) {
            throw new IllegalArgumentException("Expected a .summary.csv path: " + summary);
        }
        return summary.resolveSibling(name.substring(0, name.length() - ".summary.csv".length()) + suffix);
    }

    static List<List<String>> readCsv(Path path) throws IOException {
        String text = Files.readString(path, StandardCharsets.UTF_8);
        List<List<String>> result = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean quoted = false;
        boolean afterQuote = false;
        for (int index = 0; index < text.length(); index++) {
            char ch = text.charAt(index);
            if (ch == '"') {
                if (quoted && index + 1 < text.length() && text.charAt(index + 1) == '"') {
                    field.append('"');
                    index++;
                } else {
                    if (quoted) {
                        quoted = false;
                        afterQuote = true;
                    } else if (field.isEmpty() && !afterQuote) {
                        quoted = true;
                    } else {
                        throw new IllegalArgumentException("Unexpected CSV quote in " + path);
                    }
                }
            } else if (!quoted && (ch == ',' || ch == '\n' || ch == '\r')) {
                row.add(field.toString());
                field.setLength(0);
                afterQuote = false;
                if (ch != ',') {
                    if (ch == '\r' && index + 1 < text.length() && text.charAt(index + 1) == '\n') {
                        index++;
                    }
                    result.add(List.copyOf(row));
                    row.clear();
                }
            } else {
                if (afterQuote) {
                    throw new IllegalArgumentException("Unexpected text after CSV quote in " + path);
                }
                field.append(ch);
            }
        }
        if (quoted) {
            throw new IllegalArgumentException("Unclosed CSV quote in " + path);
        }
        if (afterQuote || !row.isEmpty() || !field.isEmpty()) {
            row.add(field.toString());
            result.add(List.copyOf(row));
        }
        if (result.isEmpty()) {
            throw new IllegalArgumentException("Empty CSV: " + path);
        }
        return result;
    }

    private static void requireColumns(Map<String, String> row, List<String> columns) {
        for (String column : columns) {
            if (!row.containsKey(column)) {
                throw new IllegalArgumentException("Missing CSV column " + column);
            }
        }
    }

    private static Map<String, String> row(List<String> header, List<String> values) {
        if (header.size() != values.size() || new HashSet<>(header).size() != header.size()) {
            throw new IllegalArgumentException("CSV column count or headers are invalid.");
        }
        Map<String, String> result = new HashMap<>();
        for (int index = 0; index < header.size(); index++) {
            result.put(header.get(index), values.get(index));
        }
        return result;
    }

    private static void writeMarkdown(Writer writer, List<Dataset> datasets) throws IOException {
        Map<String, String> settings = datasets.get(0).settings();
        writer.write("# Experiment comparison\n\n");
        String mario = Map.of("0", "small Mario", "1", "large Mario", "2", "fire Mario")
                .getOrDefault(settings.get("mario_state"), "Mario state " + settings.get("mario_state"));
        writer.write("Robin Baumgarten A*, " + mario + ", "
                + settings.get("game_time_seconds") + " game-clock seconds, " + settings.get("agent_step_budget_ms")
                + " ms per decision, no graphics; " + settings.get("runs_per_level") + " trials per map.\n\n");
        writer.write("| Dataset | Levels | Trials | A* wins (%) | Mean completion (%) | Leniency | Linearity (R²) | Platform density |\n");
        writer.write("| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |\n");
        for (Dataset dataset : datasets) {
            Map<String, String> summary = dataset.summary();
            writer.write(String.format(Locale.ROOT, "| %s | %s | %s | %.2f | %.2f | %.4f | %.4f | %.4f |%n",
                    label(summary.get("dataset")), summary.get("levels"), summary.get("runs"),
                    number(summary, "win_rate_pct"), number(summary, "mean_completion_pct"),
                    number(summary, "mean_leniency"), number(summary, "mean_linearity"), number(summary, "mean_density")).replace("\r\n", "\n"));
        }
        writer.write("\nStructural means count each map once; win/completion rates include all trials, including losses and timeouts.\n\n");
        writer.write("| Dataset | Static design pass (%) | Static measured pass (%) | Unique maps | Tile distance | Comparable pairs | Mean retries | Mean fallbacks |\n");
        writer.write("| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |\n");
        for (Dataset dataset : datasets) {
            Map<String, String> summary = dataset.summary();
            writer.write("| " + label(summary.get("dataset")) + " | " + display(summary, "static_pass_rate_pct")
                    + " | " + display(summary, "measured_static_pass_rate_pct") + " | " + summary.get("unique_layouts")
                    + " | " + display(summary, "mean_pairwise_tile_distance") + " | " + summary.get("comparable_pairs")
                    + " | " + display(summary, "mean_retries") + " | " + display(summary, "mean_fallbacks") + " |\n");
        }
        writer.write("\nTile distances compare matching-size pairs only. The original levels' variable widths limit their comparable subset.\n");
        writer.write("N/A generation counts are unknown, not zero. Static checks ignore enemies and use conservative jump limits.\n\n");
        writer.write("| Dataset | Trial | Levels | A* wins (%) | Mean completion (%) |\n| --- | ---: | ---: | ---: | ---: |\n");
        for (Dataset dataset : datasets) {
            for (var entry : dataset.trials().entrySet()) {
                Trial trial = entry.getValue();
                writer.write(String.format(Locale.ROOT, "| %s | %d | %d | %.2f | %.2f |%n", label(dataset.summary().get("dataset")),
                        entry.getKey(), trial.levels, 100.0 * trial.wins / trial.levels, trial.completion / trial.levels).replace("\r\n", "\n"));
            }
        }
        writer.write("\nAgent outcomes depend on wall-clock search timing. Repeats reuse the same maps and are not independent level samples.\n");
        writer.write("\n| Dataset | Maps won every trial | Maps won some trials | Maps won no trials |\n| --- | ---: | ---: | ---: |\n");
        for (Dataset dataset : datasets) {
            writer.write("| " + label(dataset.summary().get("dataset")) + " | " + dataset.alwaysWon() + " | "
                    + dataset.mixed() + " | " + dataset.neverWon() + " |\n");
        }
        writer.write("\n");
        writer.write("Metric version: `" + settings.get("metric_version") + "`. See `docs/evaluation.md` for definitions.\n");
    }

    private static String label(String value) {
        return value.replace("|", "\\|").replace('\n', ' ').replace('\r', ' ');
    }

    private static String display(Map<String, String> row, String key) {
        return row.getOrDefault(key, "").isBlank() ? "N/A" : String.format(Locale.ROOT, "%.4f", number(row, key));
    }
}
