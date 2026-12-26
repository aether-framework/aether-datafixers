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

package de.splatgames.aether.datafixers.cli.format;

import de.splatgames.aether.datafixers.cli.testsupport.TreeGenerator;
import de.splatgames.aether.datafixers.cli.testsupport.TreeGenerator.Feature;
import de.splatgames.aether.datafixers.cli.testsupport.TreeGenerator.Profile;
import de.splatgames.aether.datafixers.cli.testsupport.Trees;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * Writes generated trees with each format handler and reads them back.
 *
 * <p>Each handler gets the trees its format can hold (see the losses in the reference of the format adapters):
 * reading what a handler wrote gives the same tree, in the compact and in the indented form, and writing it again
 * gives the same text from the second time on. A failure names the format, the seed and the text, so it can be replayed.</p>
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("Format handlers read back what they write")
class FormatHandlerRoundTripPropertyTest {

    private static final int SEEDS = 300;

    private static final Profile JSON = Profile.allBut(5, Feature.NON_FINITE);

    private static final Profile YAML = Profile.allBut(5, Feature.BIG_NUMBERS);

    private static final Profile YAML_EXACT = Profile.allBut(5, Feature.NEXT_LINE_IN_KEYS);

    private static final Profile TOML = Profile.allBut(5, Feature.SCALAR_ROOT, Feature.EMPTY_ROOT, Feature.NULLS,
            Feature.NULLS_IN_LISTS, Feature.NEGATIVE_ZERO, Feature.BIG_NUMBERS);

    @TestFactory
    @DisplayName("generated trees")
    @NotNull
    Stream<DynamicTest> generatedTrees() {
        return Stream.of(
                DynamicTest.dynamicTest("json-gson", () -> roundTrips(new JsonGsonFormatHandler(), JSON)),
                DynamicTest.dynamicTest("json-jackson", () -> roundTrips(new JsonJacksonFormatHandler(), JSON)),
                DynamicTest.dynamicTest("yaml-snakeyaml", () -> roundTrips(new YamlSnakeYamlFormatHandler(), YAML)),
                DynamicTest.dynamicTest("yaml-jackson", () -> roundTrips(new YamlJacksonFormatHandler(), YAML_EXACT)),
                DynamicTest.dynamicTest("toml-jackson", () -> roundTrips(new TomlJacksonFormatHandler(), TOML)));
    }

    private static <T> void roundTrips(@NotNull final FormatHandler<T> handler, @NotNull final Profile profile) {
        for (long seed = 1; seed <= SEEDS; seed++) {
            final Object raw = new TreeGenerator(profile, seed).document();
            final Object expected = Trees.canonical(raw);
            final T tree = Trees.build(handler.ops(), raw);
            for (final boolean pretty : new boolean[]{false, true}) {
                final String where = handler.formatId() + ", seed " + seed + (pretty ? ", indented" : ", compact");
                final String text;
                final T back;
                try {
                    text = pretty ? handler.serializePretty(tree) : handler.serialize(tree);
                } catch (final RuntimeException e) {
                    throw new AssertionError(where + ": cannot write " + expected, e);
                }
                try {
                    back = handler.parse(text);
                } catch (final FormatParseException e) {
                    throw new AssertionError(where + ": cannot read what was written:\n" + text, e);
                }
                final Object actual = Trees.canonical(handler.ops(), back);
                if (!actual.equals(expected)) {
                    fail(where + ": " + Trees.mismatch(expected, actual) + "\nwritten:\n" + text);
                }
                // A number made in memory can be spelled differently from one read from text, so the text is
                // stable from the second time on
                final String again = pretty ? handler.serializePretty(back) : handler.serialize(back);
                final T backAgain = handler.parse(again);
                assertThat(pretty ? handler.serializePretty(backAgain) : handler.serialize(backAgain))
                        .as("%s: writing what was read again", where)
                        .isEqualTo(again);
            }
        }
    }
}
