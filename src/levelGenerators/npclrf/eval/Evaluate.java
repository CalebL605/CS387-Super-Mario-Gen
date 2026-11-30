package levelGenerators.npclrf.eval;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.PrintStream;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

import engine.core.MarioGame;
import engine.core.MarioResult;
import levelGenerators.npclrf.PlayabilityChecker;

/** Batch evaluation of saved maps; never changes or filters the input levels. */
public final class Evaluate {
    private static final Pattern NUMBERED_LEVEL = Pattern.compile("lvl-(\\d+)\\.txt");
    private static final String METRIC_VERSION = "npclrf-literature-v2";

    private Evaluate() {}

    public static void main(String[] args) {
        try {
            run(args, System.out, System.err);
        } catch (IllegalArgumentException exception) {
            System.err.println("Invalid input: " + exception.getMessage());
            System.err.println("Use --help for evaluation options.");
            System.exit(2);
        } catch (IOException | RuntimeException exception) {
            System.err.println("Evaluation failed: " + exception.getMessage());
            System.err.println("Any partial output from this run is not a completed experiment.");
            System.exit(1);
        }
    }

    static void run(String[] args, PrintStream output, PrintStream progress) throws IOException {
        Options options = Options.parse(args);
        if (options.help()) {
            printUsage(output);
            return;
        }
        System.setProperty("java.awt.headless", "true");
        List<Path> files = selectFiles(options.levels(), options.limit());
        Path csv = options.out().toAbsolutePath().normalize();
        Path summaryFile = sidecar(csv, ".summary.csv");
        Path summaryTable = sidecar(csv, ".summary.md");
        Path metadataFile = sidecar(csv, ".metadata.txt");
        List<Path> destinations = List.of(csv, summaryFile, summaryTable, metadataFile);
        List<InputLevel> inputs = new ArrayList<>();
        int staticPasses = 0;
        int measuredStaticPasses = 0;
        // Validate every input before opening/truncating output files or running simulations.
        for (Path file : files) {
            for (Path destination : destinations) {
                if (file.equals(destination)
                        || Files.exists(destination) && Files.isSameFile(file, destination)) {
                    throw new IllegalArgumentException("An output would overwrite an input level: " + file);
                }
            }
            LevelMetrics.Analysis map;
            try {
                map = LevelMetrics.analyze(Files.readString(file, StandardCharsets.UTF_8));
            } catch (IllegalArgumentException exception) {
                throw new IllegalArgumentException(file + ": " + exception.getMessage(), exception);
            }
            PlayabilityChecker.Result design = PlayabilityChecker.check(map.map());
            PlayabilityChecker.Result measured = PlayabilityChecker.check(map.map(), 0);
            GenerationStats generation = GenerationStats.verify(file, map, options.seed());
            staticPasses += design.playable() ? 1 : 0;
            measuredStaticPasses += measured.playable() ? 1 : 0;
            inputs.add(new InputLevel(file, map, sha256(map.map()), design, measured, generation));
        }
        for (Path destination : destinations) {
            if (Files.isDirectory(destination)) {
                throw new IllegalArgumentException("An output path is a directory: " + destination);
            }
        }
        EvaluationSummary summary = new EvaluationSummary(
                inputs.stream().map(InputLevel::map).toList(), staticPasses, measuredStaticPasses,
                inputs.stream().map(InputLevel::generation).toList());
        Files.createDirectories(csv.getParent());
        String dataset = datasetName(options.levels());
        Instant started = Instant.now();
        // Mark the run incomplete until both CSVs have closed successfully.
        writeMetadata(metadataFile, options, inputs, started, null);
        long completed = 0;
        long total = (long) inputs.size() * options.runs();
        try (BufferedWriter writer = Files.newBufferedWriter(csv, StandardCharsets.UTF_8)) {
            Csv.row(writer, "dataset", "level", "map_sha256", "trial", "width", "height",
                    "status", "completion_pct", "remaining_time_s", "wall_time_s", "coins", "kills",
                    "jumps", "hurts", "static_pass", "static_fail_column", "static_reason",
                    "measured_static_pass", "enemies", "gap_columns", "surface_height_stddev",
                    "leniency", "linearity", "density", "gap_count", "mean_gap_width", "powerups",
                    "ordinary_enemies", "cannons", "flower_pipes", "terrain_occupancy",
                    "generation_seed", "generation_retries", "generation_fallbacks", "reproducible");
            for (InputLevel input : inputs) {
                for (int trial = 0; trial < options.runs(); trial++) {
                    long start = System.nanoTime();
                    MarioResult result;
                    try {
                        result = new MarioGame().runGame(new agents.robinBaumgarten.Agent(),
                                input.map().map(), options.time(), options.marioState(), false, 0);
                    } catch (RuntimeException exception) {
                        throw new IOException("Simulation failed for " + input.path() + " trial " + (trial + 1)
                                + ": " + exception.getMessage(), exception);
                    }
                    double elapsed = (System.nanoTime() - start) / 1_000_000_000.0;
                    LevelMetrics.Metrics metrics = input.map().metrics();
                    Csv.row(writer, dataset, input.path().getFileName(), input.sha256(), trial + 1,
                            input.map().width(), input.map().height(), result.getGameStatus(),
                            EvaluationSummary.completionPercent(result), result.getRemainingTime() / 1000.0,
                            elapsed, result.getCurrentCoins(), result.getKillsTotal(), result.getNumJumps(),
                            result.getMarioNumHurts(), input.design().playable(), input.design().failColumn(),
                            input.design().reason(), input.measured().playable(), metrics.enemies(),
                            metrics.gapColumns(), metrics.surfaceHeightStddev(), metrics.leniency(),
                            metrics.linearity(), metrics.density(), metrics.gapCount(), metrics.meanGapWidth(),
                            metrics.powerups(), metrics.ordinaryEnemies(), metrics.cannons(), metrics.flowerPipes(),
                            metrics.terrainOccupancy(), input.generation().seed(), input.generation().retries(),
                            input.generation().fallbacks(), input.generation().reproducible());
                    writer.flush(); // Keep completed trials available if a later simulation fails.
                    summary.add(result);
                    completed++;
                    progress.printf(Locale.ROOT, "[%d/%d] %s trial %d: %s, %.1f%%, %.2fs%n",
                            completed, total, input.path().getFileName(), trial + 1,
                            result.getGameStatus(), EvaluationSummary.completionPercent(result), elapsed);
                }
            }
        }
        try (BufferedWriter writer = Files.newBufferedWriter(summaryFile, StandardCharsets.UTF_8)) {
            summary.write(writer, dataset);
        }
        try (BufferedWriter writer = Files.newBufferedWriter(summaryTable, StandardCharsets.UTF_8)) {
            summary.writeMarkdown(writer, dataset);
        }
        writeMetadata(metadataFile, options, inputs, started, Instant.now());
        output.printf(Locale.ROOT, "%s: %d levels, %d runs, %.1f%% wins, %.1f%% mean completion%n",
                dataset, inputs.size(), completed, summary.winRate(), summary.meanCompletion());
        output.printf("Trials: %s%nSummary: %s%nTable: %s%nMetadata: %s%n", csv, summaryFile, summaryTable, metadataFile);
    }

