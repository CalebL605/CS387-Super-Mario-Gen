package levelGenerators.npclrf.eval;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;


/** Small known-answer fixtures and real headless trials, without external test dependencies. */
public final class EvaluationSpotCheck {
    private static final String FLAT = "--------\nM------F\nXXXXXXXX\nXXXXXXXX\n";
    private static int checks;

    private EvaluationSpotCheck() {}

    public static void main(String[] args) throws Exception {
        metrics();
        csv();
        options();
        baselineCompatibility();
        filesAndTrials();
        System.out.printf("All %d evaluation checks pass.%n", checks);
    }

    private static void metrics() {
        LevelMetrics.Analysis flat = LevelMetrics.analyze(FLAT);
        near(flat.metrics().leniency(), 0, "flat leniency has no weighted objects");
        near(flat.metrics().linearity(), 1, "flat linearity");
        near(flat.metrics().density(), 1, "flat has one standing height per column");

        var gap = LevelMetrics.analyze("--------\nM------F\nXXX--XXX\nXXX--XXX\n");
        near(gap.metrics().leniency(), -2.5 / 8, "gap penalty includes gap object and average width");
        near(gap.metrics().density(), 0.75, "gap platform density");
        near(gap.metrics().linearity(), 1, "gaps excluded from surface variance");

        var enemy = LevelMetrics.analyze(FLAT.replace("M------F", "M-E----F"));
        var alias = LevelMetrics.analyze(FLAT.replace("M------F", "M-g----F"));
        near(enemy.metrics().leniency(), -1.0 / 8, "published enemy weight divided by width");
        near(alias.metrics().leniency(), enemy.metrics().leniency(), "enemy aliases have identical metrics");
        require(LevelMetrics.analyze(FLAT.replace("\n", "\r\n")).map().equals(flat.map()),
                "CRLF input normalization");
        var platform = LevelMetrics.analyze("--------\nM------F\nXXX%-XXX\nXXX--XXX\n");
        near(platform.metrics().density(), 0.875, "one-way platform supports a column");
        var background = LevelMetrics.analyze("--------\nM------F\nXXX|-XXX\nXXX--XXX\n");
        near(background.metrics().density(), 0.75, "platform background does not support Mario");
        var pipe = LevelMetrics.analyze("--------\nM-Tt---F\nXXttXXXX\nXXXXXXXX\n");
        near(pipe.metrics().leniency(), -0.5 / 8, "published piranha weight counted once");
        var cannon = LevelMetrics.analyze("--*-----\nM-*----F\nXX*XXXXX\nXXXXXXXX\n");
        near(cannon.metrics().leniency(), -0.5 / 8, "published cannon weight counted once");
        var reward = LevelMetrics.analyze(FLAT.replace("M------F", "M-@----F"));
        near(reward.metrics().leniency(), 1.0 / 8, "published power-up weight");
        var stacked = LevelMetrics.analyze("--------\nM------F\n--%%----\n--------\nXXXXXXXX\nXXXXXXXX\n");
        near(stacked.metrics().density(), 1.25, "overhead platforms add standing heights above ground");
        near(LevelMetrics.analyze("--------\nM------F\nXXXXXXXX\n").metrics().density(),
                flat.metrics().density(), "density independent of ground thickness");
        var slope = LevelMetrics.analyze("M------F\n%-------\n-%------\n--%-----\n---%----\n----%---\n-----%--\n--------\n");
        near(slope.metrics().linearity(), 1, "sloped straight line has perfect R-squared");
        var zigzag = LevelMetrics.analyze("M------F\n--------\n%-%-----\n--------\n-%-%----\n--------\n");
        near(zigzag.metrics().linearity(), 0.2, "known nonlinear endpoints R-squared");
        var twoGaps = LevelMetrics.analyze("----------\nM--------F\nXX-XX---XX\nXX-XX---XX\n");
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
        var first = LevelMetrics.analyze(FLAT);
        var second = LevelMetrics.analyze(FLAT.replace("M------F", "M-E----F"));
        EvaluationSummary summary = new EvaluationSummary(List.of(first, second));
        StringWriter output = new StringWriter();
        summary.write(output, "fixture");
        require(output.toString().split("\n")[0].split(",").length == 8, "summary has only comparison columns");
        require(field(output.toString(), "levels").equals("2"), "summary counts maps once");
        near(Double.parseDouble(field(output.toString(), "mean_leniency")), -0.0625, "structural mean across maps");
    }

    private static void options() {
        var defaults = Evaluate.Options.parse(new String[0]);
        require(defaults.runs() == 1 && defaults.time() == 60 && defaults.marioState() == 0,
                "evaluation defaults");
        for (String[] invalid : List.of(new String[]{"--runs", "0"}, new String[]{"--time", "-1"},
                new String[]{"--time", "2147484"}, new String[]{"--mario-state", "3"},
                new String[]{"--limit", "0"}, new String[]{"--levels"}, new String[]{"--unknown"},
                new String[]{"--out", "results.txt"})) {
            reject(() -> Evaluate.Options.parse(invalid), "invalid options rejected");
        }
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
                    require(fields.length == 11 && fields[6].equals("WIN"),
                            "real headless flat-level trial wins");
                }
                String summary = Files.readAllLines(directory.resolve("smoke.summary.csv")).get(1);
                require(summary.startsWith("levels,2,4,100.000000,"), "summary aggregates all trials");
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
