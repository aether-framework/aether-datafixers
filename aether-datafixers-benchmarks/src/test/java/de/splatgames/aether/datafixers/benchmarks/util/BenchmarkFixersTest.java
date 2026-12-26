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

package de.splatgames.aether.datafixers.benchmarks.util;

import com.google.gson.JsonElement;
import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.api.fix.DataFixer;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.codec.json.jackson.JacksonJsonOps;
import de.splatgames.aether.datafixers.codec.toml.jackson.JacksonTomlOps;
import de.splatgames.aether.datafixers.codec.xml.jackson.JacksonXmlOps;
import de.splatgames.aether.datafixers.codec.yaml.jackson.JacksonYamlOps;
import de.splatgames.aether.datafixers.codec.yaml.snakeyaml.SnakeYamlOps;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Checks that the fixes which the benchmarks measure change the data.
 */
@DisplayName("Fixers of the benchmarks")
class BenchmarkFixersTest {

    /**
     * Migrates step by step and checks that each step changes the data.
     *
     * @param fixer the fixer to run
     * @param type  the type of the data
     * @param input the data in version 1
     * @param steps the number of fixes
     * @param <T>   the type of the values
     */
    private static <T> void assertThatEveryFixChanges(final DataFixer fixer,
                                                      final TypeReference type,
                                                      final Dynamic<T> input,
                                                      final int steps) {
        assertThat(fixer.currentVersion()).isEqualTo(new DataVersion(steps + 1));
        Dynamic<T> current = input;
        for (int version = 1; version <= steps; version++) {
            final Dynamic<T> next = fixer.update(
                    type, current, new DataVersion(version), new DataVersion(version + 1));
            assertThat(next.value()).as("fix from version %d", version).isNotEqualTo(current.value());
            current = next;
        }
        assertThat(fixer.update(type, input, new DataVersion(1), new DataVersion(steps + 1)).value())
                .isNotEqualTo(input.value());
    }

    @ParameterizedTest
    @EnumSource(PayloadSize.class)
    @DisplayName("the single rename changes the data in every format")
    void singleFix(final PayloadSize size) {
        for (final DynamicOps<?> ops : List.<DynamicOps<?>>of(
                GsonOps.INSTANCE, JacksonJsonOps.INSTANCE, SnakeYamlOps.INSTANCE,
                JacksonYamlOps.INSTANCE, JacksonTomlOps.INSTANCE, JacksonXmlOps.INSTANCE)) {
            assertThatEveryFixChanges(BenchmarkBootstrap.createSingleFixFixer(),
                    BenchmarkBootstrap.BENCHMARK_TYPE, BenchmarkDataGenerator.generate(ops, size), 1);
        }
    }

    @ParameterizedTest
    @EnumSource(PayloadSize.class)
    @DisplayName("every fix of a rename chain changes the data")
    void renameChain(final PayloadSize size) {
        for (final int fixCount : new int[]{1, 5, 10, 25, 50, 100}) {
            assertThatEveryFixChanges(BenchmarkBootstrap.createChainFixer(fixCount),
                    BenchmarkBootstrap.BENCHMARK_TYPE, BenchmarkDataGenerator.generate(GsonOps.INSTANCE, size),
                    fixCount);
        }
    }

    @ParameterizedTest
    @EnumSource(PayloadSize.class)
    @DisplayName("every fix of a mixed chain changes the data")
    void mixedChain(final PayloadSize size) {
        for (final int fixCount : new int[]{4, 5, 10, 25, 50}) {
            assertThatEveryFixChanges(BenchmarkBootstrap.createMixedFixer(fixCount),
                    BenchmarkBootstrap.BENCHMARK_TYPE,
                    BenchmarkDataGenerator.generateForMixedFixer(GsonOps.INSTANCE, size, fixCount), fixCount);
        }
    }

    @Test
    @DisplayName("every fix for the player changes the data")
    void player() {
        assertThatEveryFixChanges(BenchmarkBootstrap.createPlayerFixer(), BenchmarkBootstrap.PLAYER_TYPE,
                BenchmarkDataGenerator.generatePlayerData(GsonOps.INSTANCE), 4);
    }

    @Test
    @DisplayName("a mixed chain has at least four fixes")
    void mixedChainNeedsFourFixes() {
        assertThatThrownBy(() -> BenchmarkBootstrap.createMixedFixer(3))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @EnumSource(PayloadSize.class)
    @DisplayName("the identity fix leaves the data as it is")
    void identity(final PayloadSize size) {
        final Dynamic<JsonElement> input = BenchmarkDataGenerator.generate(GsonOps.INSTANCE, size);
        assertThat(BenchmarkBootstrap.createIdentityFixer().update(
                BenchmarkBootstrap.BENCHMARK_TYPE, input, new DataVersion(1), new DataVersion(2)).value())
                .isEqualTo(input.value());
    }
}
