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

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.api.rewrite.Rules;
import de.splatgames.aether.datafixers.api.rewrite.TypeRewriteRule;
import de.splatgames.aether.datafixers.core.testsupport.JsonModel;
import de.splatgames.aether.datafixers.core.testsupport.JsonTrees;
import de.splatgames.aether.datafixers.core.testsupport.RuleHarness;
import de.splatgames.aether.datafixers.core.testsupport.RuleHarness.Outcome;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.stream.LongStream;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Checks every field and path rule against {@link JsonModel}, a plain model of the documented behaviour, on random
 * trees and random paths, with Gson and with Jackson. The result, the order of the keys and the warnings must all be
 * equal. A failure names the seed and the case, so that it can be replayed.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("Rules against a model of their documented behaviour")
class RulesModelPropertyTest {

    private static final int CASES = 150;

    @NotNull
    static LongStream seeds() {
        return LongStream.of(JsonTrees.SEEDS);
    }

    /**
     * Applies the rule in both formats and compares it with the model's result and warnings.
     */
    private static void check(@NotNull final String label,
                              @NotNull final JsonElement input,
                              @NotNull final Function<DynamicOps<Object>, TypeRewriteRule> factory,
                              @NotNull final JsonElement expected,
                              @NotNull final List<String> expectedWarnings) {
        final List<Outcome> outcomes = RuleHarness.both(factory, input);
        for (int i = 0; i < outcomes.size(); i++) {
            final Outcome outcome = outcomes.get(i);
            final String format = i == 0 ? "Gson" : "Jackson";
            final String where = label + " [" + format + "] on " + input;
            assertThat(outcome.matched()).as("matched: " + where).isTrue();
            assertThat(outcome.json()).as("result: " + where).isEqualTo(RuleHarness.canonical(expected.toString()));
            assertThat(outcome.warnings()).as("warnings: " + where).isEqualTo(expectedWarnings);
        }
    }

    private static void forCases(final long seed, @NotNull final CaseBody body) {
        final SplittableRandom random = new SplittableRandom(seed);
        for (int i = 0; i < CASES; i++) {
            body.run(random, "seed " + seed + " case " + i);
        }
    }

