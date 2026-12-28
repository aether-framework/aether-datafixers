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


package de.splatgames.aether.datafixers.codec;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.api.rewrite.Rules;
import de.splatgames.aether.datafixers.api.rewrite.TypeRewriteRule;
import de.splatgames.aether.datafixers.api.type.Type;
import de.splatgames.aether.datafixers.api.type.Typed;
import de.splatgames.aether.datafixers.api.util.Pair;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.codec.json.jackson.JacksonJsonOps;
import de.splatgames.aether.datafixers.codec.toml.jackson.JacksonTomlOps;
import de.splatgames.aether.datafixers.codec.xml.jackson.JacksonXmlOps;
import de.splatgames.aether.datafixers.codec.yaml.jackson.JacksonYamlOps;
import de.splatgames.aether.datafixers.codec.yaml.snakeyaml.SnakeYamlOps;
import de.splatgames.aether.datafixers.codec.testsupport.Format;
import de.splatgames.aether.datafixers.codec.testsupport.SmallStack;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Checks that a conversion follows nested lists and maps up to {@code MAX_DEPTH} levels, and that deeper data ends in
 * an {@link IllegalArgumentException} instead of a {@link StackOverflowError}.
 */
@DisplayName("Depth of conversions")
class ConversionDepthTest {

    private static final int MAX_DEPTH = GsonOps.MAX_DEPTH;

    /**
     * Far deeper than the limit.
     */
    private static final int VERY_DEEP = 2 * MAX_DEPTH;

    /**
     * Returns a format other than the given one, as the source of a conversion.
     */
    private static Format other(final Format format) {
        return format == Format.GSON ? Format.JACKSON_JSON : Format.GSON;
    }

    /**
     * Nests lists and maps by turns, {@code depth} levels in all, around the number 1.
     */
    private static Object nested(final DynamicOps<Object> ops, final int depth) {
        Object value = ops.createInt(1);
        for (int i = 0; i < depth; i++) {
            value = i % 2 == 0
                    ? ops.createList(Stream.of(value))
                    : ops.createMap(Stream.of(Pair.of(ops.createString("x"), value)));
        }
        return value;
    }

    /**
     * Counts the lists and maps on the way down to the innermost value.
     */
    private static int depthOf(final DynamicOps<Object> ops, final Object tree) {
        int depth = 0;
        Object value = tree;
        while (true) {
            final Object current = value;
            if (ops.getList(current).isSuccess()) {
                value = ops.getList(current).result().orElseThrow().findFirst().orElseThrow();
            } else if (ops.getMapEntries(current).isSuccess()) {
                value = ops.getMapEntries(current).result().orElseThrow().findFirst().orElseThrow().second();
            } else {
                return depth;
            }
            depth++;
        }
    }

    @Test
    @DisplayName("every adapter publishes the same MAX_DEPTH")
    void sameLimitEverywhere() {
        assertThat(new int[]{GsonOps.MAX_DEPTH, JacksonJsonOps.MAX_DEPTH, JacksonYamlOps.MAX_DEPTH,
                SnakeYamlOps.MAX_DEPTH, JacksonTomlOps.MAX_DEPTH, JacksonXmlOps.MAX_DEPTH}).containsOnly(65_536);
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Format.class)
    @DisplayName("lists and maps nested exactly MAX_DEPTH levels are converted from another format")
    void atTheLimit(final Format target) {
        final DynamicOps<Object> source = other(target).ops();

        final Object converted = target.ops().convertTo(source, nested(source, MAX_DEPTH));

        assertThat(depthOf(target.ops(), converted)).isEqualTo(MAX_DEPTH);
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Format.class)
    @DisplayName("one level more than MAX_DEPTH from another format is an IllegalArgumentException")
    void aboveTheLimit(final Format target) {
        final DynamicOps<Object> source = other(target).ops();
        final Object tree = nested(source, MAX_DEPTH + 1);

        assertThatThrownBy(() -> target.ops().convertTo(source, tree))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Lists and maps are nested deeper than " + MAX_DEPTH + " levels");
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Format.class)
    @DisplayName("very deep data from another format is an IllegalArgumentException and no StackOverflowError")
    void veryDeepFromAnotherFormat(final Format target) {
        final DynamicOps<Object> source = other(target).ops();
        final Object tree = nested(source, VERY_DEEP);

        assertThatThrownBy(() -> target.ops().convertTo(source, tree)).isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Format.class)
    @DisplayName("very deep data of the same format is an IllegalArgumentException and no StackOverflowError")
    void veryDeepInTheSameFormat(final Format format) {
        final Object tree = nested(format.ops(), VERY_DEEP);

        assertThatThrownBy(() -> format.ops().convertTo(format.ops(), tree))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(depthOf(format.ops(), format.ops().convertTo(format.ops(), nested(format.ops(), MAX_DEPTH))))
                .isEqualTo(MAX_DEPTH);
    }

    @Test
    @DisplayName("a rule of Gson converts JSON as deep as Jackson reads by default on a small stack")
    void ruleOnJsonAtTheParserLimit() throws Throwable {
        final int depth = 999;
        final String json = "{\"x\":".repeat(depth) + "\"text\"" + "}".repeat(depth);
        final JsonNode data = new ObjectMapper().readTree(json);
        final TypeRewriteRule rule = Rules.renameField(GsonOps.INSTANCE, "colorScheme", "theme");
        final Typed<Dynamic<?>> input = new Typed<>(Type.PASSTHROUGH, new Dynamic<>(JacksonJsonOps.INSTANCE, data));

        SmallStack.run(() -> rule.rewrite(input.type(), input));
    }

    @Test
    @DisplayName("a rule that renames a field onto a deep field of the same name runs on a small stack")
    void renameOntoADeepField() throws Throwable {
        final String deep = "{\"x\":".repeat(998) + "\"a\"" + "}".repeat(998);
        final String other = "{\"x\":".repeat(998) + "\"b\"" + "}".repeat(998);
        final JsonNode data = new ObjectMapper().readTree("{\"colorScheme\":" + deep + ",\"theme\":" + other + "}");
        final TypeRewriteRule rule = Rules.renameField(JacksonJsonOps.INSTANCE, "colorScheme", "theme");
        final Typed<Dynamic<?>> input = new Typed<>(Type.PASSTHROUGH, new Dynamic<>(JacksonJsonOps.INSTANCE, data));

        SmallStack.run(() -> {
            final Typed<?> renamed = rule.rewrite(input.type(), input).orElseThrow();
            final Dynamic<?> result = (Dynamic<?>) renamed.value();
            assertThat(result.has("colorScheme")).isFalse();
            assertThat(result.has("theme")).isTrue();
        });
    }
}
