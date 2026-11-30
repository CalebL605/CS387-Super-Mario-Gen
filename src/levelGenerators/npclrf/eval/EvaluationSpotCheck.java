package levelGenerators.npclrf.eval;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

import engine.core.MarioLevelModel;
import engine.core.MarioTimer;
import levelGenerators.npclrf.LevelGenerator;

/** Small known-answer fixtures and real headless trials, without external test dependencies. */
public final class EvaluationSpotCheck {
    private static final String FLAT = "--------\nM------F\nXXXXXXXX\nXXXXXXXX\n";
    private static int checks;

    private EvaluationSpotCheck() {}

    public static void main(String[] args) throws Exception {
        metrics();
        csv();
        options();
        generation();
        baselineCompatibility();
        filesAndTrials();
        System.out.printf("All %d evaluation checks pass.%n", checks);
    }

    private static void metrics() {
        LevelMetrics.Analysis flat = LevelMetrics.analyze(FLAT);
        near(flat.metrics().leniency(), 0, "flat leniency has no weighted objects");
        near(flat.metrics().linearity(), 1, "flat linearity");
        near(flat.metrics().density(), 1, "flat has one standing height per column");
        near(flat.metrics().terrainOccupancy(), 0.5, "terrain occupancy remains a separate diagnostic");
        near(flat.metrics().surfaceHeightStddev(), 0, "flat height variation");
        require(flat.metrics().gapColumns() == 0, "flat has no gaps");

        var gap = LevelMetrics.analyze("--------\nM------F\nXXX--XXX\nXXX--XXX\n");
        require(gap.metrics().gapColumns() == 2, "gap columns counted once each");
        near(gap.metrics().leniency(), -2.5 / 8, "gap penalty includes gap object and average width");
        near(gap.metrics().density(), 0.75, "gap platform density");
        require(gap.metrics().gapCount() == 1, "contiguous gap is one object");
        near(gap.metrics().linearity(), 1, "gaps excluded from surface variance");

        var step = LevelMetrics.analyze("--------\nM-X----F\nXXXXXXXX\nXXXXXXXX\n");
        near(step.metrics().surfaceHeightStddev(), Math.sqrt(7.0 / 64), "known single-step population variance");
        var enemy = LevelMetrics.analyze(FLAT.replace("M------F", "M-E----F"));
        var alias = LevelMetrics.analyze(FLAT.replace("M------F", "M-g----F"));
        require(enemy.metrics().enemies() == 1, "legacy enemy counted");
        near(enemy.metrics().leniency(), -1.0 / 8, "published enemy weight divided by width");
        near(LevelMetrics.distance(enemy, alias), 0, "enemy aliases have identical layouts");
        near(LevelMetrics.distance(flat, enemy), 1.0 / 32, "one-cell tile distance");
        near(LevelMetrics.distance(flat, LevelMetrics.analyze(FLAT.replace("M------F", "-M-----F"))),
                2.0 / 32, "effective Mario start included in variety");
        near(LevelMetrics.distance(flat, LevelMetrics.analyze(FLAT.replace("\n", "\r\n"))),
                0, "CRLF input normalization");
        var platform = LevelMetrics.analyze("--------\nM------F\nXXX%-XXX\nXXX--XXX\n");
        require(platform.metrics().gapColumns() == 1, "one-way platform supports a column");
        var background = LevelMetrics.analyze("--------\nM------F\nXXX|-XXX\nXXX--XXX\n");
        require(background.metrics().gapColumns() == 2, "platform background does not support Mario");
        var pipe = LevelMetrics.analyze("--------\nM-Tt---F\nXXttXXXX\nXXXXXXXX\n");
        require(pipe.metrics().enemies() == 1, "piranha head counted once, not pipe body");
        near(pipe.metrics().leniency(), -0.5 / 8, "published piranha weight counted once");
        var cannon = LevelMetrics.analyze("--*-----\nM-*----F\nXX*XXXXX\nXXXXXXXX\n");
        require(cannon.metrics().enemies() == 1, "cannon head counted once, not cannon body");
        near(cannon.metrics().leniency(), -0.5 / 8, "published cannon weight counted once");
        var reward = LevelMetrics.analyze(FLAT.replace("M------F", "M-@----F"));
        near(reward.metrics().leniency(), 1.0 / 8, "published power-up weight");
        require(reward.metrics().powerups() == 1, "power-up count exposed for audit");
        var stacked = LevelMetrics.analyze("--------\nM------F\n--%%----\n--------\nXXXXXXXX\nXXXXXXXX\n");
        near(stacked.metrics().density(), 1.25, "overhead platforms add standing heights above ground");
        near(LevelMetrics.analyze("--------\nM------F\nXXXXXXXX\n").metrics().density(),
                flat.metrics().density(), "density independent of ground thickness");
        var slope = LevelMetrics.analyze("M------F\n%-------\n-%------\n--%-----\n---%----\n----%---\n-----%--\n--------\n");
        near(slope.metrics().linearity(), 1, "sloped straight line has perfect R-squared");
        require(slope.metrics().surfaceHeightStddev() > 0, "regression differs from constant-height heuristic");
        var zigzag = LevelMetrics.analyze("M------F\n--------\n%-%-----\n--------\n-%-%----\n--------\n");
        near(zigzag.metrics().linearity(), 0.2, "known nonlinear endpoints R-squared");
        var twoGaps = LevelMetrics.analyze("----------\nM--------F\nXX-XX---XX\nXX-XX---XX\n");
        require(twoGaps.metrics().gapCount() == 2, "separate gaps counted separately");
        near(twoGaps.metrics().meanGapWidth(), 2, "average gap width");
        near(twoGaps.metrics().leniency(), -0.3, "multiple-gap weighted leniency");
        reject(() -> LevelMetrics.analyze("----\nXXX\n"), "ragged map rejected");
        reject(() -> LevelMetrics.analyze(FLAT.replace('X', 'z')), "unknown tile rejected");
        reject(() -> LevelMetrics.analyze("F---\nXXXX\n"), "zero-column exit rejected");
    }

