/*
 * Copyright (c) 2025 Splatgames.de Software and Contributors
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */

package de.splatgames.aether.datafixers.core.diagnostic;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.api.diagnostic.DiagnosticOptions;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.codec.yaml.snakeyaml.SnakeYamlOps;
import de.splatgames.aether.datafixers.core.fix.DataFixerBuilder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests the text of the snapshots in a migration report.
 */
@DisplayName("Snapshots of a migration report")
class SnapshotFormatTest {

    private static final String JSON = "{\"a\":1,\"b\":{\"c\":[2.5,true,null,\"x\\ny\"]},\"e\":{},\"f\":[]}";

    private static final String PRETTY = """
            {
              "a": 1,
              "b": {
                "c": [
                  2.5,
                  true,
                  null,
                  "x\\ny"
                ]
              },
              "e": {},
              "f": []
            }""";

    @Test
    @DisplayName("are printed over several lines with prettyPrintSnapshots")
    void prettyPrinted() {
        assertThat(snapshot(json(JSON), true, 0)).isEqualTo(PRETTY);
        assertThat(snapshot(json(JSON), true, 10_000)).isEqualTo(PRETTY);
    }

    @Test
    @DisplayName("stay in one line without prettyPrintSnapshots")
    void compact() {
        assertThat(snapshot(json(JSON), false, 0)).isEqualTo(JSON);
    }

    @Test
    @DisplayName("look the same for another data format")
    void otherFormat() {
        final Map<String, Object> inner = new LinkedHashMap<>();
        inner.put("c", List.of(true, "x\ny"));
        final Map<String, Object> data = new LinkedHashMap<>();
        data.put("a", 1);
        data.put("b", inner);

        assertThat(snapshot(new Dynamic<>(SnakeYamlOps.INSTANCE, (Object) data), true, 0)).isEqualTo("""
                {
                  "a": 1,
                  "b": {
                    "c": [
                      true,
                      "x\\ny"
                    ]
                  }
                }""");
    }

    @Test
    @DisplayName("write a date, binary data and numbers that JSON has not as text, so that they stay JSON")
    void leavesThatJsonHasNot() {
        final Map<String, Object> data = new LinkedHashMap<>();
        data.put("day", new java.util.Date(0));
        data.put("bytes", new byte[] {1, 2, 3});
        data.put("nan", Double.NaN);
        data.put("inf", Double.NEGATIVE_INFINITY);
        data.put("big", new java.math.BigDecimal("1E+5"));
        final com.fasterxml.jackson.databind.node.ArrayNode jackson =
                com.fasterxml.jackson.databind.node.JsonNodeFactory.instance.arrayNode()
                        .add(Double.NaN).add(new byte[] {1, 2, 3}).add(7);

        assertThat(snapshot(new Dynamic<>(SnakeYamlOps.INSTANCE, (Object) data), false, 0)).isEqualTo(
                "{\"day\":\"1970-01-01\",\"bytes\":\"AQID\",\"nan\":\"NaN\",\"inf\":\"-Infinity\",\"big\":1E+5}");
        assertThat(snapshot(new Dynamic<>(
                de.splatgames.aether.datafixers.codec.json.jackson.JacksonJsonOps.INSTANCE,
                (com.fasterxml.jackson.databind.JsonNode) jackson), false, 0)).startsWith("[\"NaN\",\"").endsWith(",7]");
    }

    @Test
    @DisplayName("of a value that cannot be printed name its class, and the migration goes on")
    void unprintableValue() {
        final Object broken = new Object() {
            @Override
            public String toString() {
                throw new IllegalStateException("not printable");
            }
        };
        final String text = "\"a value of " + broken.getClass().getName() + "\"";
        final Map<String, Object> data = new LinkedHashMap<>();
        data.put("day", broken);

        assertThat(snapshot(new Dynamic<>(SnakeYamlOps.INSTANCE, (Object) data), true, 0))
                .isEqualTo("{\n  \"day\": " + text + "\n}");
        assertThat(snapshot(new Dynamic<>(SnakeYamlOps.INSTANCE, broken), true, 0)).isEqualTo(text);
        assertThat(snapshot(new Dynamic<>(SnakeYamlOps.INSTANCE, broken), false, 0)).isEqualTo(text);
    }

    @Test
    @DisplayName("are cut at maxSnapshotLength of the printed text")
    void truncated() {
        for (int length = 1; length < PRETTY.length(); length++) {
            assertThat(snapshot(json(JSON), true, length))
                    .isEqualTo(PRETTY.substring(0, length) + "... (truncated)");
        }
        assertThat(snapshot(json(JSON), true, PRETTY.length())).isEqualTo(PRETTY);
    }

