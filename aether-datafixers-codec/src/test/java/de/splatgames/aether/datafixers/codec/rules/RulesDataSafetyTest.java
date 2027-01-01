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

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.gson.JsonParser;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.api.fix.DataFixerContext;
import de.splatgames.aether.datafixers.api.fix.Fixes;
import de.splatgames.aether.datafixers.api.rewrite.RuleWarnings;
import de.splatgames.aether.datafixers.api.rewrite.Rules;
import de.splatgames.aether.datafixers.api.rewrite.TypeRewriteRule;
import de.splatgames.aether.datafixers.api.type.Type;
import de.splatgames.aether.datafixers.api.type.Typed;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.codec.json.jackson.JacksonJsonOps;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

/**
 * Checks on real data trees that {@link Rules} change what they should and never lose a value without a warning. Every
 * case runs with Gson and with Jackson.
 */
@DisplayName("Rules on Gson and Jackson data")
class RulesDataSafetyTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /**
     * Creates a rule for the ops of a format; {@code seven} is the number 7 in that format.
     */
    @FunctionalInterface
    private interface RuleFactory {
        TypeRewriteRule create(DynamicOps<Object> ops, Dynamic<Object> seven);
    }

    /**
     * Collects the warnings of a rule.
     */
    private static final class Warnings implements DataFixerContext {
        private final List<String> messages = new ArrayList<>();

        @Override
        public void info(@NotNull final String message, @Nullable final Object... args) {
            // not needed
        }

        @Override
        public void warn(@NotNull final String message, @Nullable final Object... args) {
            this.messages.add(message);
        }
    }

    /**
     * Applies a rule in both formats, compares the data, and returns the warnings, which are the same for both. The
     * JSON is written with single quotes.
     */
    private static List<String> check(final String before, final String after, final RuleFactory factory) {
        final String input = before.replace('\'', '"');
        final String expected = after.replace('\'', '"');
        final Warnings gson = new Warnings();
        assertThat(apply(GsonOps.INSTANCE, JsonParser.parseString(input), factory, gson))
                .as("Gson").isEqualTo(JsonParser.parseString(expected));
        final Warnings jackson = new Warnings();
        try {
            assertThat(apply(JacksonJsonOps.INSTANCE, MAPPER.readTree(input), factory, jackson))
                    .as("Jackson").isEqualTo(MAPPER.readTree(expected));
        } catch (final JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
        assertThat(jackson.messages).isEqualTo(gson.messages);
        return gson.messages;
    }

    /**
     * Checks a rule that changes the data and has nothing to warn about.
     */
    private static void checkQuiet(final String before, final String after, final RuleFactory factory) {
        assertThat(check(before, after, factory)).isEmpty();
    }

    /**
     * Checks a rule that cannot write: the data stays, and one warning says so.
     */
    private static void checkRefused(final String data, final RuleFactory factory) {
        assertThat(check(data, data, factory)).singleElement().asString().contains("nothing was changed");
    }

    @SuppressWarnings("unchecked")
    private static Object apply(final DynamicOps<?> formatOps, final Object data, final RuleFactory factory,
                                final DataFixerContext context) {
        final DynamicOps<Object> ops = (DynamicOps<Object>) formatOps;
        final TypeRewriteRule rule = factory.create(ops, new Dynamic<>(ops, ops.createInt(7)));
        final Typed<Dynamic<?>> input = new Typed<>(Type.PASSTHROUGH, new Dynamic<>(ops, data));
        final Optional<Typed<?>> result = RuleWarnings.callWith(context, () -> rule.rewrite(input.type(), input));
        assertThat(result).as("a field rule always matches").isPresent();
        return ((Dynamic<?>) result.orElseThrow().value()).value();
    }

    @Nested
    @DisplayName("A digit in a path")
    class Indices {

        @Test
        void isAnIndexOnAList() {
            checkQuiet("{'items':[{'a':1},{'a':2}]}", "{'items':[{'a':1,'y':7},{'a':2}]}",
                    (ops, seven) -> Rules.addFieldAt(ops, "items.0.y", seven));
            checkQuiet("{'items':[{'a':1},{'a':2}]}", "{'items':[{'a':1},{'a':2}]}",
                    (ops, seven) -> Rules.addFieldAt(ops, "items.0.a", seven));
            checkQuiet("{'items':[{'a':1},{'a':2}]}", "{'items':[{'a':1},{'a':7}]}",
                    (ops, seven) -> Rules.transformFieldAt(ops, "items.1.a", d -> seven));
            checkQuiet("{'items':[{'a':1}]}", "{'items':[{'b':1}]}",
                    (ops, seven) -> Rules.renameFieldAt(ops, "items.0.a", "b"));
            checkQuiet("{'items':[1,2]}", "{'items':[2]}",
                    (ops, seven) -> Rules.removeFieldAt(ops, "items.0"));
            checkQuiet("[{'a':1}]", "[{}]", (ops, seven) -> Rules.removeFieldAt(ops, "0.a"));
        }

        @Test
        void worksForMoveAndCopy() {
            checkQuiet("{'x':5,'items':[{'a':1},{'a':2}]}", "{'items':[{'a':1,'x':5},{'a':2}]}",
                    (ops, seven) -> Rules.moveField(ops, "x", "items.0.x"));
            checkQuiet("{'x':5,'items':[{'a':1}]}", "{'x':5,'items':[{'a':1,'x':5}]}",
                    (ops, seven) -> Rules.copyField(ops, "x", "items.0.x"));
            checkQuiet("{'items':[1,2]}", "{'items':[2],'first':1}",
                    (ops, seven) -> Rules.moveField(ops, "items.0", "first"));
            checkQuiet("{'items':[{'a':1},{'b':2},{'c':3}]}", "{'items':[{'b':2},{'c':3,'old':{'a':1}}]}",
                    (ops, seven) -> Rules.moveField(ops, "items.0", "items.1.old"));
            checkQuiet("{'items':[1,2]}", "{'items':[{'value':1},2]}",
                    (ops, seven) -> Rules.moveField(ops, "items.0", "items.0.value"));
        }

        @Test
        void isAFieldNameOnAnObject() {
            final String players = "{'players':{'123':{'x':1}}}";
            checkQuiet(players, "{'players':{'123':{'x':7}}}",
                    (ops, seven) -> Rules.transformFieldAt(ops, "players.123.x", d -> seven));
            checkQuiet(players, players, (ops, seven) -> Rules.addFieldAt(ops, "players.123.x", seven));
            checkQuiet(players, "{'players':{'123':{'y':1}}}",
                    (ops, seven) -> Rules.renameFieldAt(ops, "players.123.x", "y"));
            checkQuiet(players, "{'players':{'123':{}}}",
                    (ops, seven) -> Rules.removeFieldAt(ops, "players.123.x"));
            checkQuiet("{}", "{'players':{'0':{'x':7}}}",
                    (ops, seven) -> Rules.addFieldAt(ops, "players.0.x", seven));
        }

        @ParameterizedTest
        @ValueSource(strings = {"items.5.y", "items.2", "items.name", "items.name.y", "items.99999999999.y", "items.01.y"})
        void neverReplacesAList(final String path) {
            checkRefused("{'x':5,'items':[{'a':1},{'a':2}]}", (ops, seven) -> Rules.addFieldAt(ops, path, seven));
            checkRefused("{'x':5,'items':[{'a':1},{'a':2}]}", (ops, seven) -> Rules.moveField(ops, "x", path));
            checkRefused("{'x':5,'items':[{'a':1},{'a':2}]}", (ops, seven) -> Rules.copyField(ops, "x", path));
            checkQuiet("{'items':[{'a':1},{'a':2}]}", "{'items':[{'a':1},{'a':2}]}",
                    (ops, seven) -> Rules.removeFieldAt(ops, path));
        }

        @Test
        void mayBeLargerThanAnInt() {
            checkQuiet("{'a':{}}", "{'a':{}}", (ops, seven) -> Rules.removeFieldAt(ops, "a.99999999999.b"));
            checkQuiet("{'a':{'99999999999':1}}", "{'a':{'99999999999':7}}",
                    (ops, seven) -> Rules.transformFieldAt(ops, "a.99999999999", d -> seven));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"w..a", "w.", ".w", "", "."})
    @DisplayName("A path with an empty segment is rejected when the rule is created")
    void emptySegment(final String path) {
        final GsonOps ops = GsonOps.INSTANCE;
        final Dynamic<com.google.gson.JsonElement> value = new Dynamic<>(ops, ops.createInt(1));
        assertThatIllegalArgumentException().isThrownBy(() -> Rules.addFieldAt(ops, path, value));
        assertThatIllegalArgumentException().isThrownBy(() -> Rules.removeFieldAt(ops, path));
        assertThatIllegalArgumentException().isThrownBy(() -> Rules.renameFieldAt(ops, path, "x"));
        assertThatIllegalArgumentException().isThrownBy(() -> Rules.transformFieldAt(ops, path, d -> d));
        assertThatIllegalArgumentException().isThrownBy(() -> Rules.moveField(ops, path, "x"));
        assertThatIllegalArgumentException().isThrownBy(() -> Rules.moveField(ops, "x", path));
        assertThatIllegalArgumentException().isThrownBy(() -> Rules.copyField(ops, path, "x"));
        assertThatIllegalArgumentException().isThrownBy(() -> Rules.copyField(ops, "x", path));
    }

    @Nested
    @DisplayName("Data that is no object")
    class WrongShape {

        @ParameterizedTest
        @ValueSource(strings = {"[1,2]", "'text'", "7", "true"})
        void staysAtTheTopLevel(final String data) {
            checkRefused(data, (ops, seven) -> Rules.addField(ops, "a", seven));
            checkRefused(data, (ops, seven) -> Rules.setField(ops, "a", seven));
            checkRefused(data, (ops, seven) -> Rules.batch(ops, b -> b.setStatic("a", seven)));
            checkRefused(data, (ops, seven) -> Rules.batch(ops, b -> b.set("a", d -> seven)));
            checkRefused(data, (ops, seven) -> Rules.batch(ops, b -> b.addIfMissingStatic("a", seven)));
            checkRefused(data, (ops, seven) -> Rules.groupFields(ops, "position", "x", "y"));
            checkRefused(data, (ops, seven) -> Rules.addFieldAt(ops, "a.b", seven));
            checkRefused(data, (ops, seven) -> Fixes.addField(ops, "a", Type.INT, () -> 7, Type.PASSTHROUGH));
            checkQuiet(data, data, (ops, seven) -> Rules.renameField(ops, "a", "b"));
            checkQuiet(data, data, (ops, seven) -> Rules.moveField(ops, "a", "b"));
        }

        @ParameterizedTest
        @ValueSource(strings = {"'10,20'", "7", "false", "[1]"})
        void staysInTheMiddleOfAPath(final String value) {
            final String data = "{'x':1,'pos':" + value + "}";
            checkRefused(data, (ops, seven) -> Rules.addFieldAt(ops, "pos.x", seven));
            checkRefused(data, (ops, seven) -> Rules.moveField(ops, "x", "pos.x"));
            checkRefused(data, (ops, seven) -> Rules.copyField(ops, "x", "pos.x"));
            checkRefused(data, (ops, seven) -> Rules.moveField(ops, "x", "pos.deep.x"));
        }

        @Test
        void namesTheParentThatIsInTheWay() {
            assertThat(check("{'a':{'b':'text'}}", "{'a':{'b':'text'}}",
                    (ops, seven) -> Rules.addFieldAt(ops, "a.b.c", seven)))
                    .containsExactly("addFieldAt(a.b.c): nothing was changed, because 'a.b' is a text and not an object");
        }

        @Test
        void givesWayIfItIsNull() {
            checkQuiet("{'w':null}", "{'w':{'a':7}}", (ops, seven) -> Rules.addFieldAt(ops, "w.a", seven));
            checkQuiet("{'a':1,'w':null}", "{'w':{'a':1}}", (ops, seven) -> Rules.moveField(ops, "a", "w.a"));
            checkQuiet("{'a':1,'w':null}", "{'a':1,'w':{'a':1}}", (ops, seven) -> Rules.copyField(ops, "a", "w.a"));
            checkQuiet("null", "{'a':7}", (ops, seven) -> Rules.addField(ops, "a", seven));
            checkQuiet("null", "{'a':7}", (ops, seven) -> Rules.setField(ops, "a", seven));
            checkQuiet("null", "{'a':7}", (ops, seven) -> Rules.batch(ops, b -> b.setStatic("a", seven)));
            checkQuiet("null", "null", (ops, seven) -> Rules.groupFields(ops, "g", "a"));
        }
    }

    @Nested
    @DisplayName("groupFields")
    class Group {

        @Test
        void changesNothingWithoutAnySource() {
            checkQuiet("{'theme':'dark'}", "{'theme':'dark'}",
                    (ops, seven) -> Rules.groupFields(ops, "window", "width", "height"));
            checkQuiet("{'position':{'x':1,'y':2}}", "{'position':{'x':1,'y':2}}",
                    (ops, seven) -> Rules.groupFields(ops, "position", "x", "y"));
        }

        @Test
        void givesTheSameResultForASecondRun() {
            checkQuiet("{'x':1,'y':2}", "{'position':{'x':1,'y':2}}", (ops, seven) -> Rules.seq(
                    Rules.groupFields(ops, "position", "x", "y"), Rules.groupFields(ops, "position", "x", "y")));
        }

        @Test
        void takesTheSourcesThatAreThere() {
            checkQuiet("{'x':1}", "{'position':{'x':1}}", (ops, seven) -> Rules.groupFields(ops, "position", "x", "y"));
        }

        @Test
        void movesATargetThatIsASource() {
            checkQuiet("{'size':1,'unit':'px'}", "{'size':{'size':1,'unit':'px'}}",
                    (ops, seven) -> Rules.groupFields(ops, "size", "size", "unit"));
        }

        @Test
        void warnsAboutAnExistingTarget() {
            assertThat(check("{'a':1,'g':{'x':1}}", "{'g':{'a':1}}", (ops, seven) -> Rules.groupFields(ops, "g", "a", "b")))
                    .containsExactly("groupFields(g): 'g' already had another value, which was replaced and is lost");
        }
    }

    @Nested
    @DisplayName("A target that already has a value")
    class ExistingTarget {

        private void checkLoss(final String before, final String after, final String target, final RuleFactory factory) {
            assertThat(check(before, after, factory)).singleElement().asString()
                    .contains("'" + target + "' already had another value, which was replaced and is lost");
        }

        @Test
        void isReplacedWithAWarning() {
            checkLoss("{'old':1,'new':2}", "{'new':1}", "new", (ops, seven) -> Rules.renameField(ops, "old", "new"));
            checkLoss("{'old':1,'new':2}", "{'new':1}", "new",
                    (ops, seven) -> Rules.renameFields(ops, Map.of("old", "new")));
            checkLoss("{'old':1,'new':2}", "{'new':1}", "new",
                    (ops, seven) -> Rules.batch(ops, b -> b.rename("old", "new")));
            checkLoss("{'a':{'old':1,'new':2}}", "{'a':{'new':1}}", "new",
                    (ops, seven) -> Rules.renameFieldAt(ops, "a.old", "new"));
            checkLoss("{'old':1,'a':{'new':2}}", "{'a':{'new':1}}", "a.new",
                    (ops, seven) -> Rules.moveField(ops, "old", "a.new"));
            checkLoss("{'old':1,'a':{'new':2}}", "{'old':1,'a':{'new':1}}", "a.new",
                    (ops, seven) -> Rules.copyField(ops, "old", "a.new"));
            checkLoss("{'a':{'b':1,'c':2}}", "{'a':1}", "a", (ops, seven) -> Rules.moveField(ops, "a.b", "a"));
            checkLoss("{'x':2,'pos':{'x':1}}", "{'x':1}", "x", (ops, seven) -> Rules.flattenField(ops, "pos"));
        }

        @Test
        @DisplayName("flattenField writes control characters of a field name from the data as their codes")
        void flattenFieldNameWithControlCharacters() {
            final String key = "x\\r\\n2026-12-29 INFO started\\u001b[2K\\u202e";

            assertThat(check("{'" + key + "':2,'pos':{'" + key + "':1}}", "{'" + key + "':1}",
                    (ops, seven) -> Rules.flattenField(ops, "pos")))
                    .containsExactly("flattenField(pos): 'x\\u000D\\u000A2026-12-29 INFO started\\u001B[2K\\u202E'"
                            + " already had another value, which was replaced and is lost");
        }

        @Test
        @DisplayName("flattenField names a long field name from the data by its start and its length")
        void flattenFieldLongName() {
            final String key = "k".repeat(5_000);

            assertThat(check("{'" + key + "':2,'pos':{'" + key + "':1}}", "{'" + key + "':1}",
                    (ops, seven) -> Rules.flattenField(ops, "pos")))
                    .containsExactly("flattenField(pos): '" + "k".repeat(100) + "...' (a name of 5000 characters)"
                            + " already had another value, which was replaced and is lost");
        }

        @Test
        void isNoLossIfNothingDifferentIsThere() {
            checkQuiet("{'old':1,'new':1}", "{'new':1}", (ops, seven) -> Rules.renameField(ops, "old", "new"));
            checkQuiet("{'old':1,'new':null}", "{'new':1}", (ops, seven) -> Rules.renameField(ops, "old", "new"));
            checkQuiet("{'old':1}", "{'old':1}", (ops, seven) -> Rules.renameField(ops, "old", "old"));
            checkQuiet("{'old':1}", "{'old':1}", (ops, seven) -> Rules.moveField(ops, "old", "old"));
            checkQuiet("{'a':{'b':1}}", "{'a':1}", (ops, seven) -> Rules.moveField(ops, "a.b", "a"));
            checkQuiet("{'a':1}", "{'a':{'b':1}}", (ops, seven) -> Rules.moveField(ops, "a", "a.b"));
            checkQuiet("{'a':{'x':1}}", "{'a':{'b':{'x':1}}}", (ops, seven) -> Rules.moveField(ops, "a", "a.b"));
            checkQuiet("{'a':[1,2]}", "{'a':{'0':[1,2]}}", (ops, seven) -> Rules.moveField(ops, "a", "a.0"));
        }

        @Test
        void followsTheOrderOfTheMap() {
            final Map<String, String> renames = new LinkedHashMap<>();
            renames.put("b", "c");
            renames.put("a", "b");
            checkQuiet("{'a':1,'b':2}", "{'b':1,'c':2}", (ops, seven) -> Rules.renameFields(ops, renames));
        }
    }

    @Nested
    @DisplayName("ifFieldEquals")
    class Equals {

        private void checkMatch(final Object expected, final String value, final boolean matches) {
            final String before = "{'v':" + value + "}";
            final String after = matches ? "{'v':" + value + ",'m':7}" : before;
            checkQuiet(before, after,
                    (ops, seven) -> Rules.ifFieldEquals(ops, "v", expected, Rules.setField(ops, "m", seven)));
            checkQuiet(before, after, (ops, seven) -> Rules.ifFieldEquals(ops, "v", expected, d -> d.set("m", seven)));
        }

        @Test
        void comparesNumbersByValue() {
            this.checkMatch(5, "5", true);
            this.checkMatch(5, "5.0", true);
            this.checkMatch(5, "5.7", false);
            this.checkMatch(5.0, "5", true);
            this.checkMatch(705032704, "5000000000", false);
            this.checkMatch((short) 5, "5", true);
            this.checkMatch((byte) 5, "5", true);
            this.checkMatch((byte) 5, "261", false);
            this.checkMatch(0.1f, "0.1", true);
            this.checkMatch(0.1f, "0.10000000149011612", true);
            this.checkMatch(0.1f, "0.2", false);
            this.checkMatch(0.1, "0.1", true);
            this.checkMatch(9007199254740993L, "9007199254740993", true);
            this.checkMatch(9007199254740993L, "9007199254740992", false);
            this.checkMatch(new BigInteger("123456789012345678901234567890"), "123456789012345678901234567890", true);
            this.checkMatch(new BigDecimal("1.50"), "1.5", true);
            this.checkMatch(Double.NaN, "5", false);
        }

        @Test
        void comparesTextsAndBooleans() {
            this.checkMatch("5", "'5'", true);
            this.checkMatch(5, "'5'", false);
            this.checkMatch("5", "5", false);
            this.checkMatch(true, "true", true);
            this.checkMatch(true, "false", false);
            this.checkMatch("a", "null", false);
        }

        @Test
        void rejectsOtherTypesWhenTheRuleIsCreated() {
            assertThatIllegalArgumentException().isThrownBy(
                    () -> Rules.ifFieldEquals(GsonOps.INSTANCE, "v", 'c', Rules.noop())).withMessageContaining("Character");
            assertThatIllegalArgumentException().isThrownBy(
                    () -> Rules.ifFieldEquals(GsonOps.INSTANCE, "v", List.of(), d -> d));
        }
    }

    @Nested
    @DisplayName("Traversals")
    class Traversals {

        private static final GsonOps OPS = GsonOps.INSTANCE;

        private String applyTo(final Type<?> type, final TypeRewriteRule rule) {
            @SuppressWarnings("unchecked") final Type<Object> untyped = (Type<Object>) type;
            return ((Dynamic<?>) rule.apply(new Typed<>(untyped, new Dynamic<>(OPS, JsonParser.parseString("{\"x\":5}"))))
                    .value()).value().toString();
        }

        @Test
        void visitANamedValueOnce() {
            final TypeRewriteRule twice = Rules.transformField(OPS, "x",
                    d -> d.createInt(d.asInt().result().orElseThrow() * 2));
            final Type<Dynamic<?>> named = Type.named("player", Type.PASSTHROUGH);
            for (final Type<?> type : List.of(named, Type.named("outer", named))) {
                assertThat(this.applyTo(type, twice)).isEqualTo("{\"x\":10}");
                assertThat(this.applyTo(type, Rules.everywhere(OPS, twice))).isEqualTo("{\"x\":10}");
                assertThat(this.applyTo(type, Rules.topDown(OPS, twice))).isEqualTo("{\"x\":10}");
                assertThat(this.applyTo(type, Rules.bottomUp(OPS, twice))).isEqualTo("{\"x\":10}");
            }
        }

        @Test
        void seeTheChildrenOfANamedList() {
            final TypeRewriteRule twice = Rules.transformType("double", Type.INT, n -> n * 2);
            final Type<List<Integer>> list = Type.list(Type.INT);
            for (final Type<List<Integer>> type
                    : List.of(Type.named("l", list), Type.named("outer", Type.named("l", list)))) {
                final Typed<List<Integer>> input = new Typed<>(type, List.of(1, 2));
                final Typed<?> all = Rules.all(OPS, twice).applyOrThrow(input);
                assertThat(all.value()).isEqualTo(List.of(2, 4));
                assertThat(all.type()).isSameAs(type);
                assertThat(Rules.one(OPS, twice).applyOrThrow(input).value()).isEqualTo(List.of(2, 2));
                assertThat(Rules.everywhere(OPS, twice).applyOrThrow(input).value()).isEqualTo(List.of(2, 4));
            }
            assertThat(Type.named("l", list).describe()).isEqualTo("l=" + list.describe());
        }

        @Test
        void reachNestedValuesInWalkRecursive() {
            final Typed<List<List<Integer>>> input =
                    new Typed<>(Type.list(Type.list(Type.INT)), List.of(List.of(1, 2)));
            final TypeRewriteRule rule = Fixes.walkRecursive("double", OPS, Type.INT,
                    typed -> new Typed<>(Type.INT, (Integer) typed.value() * 2));
            assertThat(rule.apply(input).value()).isEqualTo(List.of(List.of(2, 4)));
        }

        @Test
        @SuppressWarnings("deprecation")
        void handleOnlyTheRootWithoutOps() {
            final TypeRewriteRule rule = Fixes.walkRecursive("double", Type.INT,
                    typed -> new Typed<>(Type.INT, (Integer) typed.value() * 2));
            assertThat(rule.apply(new Typed<>(Type.list(Type.INT), List.of(1))).value()).isEqualTo(List.of(1));
            assertThat(rule.apply(new Typed<>(Type.INT, 1)).value()).isEqualTo(2);
        }
    }

    @Nested
    @DisplayName("Examples of the Javadoc")
    class Examples {

        private static <D> Dynamic<D> withLevel(final Dynamic<D> player) {
            final Dynamic<D> experience = player.get("experience");
            final int xp = experience == null ? 0 : experience.asInt().orElse(0);
            final int level = Math.max(1, (int) Math.sqrt(xp / 100.0));
            return player.set("level", player.createInt(level));
        }

        @Test
        void computeLevel() {
            checkQuiet("{'experience':900}", "{'experience':900,'level':3}",
                    (ops, seven) -> Rules.dynamicTransform("computeLevel", ops, dynamic -> withLevel(dynamic)));
        }

        @Test
        void addDefaultScore() {
            checkQuiet("{'name':'Alice'}", "{'name':'Alice','score':0}", (ops, seven) -> TypeRewriteRule.identity()
                    .andThen(Rules.addField(ops, "score", new Dynamic<>(ops, ops.createInt(0)))));
        }

        @Test
        void restrictAFixToAType() {
            final TypeRewriteRule genericFix = Rules.dynamicTransform("fix", GsonOps.INSTANCE,
                    d -> d.createInt(d.asInt().orElse(0) + 1));
            final Type<Integer> scoreType = Type.named("score", Type.INT);
            final TypeRewriteRule scoreFix = genericFix.ifType(scoreType);
            assertThat(scoreFix.apply(new Typed<>(scoreType, 1)).value()).isEqualTo(2);
            assertThat(scoreFix.apply(new Typed<>(Type.INT, 1)).value()).isEqualTo(1);
        }

        @Test
        void fixTypeEverywhere() {
            checkQuiet("{'timestamp':5}", "{'timestamp':0}", (ops, seven) -> Fixes.fixTypeEverywhere("resetTimestamp", ops,
                    Type.PASSTHROUGH, dynamic -> dynamic.update("timestamp", old -> old.createInt(0))));
        }
    }
}