    record Options(Path levels, Path out, int runs, int time, int marioState, int limit, Long seed, boolean help) {
        static Options parse(String[] args) {
            Path levels = Path.of("levels", "npclrf");
            Path out = Path.of("results", "npclrf.csv");
            int runs = 1;
            int time = 60;
            int marioState = 0;
            int limit = Integer.MAX_VALUE;
            Long seed = null;
            for (int index = 0; index < args.length; index++) {
                String option = args[index];
                if (option.equals("--help") || option.equals("-h")) {
                    return new Options(levels, out, runs, time, marioState, limit, seed, true);
                }
                if (!List.of("--levels", "--out", "--runs", "--time", "--mario-state", "--limit", "--seed").contains(option)) {
                    throw new IllegalArgumentException("Unknown option " + option);
                }
                if (++index >= args.length || args[index].isBlank() || args[index].startsWith("--")) {
                    throw new IllegalArgumentException("Missing value for " + option);
                }
                String value = args[index];
                switch (option) {
                    case "--levels" -> levels = Path.of(value);
                    case "--out" -> out = Path.of(value);
                    case "--runs" -> runs = positive(value, option);
                    case "--time" -> time = positive(value, option);
                    case "--limit" -> limit = positive(value, option);
                    case "--seed" -> seed = Long.parseLong(value);
                    case "--mario-state" -> {
                        marioState = Integer.parseInt(value);
                        if (marioState < 0 || marioState > 2) {
                            throw new IllegalArgumentException("--mario-state must be 0, 1, or 2.");
                        }
                    }
                    default -> throw new AssertionError(option);
                }
            }
            if (time > Integer.MAX_VALUE / 1000) {
                throw new IllegalArgumentException("--time is too large for the engine's millisecond clock.");
            }
            if (out.getFileName() == null || !out.getFileName().toString().endsWith(".csv")) {
                throw new IllegalArgumentException("--out must name a .csv file.");
            }
            return new Options(levels, out, runs, time, marioState, limit, seed, false);
        }

        private static int positive(String value, String option) {
            int result = Integer.parseInt(value);
            if (result < 1) {
                throw new IllegalArgumentException(option + " must be at least 1.");
            }
            return result;
        }
    }

    static List<Path> selectFiles(Path source, int limit) throws IOException {
        Path path = source.toAbsolutePath().normalize();
        List<Path> files;
        if (Files.isDirectory(path)) {
            try (var stream = Files.list(path)) {
                files = stream.filter(Files::isRegularFile)
                        .filter(file -> file.getFileName().toString().endsWith(".txt"))
                        .sorted(LEVEL_ORDER).limit(limit).toList();
            }
        } else if (Files.isRegularFile(path) && path.getFileName().toString().endsWith(".txt")) {
            files = List.of(path);
        } else {
            throw new IllegalArgumentException("--levels must be a level directory or a .txt file: " + path);
        }
        if (files.isEmpty()) {
            throw new IllegalArgumentException("No .txt levels found in " + path);
        }
        return files;
    }

