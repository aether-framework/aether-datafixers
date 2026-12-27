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

package de.splatgames.aether.datafixers.codec.rules;

import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.api.rewrite.Rules;
import de.splatgames.aether.datafixers.api.rewrite.TypeRewriteRule;
import de.splatgames.aether.datafixers.api.type.Type;
import de.splatgames.aether.datafixers.api.type.Typed;
import de.splatgames.aether.datafixers.api.util.Pair;
import de.splatgames.aether.datafixers.codec.testsupport.Format;
import de.splatgames.aether.datafixers.codec.yaml.snakeyaml.SnakeYamlOps;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;

import java.util.Optional;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Applies a rule of one format to data of another, so that the data is converted first. The data is small, but
 * deeply nested or full of repeated text. The build runs this class with a small heap, in which the conversion
 * must still succeed.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("Rules on deep data of another format in a small heap")
class RuleConversionSmallHeapTest {

    private static final long MAX_HEAP = 300L * 1024 * 1024;

    private static final int DEPTH = 250;

    @BeforeAll
    static void smallHeap() {
        assumeTrue(Boolean.getBoolean("aether.test.smallHeap"), "runs in the execution small-heap of the build");
        assertThat(Runtime.getRuntime().maxMemory())
                .as("the build runs this class with a small heap, see the pom of the module")
                .isLessThanOrEqualTo(MAX_HEAP);
    }

    /**
     * Returns the format that the data has when the rule has the given one.
     */
    private static Format sourceFor(final Format target) {
        return target == Format.GSON ? Format.JACKSON_JSON : Format.GSON;
    }

    /**
     * Wraps a text into objects that each have the one field {@code x}.
     */
    private static Object nested(final DynamicOps<Object> ops, final int depth, final String text) {
        Object value = ops.createString(text);
        for (int i = 0; i < depth; i++) {
            value = ops.createMap(Stream.of(Pair.of(ops.createString("x"), value)));
        }
        return value;
    }

    /**
     * Applies {@code renameField} with the ops of one format to data of another.
     */
    private static Optional<Typed<?>> rename(final DynamicOps<?> ruleOps, final DynamicOps<Object> dataOps,
                                             final Object data) {
        final TypeRewriteRule rule = Rules.renameField(ruleOps, "colorScheme", "theme");
        final Typed<Dynamic<?>> input = new Typed<>(Type.PASSTHROUGH, new Dynamic<>(dataOps, data));
        return rule.rewrite(input.type(), input);
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Format.class)
    @DisplayName("deeply nested objects around a long text are converted")
    void deepText(final Format target) {
        final DynamicOps<Object> source = sourceFor(target).ops();

        assertThat(rename(target.ops(), source, nested(source, DEPTH, "x".repeat(400_000)))).isPresent();
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Format.class)
    @DisplayName("deeply nested objects around a long text outside Latin-1 are converted")
    void deepWideText(final Format target) {
        final DynamicOps<Object> source = sourceFor(target).ops();

        assertThat(rename(target.ops(), source, nested(source, DEPTH, "\u20ac" + "x".repeat(179_999)))).isPresent();
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Format.class)
    @DisplayName("YAML with many aliases of one text is converted up to MAX_REPEATED_TEXT characters")
    void repeatedYamlText(final Format target) {
        final String yaml = "a: &a " + "x".repeat(12_000) + "\nb: [" + "*a ,".repeat(800) + "1]\n";
        final LoaderOptions limits = new LoaderOptions();
        limits.setMaxAliasesForCollections(0);
        final Object data = new Yaml(limits).load(yaml);

        assertThat(rename(target.ops(), Format.SNAKE_YAML.ops(), data)).isPresent();
        assertThat(rename(target.ops(), Format.SNAKE_YAML.ops(), SnakeYamlOps.wrap(data))).isPresent();
    }
}