    private static void csv() throws Exception {
        Locale previous = Locale.getDefault();
        try {
            Locale.setDefault(Locale.GERMANY);
            StringWriter output = new StringWriter();
            Csv.row(output, "map,\"one\"", 2.5, true, null);
            require(output.toString().equals("\"map,\"\"one\"\"\",2.500000,true,\n"),
                    "CSV escaping, empty values, LF, and locale-independent decimals");
        } finally {
            Locale.setDefault(previous);
        }
        var first = LevelMetrics.analyze(FLAT.replace("M------F", "M-E----F"));
        var second = LevelMetrics.analyze(FLAT.replace("M------F", "M-g----F"));
        EvaluationSummary summary = new EvaluationSummary(List.of(first, second), 2, 2);
        StringWriter output = new StringWriter();
        summary.write(output, "fixture");
        String[] columns = output.toString().split("\n")[1].split(",", -1);
        require(columns[13].equals("1"), "unique layouts collapse tile aliases");
        require(columns[15].equals("1") && columns[16].equals("0.000000"), "pairwise summary distance");
        output = new StringWriter();
        new EvaluationSummary(List.of(first), 1, 1).write(output, "fixture");
        require(field(output.toString(), "mean_pairwise_tile_distance").isEmpty(), "undefined distance is blank, not zero");
        require(field(output.toString(), "mean_retries").isEmpty(), "unavailable retry counts stay blank");
        output = new StringWriter();
        var larger = LevelMetrics.analyze("---------\nM-------F\nXXXXXXXXX\nXXXXXXXXX\n");
        new EvaluationSummary(List.of(first, larger), 2, 2).write(output, "fixture");
        require(field(output.toString(), "mean_pairwise_tile_distance").isEmpty(), "different dimensions excluded from distance");
        summary = new EvaluationSummary(List.of(first, second), 2, 2,
                List.of(new GenerationStats(1L, 2, 1, true), new GenerationStats(2L, 3, 0, true)));
        output = new StringWriter();
        summary.write(output, "fixture");
        require(field(output.toString(), "total_retries").equals("5"), "retry totals count each map once");
        require(field(output.toString(), "mean_retries").equals("2.500000"), "mean retries per verified map");
        require(field(output.toString(), "total_fallbacks").equals("1"), "flat fallback total");
        output = new StringWriter();
        summary.writeMarkdown(output, "fixture");
        require(output.toString().contains("| Total retries | 5 |"), "readable summary includes generation statistics");
    }

    private static void options() {
        var defaults = Evaluate.Options.parse(new String[0]);
        require(defaults.runs() == 1 && defaults.time() == 60 && defaults.marioState() == 0,
                "planned evaluation defaults");
        require(defaults.seed() == null, "baselines do not acquire invented generation counts");
        require(Evaluate.Options.parse(new String[]{"--seed", "-3"}).seed() == -3,
                "signed starting seeds supported");
        for (String[] invalid : List.of(new String[]{"--runs", "0"}, new String[]{"--time", "-1"},
                new String[]{"--time", "2147484"}, new String[]{"--mario-state", "3"},
                new String[]{"--limit", "0"}, new String[]{"--levels"}, new String[]{"--unknown"},
                new String[]{"--out", "results.txt"})) {
            reject(() -> Evaluate.Options.parse(invalid), "invalid options rejected");
        }
    }

    private static void generation() {
        String map = new LevelGenerator(1).getGeneratedLevel(new MarioLevelModel(200, 16), new MarioTimer(100000));
        var saved = LevelMetrics.analyze(map);
        var stats = GenerationStats.verify(Path.of("lvl-1.txt"), saved, 1L);
        require(stats.seed() == 1 && stats.retries() == 0 && stats.fallbacks() == 0 && stats.reproducible(),
                "verified saved map receives its actual generator counts");
        require(GenerationStats.verify(Path.of("lvl-5.txt"), saved, -3L).seed() == 1,
                "seed derives from filename rather than selection position");
        require(GenerationStats.verify(Path.of("original.txt"), saved, null).equals(GenerationStats.UNAVAILABLE),
                "unknown baseline provenance stays unavailable");
        reject(() -> GenerationStats.verify(Path.of("lvl-1.txt"), saved, 2L), "wrong seed rejected");
        reject(() -> GenerationStats.verify(Path.of("other.txt"), saved, 1L), "unnumbered map cannot receive a guessed seed");
        reject(() -> GenerationStats.verify(Path.of("lvl-2.txt"), saved, Long.MAX_VALUE), "seed overflow rejected");
        reject(() -> GenerationStats.verify(Path.of("lvl-1.txt"), LevelMetrics.analyze(map.replace('M', '-')), 1L),
                "edited saved map rejected before generation counts are assigned");
    }