    // Numbered lvl-N.txt files first in numeric order, then other names in lexical order.
    private static final Comparator<Path> LEVEL_ORDER = (first, second) -> {
        String firstName = first.getFileName().toString();
        String secondName = second.getFileName().toString();
        var firstMatch = NUMBERED_LEVEL.matcher(firstName);
        var secondMatch = NUMBERED_LEVEL.matcher(secondName);
        boolean firstNumbered = firstMatch.matches();
        boolean secondNumbered = secondMatch.matches();
        if (firstNumbered != secondNumbered) {
            return firstNumbered ? -1 : 1;
        }
        if (firstNumbered) {
            int comparison = new BigInteger(firstMatch.group(1)).compareTo(new BigInteger(secondMatch.group(1)));
            if (comparison != 0) {
                return comparison;
            }
        }
        return firstName.compareTo(secondName);
    };

    private record InputLevel(Path path, LevelMetrics.Analysis map, String sha256,
            PlayabilityChecker.Result design, PlayabilityChecker.Result measured, GenerationStats generation) {}

    private static Path sidecar(Path csv, String suffix) {
        String name = csv.getFileName().toString();
        return csv.resolveSibling(name.substring(0, name.length() - 4) + suffix);
    }

    private static String datasetName(Path path) {
        Path absolute = path.toAbsolutePath().normalize();
        Path directory = Files.isDirectory(absolute) ? absolute : absolute.getParent();
        return directory.getFileName() == null ? directory.toString() : directory.getFileName().toString();
    }

    private static String sha256(String map) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(map.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new AssertionError("Java must support SHA-256", exception);
        }
    }

    private static void writeMetadata(Path file, Options options, List<InputLevel> inputs,
            Instant started, Instant finished) throws IOException {
        String metadata = "completed=" + (finished != null) + "\n"
                + "started_utc=" + started + "\n"
                + "finished_utc=" + (finished == null ? "" : finished) + "\n"
                + "metric_version=" + METRIC_VERSION + "\n"
                + "generation_first_seed=" + (options.seed() == null ? "unavailable" : options.seed()) + "\n"
                + "generation_stats=regenerated twice and matched to input before attribution, when --seed is supplied\n"
                + "agent=agents.robinBaumgarten.Agent\n"
                + "agent_step_budget_ms=" + MarioGame.maxTime + "\n"
                + "game_time_seconds=" + options.time() + "\n"
                + "mario_state=" + options.marioState() + "\n"
                + "visuals=false\n"
                + "runs_per_level=" + options.runs() + "\n"
                + "selected_levels=" + inputs.size() + "\n"
                + "levels_source=" + options.levels().toAbsolutePath().normalize() + "\n"
                + "java_runtime=" + System.getProperty("java.runtime.version") + "\n"
                + "java_vendor=" + System.getProperty("java.vendor") + "\n"
                + "os=" + System.getProperty("os.name") + " " + System.getProperty("os.version") + "\n"
                + "architecture=" + System.getProperty("os.arch") + "\n"
                + "available_processors=" + Runtime.getRuntime().availableProcessors() + "\n"
                + "map_sha256=SHA-256 of UTF-8 text with LF and exactly one trailing newline\n"
                + "note=Agent results and timings may vary between runs and machines.\n";
        Files.writeString(file, metadata, StandardCharsets.UTF_8);
    }

    private static void printUsage(PrintStream output) {
        output.print("""
                Usage: java -cp out levelGenerators.npclrf.eval.Evaluate [options]

                  --levels <path>     Directory of .txt levels or one .txt file (default levels/npclrf)
                  --out <file.csv>    Trial CSV (default results/npclrf.csv)
                  --runs <int>        Trials per level, at least 1 (default 1)
                  --time <int>        Positive game-clock seconds per trial (default 60)
                  --mario-state <int> 0 small, 1 large, 2 fire (default 0)
                  --limit <int>       Evaluate only the first N files (default all)
                  --seed <long>       NPCLRF seed of lvl-1.txt; verify regeneration and include retry/fallback counts
                  --help, -h          Show this help

                Runs sequentially without graphics; each trial gets a fresh game and A* agent.
                Numbered lvl-N.txt files sort numerically; other .txt names follow alphabetically.
                Directory searches are not recursive. All inputs are validated before output begins.
                Also writes <stem>.summary.csv, <stem>.summary.md, and <stem>.metadata.txt.
                With --seed S, lvl-N.txt must reproduce from seed S+N-1. Unavailable counts stay blank.
                Existing output files are overwritten. A loss or timeout is a valid result, not an error.
                Exit status: 0 success, 2 invalid input/options, 1 I/O or simulation failure.
                See README.md for metric definitions and interpretation.
                """);
    }
}
