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
                Csv.row(writer, EvaluationSummary.COLUMNS.toArray());
                Csv.row(writer, "fixture", 2, 2, 50.0, 75.0, -0.25, 0.5, 1.25);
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
            require(comparison.size() == 2 && comparison.get(1).get(3).equals("50.000000"), "combined CSV preserves summary");
            String markdown = Files.readString(output.resolve("comparison.md"));
            require(markdown.contains("| fixture | 2 | 2 | 50.00 | 75.00 | -0.2500 | 0.5000 | 1.2500 |"),
                    "comparison table has known means and rates");
            require(markdown.contains("small Mario"), "settings use a readable Mario state");
            require(comparison.get(0).equals(EvaluationSummary.COLUMNS), "CSV contains only the main comparison columns");
            require(markdown.lines().filter(line -> line.startsWith("| ---")).count() == 1,
                    "Markdown contains one comparison table");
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
            Files.writeString(summary, source.replace("fixture,2,2,", "fixture,2,4,"), StandardCharsets.UTF_8);
            try (Writer writer = Files.newBufferedWriter(directory.resolve("fixture.csv"), StandardCharsets.UTF_8,
                    java.nio.file.StandardOpenOption.APPEND)) {
                Csv.row(writer, "fixture", "map,one.txt", "hash-1", 2, "LOSE", 50.0, -0.5, 1.0, 1.5);
                Csv.row(writer, "fixture", "two.txt", "hash-2", 2, "WIN", 100.0, 0.0, 0.0, 1.0);
            }
            Compare.run(new String[]{"--out", output.toString(), summary.toString()}, quiet);
            comparison = Compare.readCsv(output.resolve("comparison.csv"));
            require(comparison.get(1).get(2).equals("4") && comparison.get(1).get(3).equals("50.000000"),
                    "repeat trials contribute to the overall win rate");
            require(!Files.exists(output.resolve("trial-summary.csv")), "no extra trial report generated");
            String raw = Files.readString(directory.resolve("fixture.csv"));
            Files.writeString(directory.resolve("fixture.csv"), raw + raw.lines().skip(1).findFirst().orElseThrow() + "\n");
            reject(() -> Compare.run(new String[]{"--out", output.toString(), summary.toString()}, quiet),
                    "duplicate trial rejected");
            Files.writeString(directory.resolve("fixture.csv"), raw);
            Files.writeString(metadataPath, metadata.replace("runs_per_level=1", "runs_per_level=3"));
            reject(() -> Compare.run(new String[]{"--out", output.toString(), summary.toString()}, quiet),
                    "missing trial rejected");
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