    @FunctionalInterface
    private interface CaseBody {
        void run(@NotNull final SplittableRandom random, @NotNull final String label);
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("renameField moves the value to the new name and warns before it replaces another value")
    void renameField(final long seed) {
        forCases(seed, (random, label) -> {
            final JsonElement input = JsonTrees.tree(random);
            final String from = JsonTrees.name(random);
            final String to = JsonTrees.name(random);
            final String rule = "renameField(" + from + " -> " + to + ")";
            final JsonModel model = new JsonModel();
            final JsonElement expected = model.rename(rule, input, from, to);
            check(label + " " + rule, input, ops -> Rules.renameField(ops, from, to), expected, model.warnings());
        });
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("renameFields renames in the order of the map, a later rename sees the earlier ones")
    void renameFields(final long seed) {
        forCases(seed, (random, label) -> {
            final JsonElement input = JsonTrees.tree(random);
            final Map<String, String> renames = new LinkedHashMap<>();
            final int count = 1 + random.nextInt(3);
            for (int i = 0; i < count; i++) {
                renames.put(JsonTrees.name(random), JsonTrees.name(random));
            }
            final String rule = "renameFields(" + renames + ")";
            final JsonModel model = new JsonModel();
            JsonElement expected = input;
            for (final Map.Entry<String, String> rename : renames.entrySet()) {
                expected = model.rename(rule, expected, rename.getKey(), rename.getValue());
            }
            check(label + " " + rule, input, ops -> Rules.renameFields(ops, renames), expected, model.warnings());
        });
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("removeField and removeFields remove the named fields of an object and nothing else")
    void removeFields(final long seed) {
        forCases(seed, (random, label) -> {
            final JsonElement input = JsonTrees.tree(random);
            final String[] names = {JsonTrees.name(random), JsonTrees.name(random)};
            JsonElement expected = input;
            for (final String name : names) {
                if (expected.isJsonObject()) {
                    expected = JsonModel.remove(expected, List.of(name));
                }
            }
            check(label + " removeFields", input, ops -> Rules.removeFields(ops, names), expected, List.of());
            final JsonElement single = input.isJsonObject() ? JsonModel.remove(input, List.of(names[0])) : input;
            check(label + " removeField", input, ops -> Rules.removeField(ops, names[0]), single, List.of());
        });
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("addField adds only a missing field, setField always writes; other data stays with a warning")
    void addAndSetField(final long seed) {
        forCases(seed, (random, label) -> {
            final JsonElement input = JsonTrees.tree(random);
            final String name = JsonTrees.name(random);
            final JsonElement value = JsonTrees.value(random, 1);
            final JsonModel adding = new JsonModel();
            final JsonElement added = adding.write("addField(" + name + ")", input, name, value, true);
            check(label + " addField(" + name + ", " + value + ")", input,
                    ops -> Rules.addField(ops, name, RuleHarness.value(ops, value)), added, adding.warnings());
            final JsonModel setting = new JsonModel();
            final JsonElement set = setting.write("setField(" + name + ")", input, name, value, false);
            check(label + " setField(" + name + ", " + value + ")", input,
                    ops -> Rules.setField(ops, name, RuleHarness.value(ops, value)), set, setting.warnings());
        });
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("transformField calls the function once for a present field and never for a missing one")
    void transformField(final long seed) {
        forCases(seed, (random, label) -> {
            final JsonElement input = JsonTrees.tree(random);
            final String name = JsonTrees.name(random);
            final boolean present = input.isJsonObject() && input.getAsJsonObject().has(name);
            JsonElement expected = input;
            if (present) {
                final JsonArray wrapped = new JsonArray();
                wrapped.add(input.getAsJsonObject().get(name));
                expected = JsonModel.set(input, List.of(name), wrapped);
            }
            final AtomicInteger calls = new AtomicInteger();
            check(label + " transformField(" + name + ")", input,
                    ops -> Rules.transformField(ops, name, wrapInList(calls)), expected, List.of());
            assertThat(calls.get()).as(label + " calls for both formats").isEqualTo(present ? 2 : 0);
        });
    }

    @NotNull
    private static Function<Dynamic<?>, Dynamic<?>> wrapInList(@NotNull final AtomicInteger calls) {
        return value -> {
            calls.incrementAndGet();
            return wrap(value);
        };
    }

    @NotNull
    private static <T> Dynamic<T> wrap(@NotNull final Dynamic<T> value) {
        return value.createList(Stream.of(value));
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("groupFields puts the present source fields into a new object at the end")
    void groupFields(final long seed) {
        forCases(seed, (random, label) -> {
            final JsonElement input = JsonTrees.tree(random);
            final String target = JsonTrees.name(random);
            final List<String> sources = new ArrayList<>();
            final int count = 1 + random.nextInt(3);
            for (int i = 0; i < count; i++) {
                sources.add(JsonTrees.name(random));
            }
            final String rule = "groupFields(" + target + ")";
            final JsonModel model = new JsonModel();
            final JsonElement expected = model.group(rule, input, target, sources);
            check(label + " " + rule + " of " + sources, input,
                    ops -> Rules.groupFields(ops, target, sources.toArray(String[]::new)), expected, model.warnings());
        });
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("flattenField moves the fields of a nested object to the top level")
    void flattenField(final long seed) {
        forCases(seed, (random, label) -> {
            final JsonElement input = JsonTrees.tree(random);
            final String name = JsonTrees.name(random);
            final String rule = "flattenField(" + name + ")";
            final JsonModel model = new JsonModel();
            final JsonElement expected = model.flatten(rule, input, name);
            check(label + " " + rule, input, ops -> Rules.flattenField(ops, name), expected, model.warnings());
        });
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("copyField writes the source value at the target and keeps the source")
    void copyField(final long seed) {
        forCases(seed, (random, label) -> {
            final JsonElement input = JsonTrees.tree(random);
            final List<String> source = JsonTrees.path(random);
            final List<String> target = JsonTrees.path(random);
            final String rule = "copyField(" + JsonTrees.join(source) + " -> " + JsonTrees.join(target) + ")";
            final JsonModel model = new JsonModel();
            final JsonElement expected = model.copy(rule, input, source, target);
            check(label + " " + rule, input,
                    ops -> Rules.copyField(ops, JsonTrees.join(source), JsonTrees.join(target)),
                    expected, model.warnings());
        });
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("moveField writes the source value at the target and removes the source")
    void moveField(final long seed) {
        forCases(seed, (random, label) -> {
            final JsonElement input = JsonTrees.tree(random);
            final List<String> source = JsonTrees.path(random);
            final List<String> target = random.nextInt(4) == 0 ? extend(random, source) : JsonTrees.path(random);
            final String rule = "moveField(" + JsonTrees.join(source) + " -> " + JsonTrees.join(target) + ")";
            final JsonModel model = new JsonModel();
            final JsonElement expected = move(model, rule, input, source, target);
            check(label + " " + rule, input,
                    ops -> Rules.moveField(ops, JsonTrees.join(source), JsonTrees.join(target)),
                    expected, model.warnings());
        });
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("moveField inside one list puts the value at the target index and loses nothing")
    void moveFieldInsideOneList(final long seed) {
        forCases(seed, (random, label) -> {
            final JsonElement input = withList(random, JsonTrees.tree(random));
            final List<String> list = listPath(random, input);
            final List<String> source = new ArrayList<>(list);
            source.add(Integer.toString(random.nextInt(4)));
            final List<String> target = new ArrayList<>(list);
            target.add(Integer.toString(random.nextInt(5)));
            if (random.nextInt(3) == 0) {
                target.add(JsonTrees.name(random));
            }
            final String rule = "moveField(" + JsonTrees.join(source) + " -> " + JsonTrees.join(target) + ")";
            final JsonModel model = new JsonModel();
            final JsonElement expected = move(model, rule, input, source, target);
            check(label + " " + rule, input,
                    ops -> Rules.moveField(ops, JsonTrees.join(source), JsonTrees.join(target)),
                    expected, model.warnings());

            final JsonElement value = JsonModel.get(input, source);
            if (value != null && !expected.equals(input)) {
                assertThat(JsonModel.get(expected, target)).as("value at the target: " + label + " " + rule)
                        .isEqualTo(value);
            }
        });
    }

    /**
     * Returns the tree if it holds a list, or else an object with the tree and a new list of one to four entries.
     */
    @NotNull
    private static JsonElement withList(@NotNull final SplittableRandom random, @NotNull final JsonElement tree) {
        final List<List<String>> lists = new ArrayList<>();
        collectLists(tree, new ArrayList<>(), lists);
        if (!lists.isEmpty()) {
            return tree;
        }
        final JsonArray list = new JsonArray();
        final int size = 1 + random.nextInt(4);
        for (int i = 0; i < size; i++) {
            list.add(JsonTrees.value(random, 2));
        }
        final JsonObject object = new JsonObject();
        object.add("a", tree);
        object.add("l", list);
        return object;
    }

    /**
     * Picks the path of a list in the tree, so that both paths of a move often lead into it; the empty path if the
     * tree has no list.
     */
    @NotNull
    private static List<String> listPath(@NotNull final SplittableRandom random, @NotNull final JsonElement root) {
        final List<List<String>> lists = new ArrayList<>();
        collectLists(root, new ArrayList<>(), lists);
        return lists.isEmpty() ? List.of() : lists.get(random.nextInt(lists.size()));
    }

    private static void collectLists(@NotNull final JsonElement value,
                                     @NotNull final List<String> at,
                                     @NotNull final List<List<String>> found) {
        if (value.isJsonArray()) {
            found.add(List.copyOf(at));
            for (int i = 0; i < value.getAsJsonArray().size(); i++) {
                at.add(Integer.toString(i));
                collectLists(value.getAsJsonArray().get(i), at, found);
                at.remove(at.size() - 1);
            }
        } else if (value.isJsonObject()) {
            for (final Map.Entry<String, JsonElement> entry : value.getAsJsonObject().entrySet()) {
                if (entry.getKey().indexOf('.') < 0) {
                    at.add(entry.getKey());
                    collectLists(entry.getValue(), at, found);
                    at.remove(at.size() - 1);
                }
            }
        }
    }

    @NotNull
    private static List<String> extend(@NotNull final SplittableRandom random, @NotNull final List<String> path) {
        final List<String> longer = new ArrayList<>(path);
        longer.add(JsonTrees.name(random));
        return longer;
    }

    /**
     * The model of moveField: no value or the same path change nothing; a target below the source wraps the value;
     * a target above the source takes the value in place of its object; a target in the same list as the source puts
     * the value in at its index once the source is out, if the list had that index; otherwise the source is removed
     * and the value written at the target of what is left.
     */
    @NotNull
    private static JsonElement move(@NotNull final JsonModel model,
                                    @NotNull final String rule,
                                    @NotNull final JsonElement input,
                                    @NotNull final List<String> source,
                                    @NotNull final List<String> target) {
        final JsonElement value = JsonModel.get(input, source);
        if (value == null || source.equals(target)) {
            return input;
        }
        if (target.size() > source.size() && target.subList(0, source.size()).equals(source)) {
            final JsonElement wrapper = JsonModel.set(new JsonObject(), target.subList(source.size(), target.size()),
                    value);
            return JsonModel.set(input, source, wrapper);
        }
        if (source.size() > target.size() && source.subList(0, target.size()).equals(target)) {
            final JsonElement rest = JsonModel.get(JsonModel.remove(input, source), target);
            if (rest != null && !isEmpty(rest)) {
                model.replaced(rule, JsonTrees.join(target), rest, value);
            }
            return JsonModel.set(input, target, value);
        }
        final JsonElement parent = JsonModel.get(input, source.subList(0, source.size() - 1));
        if (target.size() == source.size() && target.subList(0, target.size() - 1)
                .equals(source.subList(0, source.size() - 1)) && parent != null && parent.isJsonArray()) {
            // Two entries of one list: the value is taken out and put in again at the target index
            if (!model.accepts(rule, input, target)) {
                return input;
            }
            return JsonModel.insert(JsonModel.remove(input, source), target, value);
        }
        final JsonElement rest = JsonModel.remove(input, source);
        if (!model.accepts(rule, rest, target)) {
            return input;
        }
        model.replaced(rule, JsonTrees.join(target), JsonModel.get(rest, target), value);
        return JsonModel.set(rest, target, value);
    }

    private static boolean isEmpty(@NotNull final JsonElement value) {
        return (value.isJsonObject() && value.getAsJsonObject().size() == 0)
                || (value.isJsonArray() && value.getAsJsonArray().isEmpty());
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("transformFieldAt, removeFieldAt and addFieldAt follow the path into objects and lists")
    void pathRules(final long seed) {
        forCases(seed, (random, label) -> {
            final JsonElement input = JsonTrees.tree(random);
            final List<String> path = JsonTrees.path(random);
            final String text = JsonTrees.join(path);

            final JsonElement present = JsonModel.get(input, path);
            final JsonElement transformed = present == null ? input : JsonModel.set(input, path, wrapped(present));
            final AtomicInteger calls = new AtomicInteger();
            check(label + " transformFieldAt(" + text + ")", input,
                    ops -> Rules.transformFieldAt(ops, text, wrapInList(calls)), transformed, List.of());
            assertThat(calls.get()).as(label + " calls").isEqualTo(present == null ? 0 : 2);

            check(label + " removeFieldAt(" + text + ")", input,
                    ops -> Rules.removeFieldAt(ops, text), JsonModel.remove(input, path), List.of());

            final JsonElement value = JsonTrees.value(random, 1);
            final JsonModel model = new JsonModel();
            final JsonElement added = model.addAt("addFieldAt(" + text + ")", input, path, value);
            check(label + " addFieldAt(" + text + ", " + value + ")", input,
                    ops -> Rules.addFieldAt(ops, text, RuleHarness.value(ops, value)), added, model.warnings());
        });
    }

    @NotNull
    private static JsonElement wrapped(@NotNull final JsonElement value) {
        final JsonArray array = new JsonArray();
        array.add(value);
        return array;
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("renameFieldAt renames the last segment inside the same object")
    void renameFieldAt(final long seed) {
        forCases(seed, (random, label) -> {
            final JsonElement input = JsonTrees.tree(random);
            final List<String> path = JsonTrees.path(random);
            final String newName = JsonTrees.name(random);
            final String text = JsonTrees.join(path);
            final JsonModel model = new JsonModel();
            final JsonElement expected = path.size() == 1
                    ? model.rename("renameField(" + text + " -> " + newName + ")", input, text, newName)
                    : model.renameAt("renameFieldAt(" + text + " -> " + newName + ")", input, path, newName);
            check(label + " renameFieldAt(" + text + " -> " + newName + ")", input,
                    ops -> Rules.renameFieldAt(ops, text, newName), expected, model.warnings());
        });
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("the conditions look only at a top-level field, and null counts as present")
    void conditions(final long seed) {
        forCases(seed, (random, label) -> {
            final JsonElement input = JsonTrees.object(random);
            final String name = JsonTrees.name(random);
            final JsonElement field = input.getAsJsonObject().get(name);
            final JsonElement marked = JsonModel.set(input, List.of("z"), new JsonPrimitive(true));

            check(label + " ifFieldExists(" + name + ")", input,
                    ops -> Rules.ifFieldExists(ops, name, Rules.setField(ops, "z", RuleHarness.value(ops,
                            new JsonPrimitive(true)))), field != null ? marked : input, List.of());
            check(label + " ifFieldMissing(" + name + ")", input,
                    ops -> Rules.ifFieldMissing(ops, name, Rules.setField(ops, "z", RuleHarness.value(ops,
                            new JsonPrimitive(true)))), field == null ? marked : input, List.of());
            check(label + " ifFieldExists(" + name + ", function)", input,
                    ops -> Rules.ifFieldExists(ops, name, d -> d.set("z", d.createBoolean(true))),
                    field != null ? marked : input, List.of());
            check(label + " ifFieldMissing(" + name + ", function)", input,
                    ops -> Rules.ifFieldMissing(ops, name, d -> d.set("z", d.createBoolean(true))),
                    field == null ? marked : input, List.of());
        });
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("ifFieldEquals compares numbers by value and never a text with a number")
    void ifFieldEquals(final long seed) {
        final Object[] candidates = {0, 1, 5, -3, 5.0, 2.5, -0.5, 5L, (short) 5, "5", "x", "", true, false,
            new java.math.BigDecimal("2.50"), java.math.BigInteger.valueOf(-3), 2.5f};
        forCases(seed, (random, label) -> {
            final JsonElement input = JsonTrees.object(random);
            final String name = JsonTrees.name(random);
            final Object expectedValue = candidates[random.nextInt(candidates.length)];
            final JsonElement field = input.getAsJsonObject().get(name);
            final boolean equal = field != null && equalTo(field, expectedValue);
            final JsonElement marked = JsonModel.set(input, List.of("z"), new JsonPrimitive(true));
            check(label + " ifFieldEquals(" + name + " == " + expectedValue + ")", input,
                    ops -> Rules.ifFieldEquals(ops, name, expectedValue, d -> d.set("z", d.createBoolean(true))),
                    equal ? marked : input, List.of());
            check(label + " ifFieldEquals(" + name + " == " + expectedValue + ", rule)", input,
                    ops -> Rules.ifFieldEquals(ops, name, expectedValue, Rules.setField(ops, "z",
                            RuleHarness.value(ops, new JsonPrimitive(true)))),
                    equal ? marked : input, List.of());
        });
    }

    /**
     * Equality as the documentation states it: texts equal texts, booleans equal booleans, numbers equal numbers of the
     * same value whatever their type.
     */
    private static boolean equalTo(@NotNull final JsonElement field, @NotNull final Object expected) {
        if (!field.isJsonPrimitive()) {
            return false;
        }
        final JsonPrimitive primitive = field.getAsJsonPrimitive();
        if (expected instanceof String text) {
            return primitive.isString() && primitive.getAsString().equals(text);
        }
        if (expected instanceof Boolean bool) {
            return primitive.isBoolean() && primitive.getAsBoolean() == bool;
        }
        return primitive.isNumber() && new java.math.BigDecimal(primitive.getAsNumber().toString())
                .compareTo(new java.math.BigDecimal(expected.toString())) == 0;
    }
}
