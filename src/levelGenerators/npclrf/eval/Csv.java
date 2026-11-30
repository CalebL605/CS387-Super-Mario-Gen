package levelGenerators.npclrf.eval;

import java.io.IOException;
import java.io.Writer;
import java.util.Locale;

/** UTF-8 callers, explicit LF rows, CSV quoting, and locale-independent numbers. */
final class Csv {
    private Csv() {}

    static void row(Writer output, Object... fields) throws IOException {
        for (int index = 0; index < fields.length; index++) {
            if (index > 0) {
                output.write(',');
            }
            Object field = fields[index];
            String value = field == null ? "" : field instanceof Double || field instanceof Float
                    ? String.format(Locale.ROOT, "%.6f", ((Number) field).doubleValue())
                    : field.toString();
            if (value.contains(",") || value.contains("\"") || value.contains("\n") || value.contains("\r")) {
                output.write('"');
                output.write(value.replace("\"", "\"\""));
                output.write('"');
            } else {
                output.write(value);
            }
        }
        output.write('\n');
    }
}
