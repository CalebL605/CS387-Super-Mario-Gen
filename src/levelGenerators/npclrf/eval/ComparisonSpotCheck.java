package levelGenerators.npclrf.eval;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;

/** Known CSV fixtures verify comparison arithmetic and refusal of incomplete/incompatible inputs. */
public final class ComparisonSpotCheck {
    private static int checks;

    private ComparisonSpotCheck() {}

    public static void main(String[] args) throws Exception {
        Path directory = Files.createTempDirectory("npclrf-compare-check-");
        try (PrintStream quiet = new PrintStream(new ByteArrayOutputStream())) {
            Path summary = directory.resolve("fixture.summary.csv");
            try (Writer writer = Files.newBufferedWriter(summary, StandardCharsets.UTF_8)) {
                Csv.row(writer, "dataset", "levels", "runs", "wins", "losses", "timeouts", "win_rate_pct",
                        "mean_completion_pct", "static_pass_rate_pct", "measured_static_pass_rate_pct",
                        "mean_leniency", "mean_linearity", "mean_density", "unique_layouts", "unique_layout_ratio",
                        "comparable_pairs", "mean_pairwise_tile_distance", "generation_stats_levels",
                        "total_retries", "mean_retries", "total_fallbacks", "mean_fallbacks", "reproducible_levels", "reproducible_rate_pct");
                Csv.row(writer, "fixture", 2, 2, 1, 1, 0, 50.0, 75.0, 50.0, 100.0, -0.25, 0.5, 1.25,
                        2, 1.0, 1, 0.1, 0, null, null, null, null, null, null);
            }
            try (Writer writer = Files.newBufferedWriter(directory.resolve("fixture.csv"), StandardCharsets.UTF_8)) {
                Csv.row(writer, "dataset", "level", "map_sha256", "trial", "status", "completion_pct", "leniency", "linearity", "density");
                Csv.row(writer, "fixture", "map,one.txt", "hash-1", 1, "WIN", 100.0, -0.5, 1.0, 1.5);
                Csv.row(writer, "fixture", "two.txt", "hash-2", 1, "LOSE", 50.0, 0.0, 0.0, 1.0);
            }
            String metadata = "completed=true\nmetric_version=npclrf-literature-v2\nagent=agents.robinBaumgarten.Agent\n"
                    + "agent_step_budget_ms=40\ngame_time_seconds=60\nmario_state=0\nvisuals=false\nruns_per_level=1\n";
            Path metadataPath = directory.resolve("fixture.metadata.txt");
            Files.writeString(metadataPath, metadata, StandardCharsets.UTF_8);
            Path output = directory.resolve("tables");
            Compare.run(new String[]{"--out", output.toString(), summary.toString()}, quiet);
            var comparison = Compare.readCsv(output.resolve("comparison.csv"));
            require(comparison.size() == 2 && comparison.get(1).get(6).equals("50.000000"), "combined CSV preserves summary");
            require(comparison.get(1).subList(24, 27).equals(List.of("1", "0", "1")), "per-map outcomes distinguish distinct maps from trials");
            String markdown = Files.readString(output.resolve("comparison.md"));
            require(markdown.contains("| fixture | 2 | 2 | 50.00 | 75.00 | -0.2500 | 0.5000 | 1.2500 |"),
                    "comparison table has known means and rates");
            require(markdown.contains("small Mario"), "settings use a readable Mario state");
            var trials = Compare.readCsv(output.resolve("trial-summary.csv"));
            require(trials.get(1).equals(List.of("fixture", "1", "2", "1", "50.000000", "75.000000")),
                    "per-trial aggregation includes wins and losses");
            byte[] first = Files.readAllBytes(output.resolve("comparison.md"));
            Compare.run(new String[]{"--out", output.toString(), summary.toString()}, quiet);
            require(java.util.Arrays.equals(first, Files.readAllBytes(output.resolve("comparison.md"))), "table rebuild is deterministic");
            Files.writeString(metadataPath, metadata.replace("completed=true", "completed=false"));
            reject(() -> Compare.run(new String[]{"--out", output.toString(), summary.toString()}, quiet), "incomplete evaluation rejected");
            require(java.util.Arrays.equals(first, Files.readAllBytes(output.resolve("comparison.md"))), "invalid input preserves existing table");
            Files.writeString(metadataPath, metadata, StandardCharsets.UTF_8);
            String source = Files.readString(summary);
            Files.writeString(summary, source.replace(",50.000000,75.000000,", ",60.000000,75.000000,"));
            reject(() -> Compare.run(new String[]{"--out", output.toString(), summary.toString()}, quiet), "wrong summary rate rejected");
            Files.writeString(summary, source, StandardCharsets.UTF_8);
            reject(() -> Compare.run(new String[]{summary.toString(), summary.toString()}, quiet), "duplicate dataset rejected");
            Files.writeString(metadataPath, metadata.replace("runs_per_level=1", "runs_per_level=2"), StandardCharsets.UTF_8);
            Files.writeString(summary, source.replace("fixture,2,2,1,1,0,", "fixture,2,4,2,2,0,"), StandardCharsets.UTF_8);
            try (Writer writer = Files.newBufferedWriter(directory.resolve("fixture.csv"), StandardCharsets.UTF_8,
                    java.nio.file.StandardOpenOption.APPEND)) {
                Csv.row(writer, "fixture", "map,one.txt", "hash-1", 2, "LOSE", 50.0, -0.5, 1.0, 1.5);
                Csv.row(writer, "fixture", "two.txt", "hash-2", 2, "WIN", 100.0, 0.0, 0.0, 1.0);
            }
            Compare.run(new String[]{"--out", output.toString(), summary.toString()}, quiet);
            comparison = Compare.readCsv(output.resolve("comparison.csv"));
            require(comparison.get(1).subList(24, 27).equals(List.of("0", "2", "0")),
                    "opposite outcomes expose mixed maps even when trial win rates agree");
            require(Compare.readCsv(output.resolve("trial-summary.csv")).size() == 3,
                    "repeat trials produce separate trial summaries");
            Path quoted = directory.resolve("quoted.csv");
            Files.writeString(quoted, "name,value\r\n\"a,\"\"b\"\"\nnext\",\r\n", StandardCharsets.UTF_8);
            var parsed = Compare.readCsv(quoted);
            require(parsed.get(1).equals(List.of("a,\"b\"\nnext", "")), "CSV reader handles escaped quotes, embedded newline, CRLF and blank");
            Files.writeString(quoted, "x\n\"unfinished", StandardCharsets.UTF_8);
            reject(() -> Compare.readCsv(quoted), "unclosed CSV quote rejected");
            Files.writeString(quoted, "x\n\"closed\"junk", StandardCharsets.UTF_8);
            reject(() -> Compare.readCsv(quoted), "text after a closing quote rejected");
        } finally {
            try (var paths = Files.walk(directory)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                    Files.delete(path);
                }
            }
        }
        System.out.printf("All %d comparison checks pass.%n", checks);
    }

    private static void require(boolean result, String message) {
        checks++;
        if (!result) {
            throw new AssertionError(message);
        }
    }

    @FunctionalInterface
    private interface CheckedAction {
        void run() throws Exception;
    }

    private static void reject(CheckedAction action, String message) throws Exception {
        boolean rejected = false;
        try {
            action.run();
        } catch (IllegalArgumentException expected) {
            rejected = true;
        }
        require(rejected, message);
    }
}
