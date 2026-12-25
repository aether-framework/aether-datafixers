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
import de.splatgames.aether.datafixers.api.diagnostic.MigrationReport;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.exception.FixException;
import de.splatgames.aether.datafixers.api.fix.DataFix;
import de.splatgames.aether.datafixers.api.fix.DataFixerContext;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.core.fix.DataFixerBuilder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.function.UnaryOperator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Tests the states of a {@link DiagnosticContextImpl} between and after migrations.
 */
@DisplayName("Lifecycle of a DiagnosticContext")
class DiagnosticLifecycleTest {

    private static final TypeReference PLAYER = new TypeReference("player");

    @Test
    @DisplayName("after clear() the context records the next migration only")
    void reusableAfterClear() {
        final DiagnosticContextImpl context = new DiagnosticContextImpl(DiagnosticOptions.defaults());
        migrate(context, 1, 2, data -> data.set("first", data.createInt(1)));
        context.warn("old");
        final MigrationReport first = context.getReport();

        context.clear();

        assertThat(context.isEmpty()).isTrue();
        assertThatThrownBy(context::getReport).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Migration was not started");
        migrate(context, 1, 2, data -> data);
        final MigrationReport second = context.getReport();
        assertThat(second.fixCount()).isEqualTo(1);
        assertThat(second.warnings()).isEmpty();
        assertThat(second.outputSnapshot()).contains("{}");
        assertThat(first.warnings()).containsExactly("old");
        assertThat(first.outputSnapshot().orElseThrow()).contains("first");
    }

    @Test
    @DisplayName("clear() also works before the report was read")
    void clearBeforeTheReportWasRead() {
        final DiagnosticContextImpl context = new DiagnosticContextImpl(DiagnosticOptions.defaults());
        migrate(context, 1, 2, data -> data);

        context.clear();
        migrate(context, 1, 2, data -> data);

        assertThat(context.getReport().fixCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("a second migration without clear() is rejected")
    void secondMigrationWithoutClear() {
        final DiagnosticContextImpl context = new DiagnosticContextImpl(DiagnosticOptions.defaults());
        migrate(context, 1, 2, data -> data);

        assertThatThrownBy(() -> migrate(context, 1, 2, data -> data)).isInstanceOf(IllegalStateException.class);
        context.getReport();
        assertThatThrownBy(() -> migrate(context, 1, 2, data -> data)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("an update between equal versions gives a report without fixes")
    void equalVersions() {
        final DiagnosticContextImpl context = new DiagnosticContextImpl(
                DiagnosticOptions.builder().prettyPrintSnapshots(false).build());

        migrate(context, 2, 2, data -> data);

        final MigrationReport report = context.getReport();
        assertThat(report.type()).isEqualTo(PLAYER);
        assertThat(report.fromVersion()).isEqualTo(new DataVersion(2));
        assertThat(report.toVersion()).isEqualTo(new DataVersion(2));
        assertThat(report.fixExecutions()).isEmpty();
        assertThat(report.warnings()).isEmpty();
        assertThat(report.inputSnapshot()).contains("{}");
        assertThat(report.outputSnapshot()).contains("{}");
    }

    @Test
    @DisplayName("an update between equal versions takes no snapshots if they are off")
    void equalVersionsWithoutSnapshots() {
        final DiagnosticContextImpl context = new DiagnosticContextImpl(DiagnosticOptions.minimal());

        migrate(context, 2, 2, data -> data);

        assertThat(context.getReport().inputSnapshot()).isEmpty();
        assertThat(context.getReport().outputSnapshot()).isEmpty();
    }

    @Test
    @DisplayName("an Error reaches the caller, and the report contains the interrupted fix")
    void errorInAFix() {
        final DiagnosticContextImpl context = new DiagnosticContextImpl(DiagnosticOptions.defaults());
        final Error error = new StackOverflowError("too deep");

        assertThatThrownBy(() -> migrate(context, 1, 2, data -> {
            throw error;
        })).isSameAs(error);

        assertInterruptedFix(context.getReport());
    }

    @Test
    @DisplayName("exceptions are still reported in the same way")
    void exceptionsInAFix() {
        final DiagnosticContextImpl context = new DiagnosticContextImpl(DiagnosticOptions.defaults());
        assertThatThrownBy(() -> migrate(context, 1, 2, data -> {
            throw new IllegalArgumentException("wrong");
        })).isInstanceOf(FixException.class).hasRootCauseMessage("wrong");
        assertInterruptedFix(context.getReport());

        context.clear();
        final FixException exception = new FixException("own");
        assertThatThrownBy(() -> migrate(context, 1, 2, data -> {
            throw exception;
        })).isSameAs(exception);
        assertInterruptedFix(context.getReport());
    }

    private static void assertInterruptedFix(final MigrationReport report) {
        assertThat(report.fixExecutions()).singleElement().satisfies(fix -> {
            assertThat(fix.fixName()).isEqualTo("fix");
            assertThat(fix.beforeSnapshot()).isEqualTo("{}");
            assertThat(fix.afterSnapshot()).isNull();
        });
        assertThat(report.outputSnapshot()).isEmpty();
    }

    private static void migrate(final DiagnosticContextImpl context,
                                final int from,
                                final int to,
                                final UnaryOperator<Dynamic<JsonElement>> body) {
        new DataFixerBuilder(new DataVersion(2)).addFix(PLAYER, fix("fix", 1, 2, body)).build()
                .update(PLAYER, json("{}"), new DataVersion(from), new DataVersion(to), context);
    }

    private static DataFix<JsonElement> fix(final String name,
                                            final int from,
                                            final int to,
                                            final UnaryOperator<Dynamic<JsonElement>> body) {
        return new DataFix<>() {
            @Override
            public String name() {
                return name;
            }

            @Override
            public DataVersion fromVersion() {
                return new DataVersion(from);
            }

            @Override
            public DataVersion toVersion() {
                return new DataVersion(to);
            }

            @Override
            public Dynamic<JsonElement> apply(final TypeReference type,
                                              final Dynamic<JsonElement> input,
                                              final DataFixerContext context) {
                return body.apply(input);
            }
        };
    }

    private static Dynamic<JsonElement> json(final String json) {
        return new Dynamic<>(GsonOps.INSTANCE, JsonParser.parseString(json));
    }
}