    private static void baselineCompatibility() throws Exception {
        for (String dataset : List.of("original", "notch")) {
            List<Path> files = Evaluate.selectFiles(Path.of("levels", dataset), Integer.MAX_VALUE);
            for (Path file : files) {
                var map = LevelMetrics.analyze(Files.readString(file, StandardCharsets.UTF_8));
                require(Double.isFinite(map.metrics().leniency()) && Double.isFinite(map.metrics().linearity())
                        && Double.isFinite(map.metrics().density()), "finite baseline metrics for " + file);
            }
            System.out.printf("Validated metrics for all %d %s maps.%n", files.size(), dataset);
        }
    }

    private static void filesAndTrials() throws Exception {
        Path directory = Files.createTempDirectory("npclrf-eval-check-");
        try {
            Path levels = Files.createDirectory(directory.resolve("levels"));
            for (String name : List.of("lvl-10.txt", "lvl-2.txt", "lvl-1.txt")) {
                Files.writeString(levels.resolve(name), FLAT, StandardCharsets.UTF_8);
            }
            var selected = Evaluate.selectFiles(levels, 2);
            require(selected.get(0).getFileName().toString().equals("lvl-1.txt")
                    && selected.get(1).getFileName().toString().equals("lvl-2.txt"), "numeric ordering before limit");
            Path csv = directory.resolve("smoke.csv");
            try (PrintStream quiet = new PrintStream(new ByteArrayOutputStream())) {
                Evaluate.run(new String[]{"--levels", levels.toString(), "--out", csv.toString(),
                        "--runs", "2", "--limit", "2"}, quiet, quiet);
                List<String> rows = Files.readAllLines(csv);
                require(rows.size() == 5, "two levels times two trials gives four CSV rows");
                for (String row : rows.subList(1, rows.size())) {
                    String[] fields = row.split(",", -1);
                    require(fields.length == 35 && fields[6].equals("WIN") && fields[14].equals("true"),
                            "real headless flat-level trial wins and passes checker");
                }
                String summary = Files.readAllLines(directory.resolve("smoke.summary.csv")).get(1);
                require(summary.startsWith("levels,2,4,4,0,0,100.000000,"), "summary aggregates all trials");
                require(Files.readString(directory.resolve("smoke.summary.md")).contains("| Mean retries per verified map | N/A |"),
                        "baseline summary table shows unavailable counts explicitly");
                require(Files.readString(directory.resolve("smoke.metadata.txt")).contains("completed=true\n"),
                        "completed experiment marked in metadata");
                String sentinel = "keep existing results";
                Files.writeString(csv, sentinel);
                Files.writeString(levels.resolve("lvl-2.txt"), "---\nXX\n");
                boolean rejected = false;
                try {
                    Evaluate.run(new String[]{"--levels", levels.toString(), "--out", csv.toString()}, quiet, quiet);
                } catch (IllegalArgumentException expected) {
                    rejected = true;
                }
                require(rejected && Files.readString(csv).equals(sentinel), "invalid maps rejected before output truncation");
                Path collision = directory.resolve("run.metadata.txt");
                Files.writeString(collision, FLAT);
                rejected = false;
                try {
                    Evaluate.run(new String[]{"--levels", collision.toString(), "--out",
                            directory.resolve("run.csv").toString()}, quiet, quiet);
                } catch (IllegalArgumentException expected) {
                    rejected = true;
                }
                require(rejected && Files.readString(collision).equals(FLAT), "metadata cannot overwrite a level");
            }
        } finally {
            try (var paths = Files.walk(directory)) {
                for (Path path : paths.sorted(java.util.Comparator.reverseOrder()).toList()) {
                    Files.delete(path);
                }
            }
        }
    }

    private static String field(String csv, String name) {
        String[] rows = csv.split("\n");
        String[] names = rows[0].split(",", -1);
        String[] values = rows[1].split(",", -1);
        for (int index = 0; index < names.length; index++) {
            if (names[index].equals(name)) {
                return values[index];
            }
        }
        throw new AssertionError("Missing CSV column " + name);
    }

    private static void require(boolean condition, String message) {
        checks++;
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static void near(double actual, double expected, String message) {
        require(Math.abs(actual - expected) < 1e-9, message + ": " + actual + " != " + expected);
    }

    private static void reject(Runnable action, String message) {
        boolean rejected = false;
        try {
            action.run();
        } catch (IllegalArgumentException expected) {
            rejected = true;
        }
        require(rejected, message);
    }
}
