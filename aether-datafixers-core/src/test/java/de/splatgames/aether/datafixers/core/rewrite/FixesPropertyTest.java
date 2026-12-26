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


package de.splatgames.aether.datafixers.core.rewrite;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.api.fix.Fixes;
import de.splatgames.aether.datafixers.api.rewrite.TypeRewriteRule;
import de.splatgames.aether.datafixers.api.type.Type;
import de.splatgames.aether.datafixers.core.testsupport.JsonModel;
import de.splatgames.aether.datafixers.core.testsupport.JsonTrees;
import de.splatgames.aether.datafixers.core.testsupport.RuleHarness;
import de.splatgames.aether.datafixers.core.testsupport.RuleHarness.Outcome;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.function.Function;
import java.util.stream.LongStream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The rules of {@link Fixes} against a model on random data, in Gson and Jackson: {@code fixChoice} and
 * {@code renameChoice} by the value of a tag field, {@code addField} with a typed default, and the field rules for one
 * type, which do not match any other type.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("Fixes against a model")
class FixesPropertyTest {

    private static final int CASES = 200;
    private static final String[] TAGS = {"cat", "dog", "bird", ""};

    @NotNull
    static LongStream seeds() {
        return LongStream.of(JsonTrees.SEEDS);
    }

    /**
     * Applies the rule in both formats; {@code expected == null} means that the rule must not match.
     */
    private static void check(@NotNull final String label,
                              @NotNull final JsonElement input,
                              @NotNull final Function<DynamicOps<Object>, TypeRewriteRule> factory,
                              @Nullable final JsonElement expected,
                              @NotNull final List<String> warnings) {
        for (final Outcome outcome : RuleHarness.both(factory, input)) {
            assertThat(outcome.matched()).as("matched: " + label + " on " + input).isEqualTo(expected != null);
            assertThat(outcome.json()).as("result: " + label + " on " + input)
                    .isEqualTo(RuleHarness.canonical((expected == null ? input : expected).toString()));
            assertThat(outcome.warnings()).as("warnings: " + label + " on " + input).isEqualTo(warnings);
        }
    }

    /**
     * A tree whose tag field, if it is an object, is often one of a few texts, sometimes something else.
     */
    @NotNull
    private static JsonElement tagged(@NotNull final SplittableRandom random) {
        final JsonElement tree = JsonTrees.tree(random);
        if (tree.isJsonObject() && random.nextInt(4) > 0) {
            tree.getAsJsonObject().add("kind", random.nextInt(5) == 0 ? JsonTrees.primitive(random)
                    : new JsonPrimitive(TAGS[random.nextInt(TAGS.length)]));
        }
        return tree;
    }

    @Nullable
    private static JsonElement tag(@NotNull final JsonElement tree) {
        return tree.isJsonObject() ? tree.getAsJsonObject().get("kind") : null;
    }

    private static boolean isText(@NotNull final JsonElement value) {
        return value.isJsonPrimitive() && value.getAsJsonPrimitive().isString();
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("fixChoice runs the function of the tag; a missing or unknown tag changes nothing, a non-text tag "
            + "does not match")
    void fixChoice(final long seed) {
        final SplittableRandom random = new SplittableRandom(seed);
        for (int i = 0; i < CASES; i++) {
            final JsonElement input = tagged(random);
            final JsonElement tag = tag(input);
            JsonElement expected = input;
            if (tag != null && !isText(tag)) {
                expected = null;
            } else if (tag != null && tag.getAsString().equals("cat")) {
                expected = JsonModel.set(input, List.of("sound"), new JsonPrimitive("meow"));
            } else if (tag != null && tag.getAsString().equals("dog")) {
                expected = JsonModel.remove(input, List.of("a"));
            }
            check("seed " + seed + " case " + i + " fixChoice", input, ops -> {
                final Map<String, Function<Dynamic<?>, Dynamic<?>>> fixes = new LinkedHashMap<>();
                fixes.put("cat", d -> sound(d));
                fixes.put("dog", d -> d.remove("a"));
                return Fixes.fixChoice(ops, "kind", Type.PASSTHROUGH, fixes);
            }, expected, List.of());
            check("seed " + seed + " case " + i + " fixChoice for another type", input,
                    ops -> Fixes.fixChoice(ops, "kind", Type.STRING, Map.of("cat", d -> d)), null, List.of());
        }
    }

    @NotNull
    private static <T> Dynamic<T> sound(@NotNull final Dynamic<T> data) {
        return data.set("sound", data.createString("meow"));
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("renameChoice replaces one value of the tag field in place and nothing else")
    void renameChoice(final long seed) {
        final SplittableRandom random = new SplittableRandom(seed);
        for (int i = 0; i < CASES; i++) {
            final JsonElement input = tagged(random);
            final JsonElement tag = tag(input);
            JsonElement expected = input;
            if (tag != null && !isText(tag)) {
                expected = null;
            } else if (tag != null && tag.getAsString().equals("cat")) {
                expected = JsonModel.set(input, List.of("kind"), new JsonPrimitive("feline"));
            }
            check("seed " + seed + " case " + i + " renameChoice", input,
                    ops -> Fixes.renameChoice(ops, "kind", "cat", "feline", Type.PASSTHROUGH), expected, List.of());
        }
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("addField adds the encoded default to a missing field, keeps a present one, and warns for other data")
    void addField(final long seed) {
        final SplittableRandom random = new SplittableRandom(seed);
        for (int i = 0; i < CASES; i++) {
            final JsonElement input = JsonTrees.tree(random);
            final String name = JsonTrees.name(random);
            final JsonModel model = new JsonModel();
            final JsonElement expected = model.write("addField(" + name + ")", input, name, new JsonPrimitive(5),
                    true);
            check("seed " + seed + " case " + i + " addField(" + name + ")", input,
                    ops -> Fixes.addField(ops, name, Type.INT, () -> 5, Type.PASSTHROUGH), expected,
                    model.warnings());
        }
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("the field rules of Fixes act as in Rules for their type and do not match another type")
    void fieldRulesForOneType(final long seed) {
        final SplittableRandom random = new SplittableRandom(seed);
        for (int i = 0; i < CASES; i++) {
            final JsonElement input = JsonTrees.tree(random);
            final String from = JsonTrees.name(random);
            final String to = JsonTrees.name(random);
            final String label = "seed " + seed + " case " + i;
            final JsonModel model = new JsonModel();
            final JsonElement renamed = model.rename("renameField(" + from + " -> " + to + ")", input, from, to);
            check(label + " renameField", input, ops -> Fixes.renameField(ops, from, to, Type.PASSTHROUGH),
                    renamed, model.warnings());
            check(label + " renameField for another type", input,
                    ops -> Fixes.renameField(ops, from, to, Type.STRING), null, List.of());
            final JsonElement removed = input.isJsonObject() ? JsonModel.remove(input, List.of(from)) : input;
            check(label + " removeField", input, ops -> Fixes.removeField(ops, from, Type.PASSTHROUGH), removed,
                    List.of());
            check(label + " removeField for another type", input, ops -> Fixes.removeField(ops, from, Type.INT),
                    null, List.of());
            final JsonElement present = input.isJsonObject() ? input.getAsJsonObject().get(from) : null;
            final JsonElement transformed = present == null ? input
                    : JsonModel.set(input, List.of(from), new JsonObject());
            check(label + " transformField", input,
                    ops -> Fixes.transformField(ops, from, d -> d.emptyMap(), Type.PASSTHROUGH), transformed,
                    List.of());
        }
    }
}