    @Test
    @DisplayName("of deeply nested data do not consist of indentation")
    void deeplyNested() {
        final String nested = "[".repeat(200) + "]".repeat(200);

        final String snapshot = snapshot(json(nested), true, 0);

        assertThat(snapshot.replaceAll("\\s", "")).isEqualTo(nested);
        assertThat(snapshot).hasSizeLessThan(20_000);
    }

    @Test
    @DisplayName("stop printing a large document at maxSnapshotLength, in one line and over several lines")
    void largeDocumentStopsAtTheLimit() {
        final AtomicInteger printed = new AtomicInteger();
        final List<Object> large = new ArrayList<>();
        for (int i = 0; i < 100_000; i++) {
            large.add(new Counted(printed));
        }
        final List<Object> deep = deep(large, 100);

        for (final boolean pretty : new boolean[]{false, true}) {
            for (final Object data : List.of(large, deep)) {
                printed.set(0);

                final String snapshot = snapshot(new Dynamic<>(SnakeYamlOps.INSTANCE, data), pretty, 1_000);

                assertThat(snapshot).endsWith("... (truncated)").hasSizeLessThanOrEqualTo(1_000 + 15);
                assertThat(printed.get()).as("pretty " + pretty).isLessThan(1_000);
            }
        }
    }

    @Test
    @DisplayName("of data nested deeper than any stack holds are printed in full, without a StackOverflowError")
    void veryDeepData() {
        final Object data = deep(1, 100_000);

        for (final boolean pretty : new boolean[]{false, true}) {
            final String snapshot = snapshot(new Dynamic<>(SnakeYamlOps.INSTANCE, data), pretty, 0);

            assertThat(snapshot.replaceAll("\\s", "")).as("pretty " + pretty)
                    .isEqualTo("[".repeat(100_000) + "1" + "]".repeat(100_000));
        }
    }

    @Test
    @DisplayName("of deep data are made on a thread with a small stack, in one line and over several lines")
    void smallStack() throws InterruptedException {
        final Object data = deep(1, 5_000);
        final AtomicReference<Throwable> thrown = new AtomicReference<>();
        final List<String> snapshots = new ArrayList<>();

        final Thread thread = new Thread(null, () -> {
            try {
                for (final boolean pretty : new boolean[]{false, true}) {
                    snapshots.add(snapshot(new Dynamic<>(SnakeYamlOps.INSTANCE, data), pretty, 0));
                }
            } catch (final Throwable e) {
                thrown.set(e);
            }
        }, "small-stack", 256L * 1024);
        thread.start();
        thread.join();

        assertThat(thrown.get()).isNull();
        assertThat(snapshots).hasSize(2).allSatisfy(snapshot -> assertThat(snapshot.replaceAll("\\s", ""))
                .isEqualTo("[".repeat(5_000) + "1" + "]".repeat(5_000)));
    }

    @Test
    @DisplayName("of a long text stop at maxSnapshotLength")
    void longText() {
        final String text = "x".repeat(1_000_000);

        for (final boolean pretty : new boolean[]{false, true}) {
            assertThat(snapshot(new Dynamic<>(SnakeYamlOps.INSTANCE, (Object) List.of(text)), pretty, 10))
                    .as("pretty " + pretty).hasSizeLessThanOrEqualTo(10 + 15);
        }
    }

    /**
     * Puts a value into {@code levels} lists.
     */
    private static List<Object> deep(final Object value, final int levels) {
        Object current = value;
        for (int i = 0; i < levels; i++) {
            current = new ArrayList<>(List.of(current));
        }
        @SuppressWarnings("unchecked")
        final List<Object> result = (List<Object>) current;
        return result;
    }

    /**
     * A value that counts how often its text is made.
     */
    private static final class Counted {

        private final AtomicInteger printed;

        Counted(final AtomicInteger printed) {
            this.printed = printed;
        }

        @Override
        public String toString() {
            this.printed.incrementAndGet();
            return "value";
        }
    }

    private static <T> String snapshot(final Dynamic<T> data, final boolean pretty, final int maxLength) {
        final DiagnosticContextImpl context = new DiagnosticContextImpl(DiagnosticOptions.builder()
                .prettyPrintSnapshots(pretty).maxSnapshotLength(maxLength).build());
        new DataFixerBuilder(new DataVersion(2)).build().update(
                new TypeReference("player"), data, new DataVersion(1), new DataVersion(2), context);
        return context.getReport().inputSnapshot().orElseThrow();
    }

    private static Dynamic<JsonElement> json(final String json) {
        return new Dynamic<>(GsonOps.INSTANCE, JsonParser.parseString(json));
    }
}
