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

package de.splatgames.aether.datafixers.schematools.analysis;

import com.google.gson.JsonElement;
import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.api.bootstrap.DataFixerBootstrap;
import de.splatgames.aether.datafixers.api.fix.DataFix;
import de.splatgames.aether.datafixers.api.fix.FixRegistrar;
import de.splatgames.aether.datafixers.api.rewrite.Rules;
import de.splatgames.aether.datafixers.api.rewrite.TypeRewriteRule;
import de.splatgames.aether.datafixers.api.schema.Schema;
import de.splatgames.aether.datafixers.api.schema.SchemaRegistry;
import de.splatgames.aether.datafixers.api.type.Type;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.core.fix.SchemaDataFix;
import de.splatgames.aether.datafixers.testkit.factory.MockSchemas;
import de.splatgames.aether.datafixers.testkit.factory.QuickFix;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("MigrationAnalyzer finds the registered fixes")
class MigrationAnalyzerFixLookupTest {

    private static final TypeReference PLAYER = new TypeReference("player");
    private static final TypeReference WORLD = new TypeReference("world");
    private static final TypeReference GHOST = new TypeReference("ghost");

    private static MigrationAnalyzer analyzer(final List<Schema> schemas, final Consumer<FixRegistrar> fixes) {
        return MigrationAnalyzer.forBootstrap(new DataFixerBootstrap() {
            @Override
            public void registerSchemas(@NotNull final SchemaRegistry registry) {
                schemas.forEach(registry::register);
            }

            @Override
            public void registerFixes(@NotNull final FixRegistrar registrar) {
                fixes.accept(registrar);
            }
        });
    }

    private static Schema schema(final int version, final TypeReference... types) {
        final MockSchemas.SchemaBuilder builder = MockSchemas.builder(version);
        for (final TypeReference type : types) {
            builder.withType(type, Type.STRING);
        }
        return builder.build();
    }

    @Test
    @DisplayName("a fix that starts between two schemas belongs to their step")
    void fixBetweenTwoSchemas() {
        final DataFix<JsonElement> fix = QuickFix.addIntField(GsonOps.INSTANCE, "add_level", 2, 3, "level", 1);
        final DataFix<JsonElement> ghostFix = QuickFix.identity("ghost_fix", 1, 3);
        final MigrationAnalyzer analyzer = analyzer(List.of(schema(1), schema(3, PLAYER)), fixes -> {
            fixes.register(PLAYER, fix);
            fixes.register(GHOST, ghostFix);
        }).from(1).to(3);

        final FixCoverage coverage = analyzer.analyzeCoverage();
        assertThat(coverage.gaps()).isEmpty();
        assertThat(coverage.orphanFixes()).hasSize(1).first().isSameAs(ghostFix);
        assertThat(coverage).hasToString("FixCoverage[v1 -> v3, 0 gaps, 1 orphans, 0 uncovered types]");

        final MigrationPath path = analyzer.analyze();
        assertThat(path.fixCount()).isEqualTo(2);
        assertThat(path.stepsWithFixes()).hasSize(1);
        assertThat(path.affectedTypes()).containsExactlyInAnyOrder(PLAYER, GHOST);
        assertThat(analyzer.analyzeFieldOperations().fixOperations()).hasSize(2);
    }

    @Test
    @DisplayName("a fix for a type without a schema difference is listed, with and without field level")
    void fixWithoutSchemaDifference() {
        final DataFix<JsonElement> fix = QuickFix.addIntField(GsonOps.INSTANCE, "add_level", 1, 2, "level", 1);
        final MigrationAnalyzer analyzer = analyzer(List.of(schema(1, PLAYER), schema(2, PLAYER)),
                fixes -> fixes.register(PLAYER, fix)).from(1).to(2);

        for (final boolean fieldLevel : new boolean[]{false, true}) {
            assertThat(analyzer.includeFieldLevel(fieldLevel).analyze())
                    .hasToString("MigrationPath[1 -> 2, 1 steps, 1 fixes, 1 types affected]");
        }
        assertThat(analyzer.analyzeCoverage().hasOrphanFixes()).isFalse();
    }

    @Test
    @DisplayName("a fix belongs to one step only: the one in which it starts")
    void fixBelongsToOneStep() {
        final MigrationAnalyzer analyzer = analyzer(
                List.of(schema(1, PLAYER), schema(3, PLAYER), schema(5, PLAYER)), fixes -> {
                    fixes.register(PLAYER, QuickFix.<JsonElement>identity("at_1", 1, 2));
                    fixes.register(PLAYER, QuickFix.<JsonElement>identity("at_3", 3, 5));
                    fixes.register(PLAYER, QuickFix.<JsonElement>identity("at_5", 5, 6));
                }).from(1).to(5);

        assertThat(analyzer.analyze().steps())
                .extracting(step -> step.fixes().stream().map(DataFix::name).toList())
                .containsExactly(List.of("at_1"), List.of("at_3"));
    }

    @Test
    @DisplayName("a fix registered for two types is listed once")
    void sharedFixIsListedOnce() {
        final DataFix<JsonElement> fix = QuickFix.identity("shared", 1, 2);
        final MigrationAnalyzer analyzer = analyzer(List.of(schema(1, PLAYER, WORLD), schema(2, PLAYER, WORLD)),
                fixes -> {
                    fixes.register(PLAYER, fix);
                    fixes.register(WORLD, fix);
                }).from(1).to(2);

        final MigrationPath path = analyzer.analyze();

        assertThat(path.fixCount()).isEqualTo(1);
        assertThat(path.affectedTypes()).containsExactlyInAnyOrder(PLAYER, WORLD);
    }

    @Test
    @DisplayName("fixes for added and removed types between two schemas close the gap")
    void fixesForAddedAndRemovedTypes() {
        final FixCoverage coverage = analyzer(List.of(schema(1, PLAYER), schema(4, WORLD)), fixes -> {
            fixes.register(PLAYER, QuickFix.<JsonElement>identity("remove_player", 2, 3));
            fixes.register(WORLD, QuickFix.<JsonElement>identity("add_world", 3, 4));
        }).from(1).to(4).analyzeCoverage();

        assertThat(coverage.isFullyCovered()).isTrue();
        assertThat(coverage.hasOrphanFixes()).isFalse();
    }

    @Test
    @DisplayName("the rule of a fix is read with the schemas of its own versions")
    void ruleIsReadWithTheSchemasOfTheFix() {
        final Schema first = schema(1, PLAYER);
        final Schema second = schema(2, PLAYER);
        final Schema third = schema(3, PLAYER, WORLD);
        final SchemaRegistry registry = MockSchemas.chain(first, second, third);
        final FieldOperationReport report = analyzer(List.of(first, second, third), fixes ->
                fixes.register(PLAYER, new SchemaDataFix("span", new DataVersion(1), new DataVersion(3), registry) {
                    @NotNull
                    @Override
                    protected TypeRewriteRule makeRule(@NotNull final Schema input, @NotNull final Schema output) {
                        output.require(WORLD);
                        return Rules.renameField(GsonOps.INSTANCE, "a", "b");
                    }
                })).from(1).to(3).analyzeFieldOperations();

        assertThat(report.isFullyIntrospectable()).isTrue();
        assertThat(report.fixOperations()).hasSize(1);
    }
}
