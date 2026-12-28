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

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.api.diagnostic.DiagnosticContext;
import de.splatgames.aether.datafixers.api.diagnostic.DiagnosticOptions;
import de.splatgames.aether.datafixers.api.diagnostic.MigrationReport;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.fix.DataFix;
import de.splatgames.aether.datafixers.api.fix.DataFixer;
import de.splatgames.aether.datafixers.api.fix.DataFixerContext;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.core.fix.DataFixerBuilder;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Checks that the snapshots of a migration report are written only as far as their maximum length, also for data
 * that is deeply nested or that holds the same array in many places.
 */
@DisplayName("Snapshots of large data")
class SnapshotLimitsTest {

    private static final TypeReference PLAYER = new TypeReference("player");

    private static final DataFix<JsonElement> PASS_THROUGH = new DataFix<>() {
        @Override
        public @NotNull String name() {
            return "pass_through";
        }

        @Override
        public @NotNull DataVersion fromVersion() {
            return new DataVersion(1);
        }

        @Override
        public @NotNull DataVersion toVersion() {
            return new DataVersion(2);
        }

        @Override
        public @NotNull Dynamic<JsonElement> apply(@NotNull final TypeReference type,
                                                   @NotNull final Dynamic<JsonElement> input,
                                                   @NotNull final DataFixerContext context) {
            return input;
        }
    };

    private static MigrationReport migrate(final JsonElement data) {
        return migrate(data, 100);
    }

    private static MigrationReport migrate(final JsonElement data, final int maxSnapshotLength) {
        final DataFixer fixer = new DataFixerBuilder(new DataVersion(2)).addFix(PLAYER, PASS_THROUGH).build();
        final DiagnosticContext context = DiagnosticContext.create(
                DiagnosticOptions.builder().captureSnapshots(true).maxSnapshotLength(maxSnapshotLength).build());
        fixer.update(PLAYER, new Dynamic<>(GsonOps.INSTANCE, data), new DataVersion(1), new DataVersion(2), context);
        return context.getReport();
    }

    @Test
    @DisplayName("a small value is written as compact JSON")
    void smallValue() {
        final JsonObject data = new JsonObject();
        data.addProperty("name", "Bob \"B\"");
        final JsonArray list = new JsonArray();
        list.add(1);
        list.add(true);
        data.add("list", list);

        assertThat(migrate(data).inputSnapshot()).contains("{\"name\":\"Bob \\\"B\\\"\",\"list\":[1,true]}");
    }

    @Test
    @DisplayName("very deeply nested data gives a truncated snapshot instead of a StackOverflowError")
    void veryDeep() {
        JsonElement data = new JsonPrimitive(1);
        for (int i = 0; i < 50_000; i++) {
            final JsonArray array = new JsonArray();
            array.add(data);
            data = array;
        }

        final MigrationReport report = migrate(data);

        assertThat(report.inputSnapshot()).hasValueSatisfying(text -> assertThat(text).endsWith("... (truncated)"));
        assertThat(report.outputSnapshot()).hasValueSatisfying(text -> assertThat(text).hasSizeLessThan(120));
    }

    @Test
    @DisplayName("an array held in many places is written only up to the maximum length")
    void sharedArrays() {
        JsonElement data = new JsonPrimitive("x");
        for (int i = 0; i < 40; i++) {
            final JsonArray array = new JsonArray();
            array.add(data);
            array.add(data);
            data = array;
        }

        assertThat(migrate(data).inputSnapshot())
                .hasValueSatisfying(text -> assertThat(text).hasSizeLessThan(120).endsWith("... (truncated)"));
    }

    @Test
    @DisplayName("data nested 50000 levels deep is written on a thread with a quarter of the usual stack")
    void smallStack() throws Exception {
        JsonElement data = new JsonPrimitive(1);
        for (int i = 0; i < 50_000; i++) {
            final JsonObject object = new JsonObject();
            object.add("k", data);
            data = object;
        }
        final JsonElement deep = data;
        final AtomicReference<Throwable> thrown = new AtomicReference<>();
        final AtomicReference<MigrationReport> report = new AtomicReference<>();
        final Thread thread = new Thread(null, () -> {
            try {
                report.set(migrate(deep, 0));
            } catch (final Throwable t) {
                thrown.set(t);
            }
        }, "small-stack", 256 * 1024);
        thread.start();
        thread.join();

        assertThat(thrown.get()).isNull();
        assertThat(report.get().inputSnapshot()).hasValueSatisfying(text -> assertThat(text)
                .startsWith("{\"k\":{\"k\":").endsWith(":1" + "}".repeat(50_000)).doesNotContain("..."));
    }

    @Test
    @DisplayName("without a limit, a text held in many places ends the snapshot after 1048576 characters")
    void repeatedTextWithoutLimit() {
        final JsonPrimitive text = new JsonPrimitive("x".repeat(1000));
        final JsonArray data = new JsonArray();
        for (int i = 0; i < 200_000; i++) {
            data.add(text);
        }

        final MigrationReport report = migrate(data, 0);

        assertThat(report.inputSnapshot()).hasValueSatisfying(snapshot -> assertThat(snapshot)
                .hasSize(1_048_576 + "... (truncated)".length()).endsWith("xxx... (truncated)"));
    }
}
