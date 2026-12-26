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


package de.splatgames.aether.datafixers.api.rewrite;

import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.api.fix.Fixes;
import de.splatgames.aether.datafixers.api.optic.Finder;
import de.splatgames.aether.datafixers.api.optic.TestOps;
import de.splatgames.aether.datafixers.api.type.Type;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

/**
 * The documented argument checks of {@link Rules} and {@link Fixes}: every {@code null} argument, every {@code null}
 * element of a composition, every path with an empty segment, and every unsupported value of {@code ifFieldEquals}
 * is rejected when the rule is built, with a message that names the argument.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("Rules and Fixes reject wrong arguments where the rule is built")
@SuppressWarnings("NullAway") // passes null on purpose
class RulesContractTest {

    private static final DynamicOps<Object> OPS = TestOps.INSTANCE;
    private static final Dynamic<Object> VALUE = new Dynamic<>(OPS, "v");
    private static final TypeRewriteRule RULE = Rules.noop();
    private static final Function<Dynamic<?>, Dynamic<?>> FUNCTION = d -> d;
    private static final Function<Dynamic<Object>, Dynamic<Object>> TYPED_FUNCTION = d -> d;

    @NotNull
    private static Arguments call(@NotNull final String name, @NotNull final String parameter,
                                  @NotNull final Executable executable) {
        return Arguments.of(Named.of(name, executable), parameter);
    }

    @Nullable
    private static <T> T none() {
        return null;
    }

    @NotNull
    static Stream<Arguments> nullArguments() {
        return Stream.of(
                call("seq(null)", "rules", () -> Rules.seq((TypeRewriteRule[]) none())),
                call("seqAll(null)", "rules", () -> Rules.seqAll((TypeRewriteRule[]) none())),
                call("choice(null)", "rules", () -> Rules.choice((TypeRewriteRule[]) none())),
                call("checkOnce(null)", "rule", () -> Rules.checkOnce(none())),
                call("tryOnce(null)", "rule", () -> Rules.tryOnce(none())),
                call("all(null, rule)", "ops", () -> Rules.all(none(), RULE)),
                call("all(ops, null)", "rule", () -> Rules.all(OPS, none())),
                call("one(null, rule)", "ops", () -> Rules.one(none(), RULE)),
                call("one(ops, null)", "rule", () -> Rules.one(OPS, none())),
                call("everywhere(null, rule)", "ops", () -> Rules.everywhere(none(), RULE)),
                call("everywhere(ops, null)", "rule", () -> Rules.everywhere(OPS, none())),
                call("bottomUp(null, rule)", "ops", () -> Rules.bottomUp(none(), RULE)),
                call("bottomUp(ops, null)", "rule", () -> Rules.bottomUp(OPS, none())),
                call("topDown(null, rule)", "ops", () -> Rules.topDown(none(), RULE)),
                call("topDown(ops, null)", "rule", () -> Rules.topDown(OPS, none())),
                call("ifType(null, rule)", "targetType", () -> Rules.ifType(none(), RULE)),
                call("ifType(type, null)", "rule", () -> Rules.ifType(Type.STRING, none())),
                call("transformType(null, ...)", "name", () -> Rules.transformType(none(), Type.STRING, s -> s)),
                call("transformType(.., null, ..)", "type", () -> Rules.transformType("n", none(), s -> s)),
                call("transformType(.., null)", "transformer", () -> Rules.transformType("n", Type.STRING, none())),
                call("updateAt(null, ...)", "name", () -> Rules.updateAt(none(), OPS, Finder.field("a"), FUNCTION)),
                call("updateAt(.., null, ..)", "ops", () -> Rules.updateAt("n", none(), Finder.field("a"), FUNCTION)),
                call("updateAt(.., null, fn)", "finder", () -> Rules.updateAt("n", OPS, none(), FUNCTION)),
                call("updateAt(.., null)", "updater", () -> Rules.updateAt("n", OPS, Finder.field("a"), none())),
                call("renameField(null, ..)", "ops", () -> Rules.renameField(none(), "a", "b")),
                call("renameField(.., null, ..)", "oldName", () -> Rules.renameField(OPS, none(), "b")),
                call("renameField(.., null)", "newName", () -> Rules.renameField(OPS, "a", none())),
                call("removeField(null, ..)", "ops", () -> Rules.removeField(none(), "a")),
                call("removeField(.., null)", "fieldName", () -> Rules.removeField(OPS, none())),
                call("addField(null, ..)", "ops", () -> Rules.addField(none(), "a", VALUE)),
                call("addField(.., null, ..)", "fieldName", () -> Rules.addField(OPS, none(), VALUE)),
                call("addField(.., null)", "defaultValue", () -> Rules.addField(OPS, "a", none())),
                call("transformField(null, ..)", "ops", () -> Rules.transformField(none(), "a", FUNCTION)),
                call("transformField(.., null, ..)", "fieldName", () -> Rules.transformField(OPS, none(), FUNCTION)),
                call("transformField(.., null)", "transform", () -> Rules.transformField(OPS, "a", none())),
                call("batch(null, ..)", "ops", () -> Rules.batch(none(), b -> b.remove("a"))),
                call("batch(.., null)", "builder", () -> Rules.batch(OPS, none())),
                call("dynamicTransform(null, ..)", "name", () -> Rules.dynamicTransform(none(), OPS, FUNCTION)),
                call("dynamicTransform(.., null, ..)", "ops", () -> Rules.dynamicTransform("n", none(), FUNCTION)),
                call("dynamicTransform(.., null)", "transform", () -> Rules.dynamicTransform("n", OPS, none())),
                call("setField(null, ..)", "ops", () -> Rules.setField(none(), "a", VALUE)),
                call("setField(.., null, ..)", "fieldName", () -> Rules.setField(OPS, none(), VALUE)),
                call("setField(.., null)", "value", () -> Rules.setField(OPS, "a", none())),
                call("renameFields(null, ..)", "ops", () -> Rules.renameFields(none(), Map.of("a", "b"))),
                call("renameFields(.., null)", "renames", () -> Rules.renameFields(OPS, none())),
                call("removeFields(null, ..)", "ops", () -> Rules.removeFields(none(), "a")),
                call("removeFields(.., null)", "fieldNames", () -> Rules.removeFields(OPS, (String[]) none())),
                call("groupFields(null, ..)", "ops", () -> Rules.groupFields(none(), "t", "a")),
                call("groupFields(.., null, ..)", "targetField", () -> Rules.groupFields(OPS, none(), "a")),
                call("groupFields(.., null)", "sourceFields", () -> Rules.groupFields(OPS, "t", (String[]) none())),
                call("flattenField(null, ..)", "ops", () -> Rules.flattenField(none(), "a")),
                call("flattenField(.., null)", "fieldName", () -> Rules.flattenField(OPS, none())),
                call("moveField(null, ..)", "ops", () -> Rules.moveField(none(), "a", "b")),
                call("moveField(.., null, ..)", "sourcePath", () -> Rules.moveField(OPS, none(), "b")),
                call("moveField(.., null)", "targetPath", () -> Rules.moveField(OPS, "a", none())),
                call("copyField(null, ..)", "ops", () -> Rules.copyField(none(), "a", "b")),
                call("copyField(.., null, ..)", "sourcePath", () -> Rules.copyField(OPS, none(), "b")),
                call("copyField(.., null)", "targetPath", () -> Rules.copyField(OPS, "a", none())),
                call("transformFieldAt(null, ..)", "ops", () -> Rules.transformFieldAt(none(), "a", FUNCTION)),
                call("transformFieldAt(.., null, ..)", "path", () -> Rules.transformFieldAt(OPS, none(), FUNCTION)),
                call("transformFieldAt(.., null)", "transform", () -> Rules.transformFieldAt(OPS, "a", none())),
                call("renameFieldAt(null, ..)", "ops", () -> Rules.renameFieldAt(none(), "a.b", "c")),
                call("renameFieldAt(.., null, ..)", "path", () -> Rules.renameFieldAt(OPS, none(), "c")),
                call("renameFieldAt(.., null)", "newName", () -> Rules.renameFieldAt(OPS, "a.b", none())),
                call("removeFieldAt(null, ..)", "ops", () -> Rules.removeFieldAt(none(), "a")),
                call("removeFieldAt(.., null)", "path", () -> Rules.removeFieldAt(OPS, none())),
                call("addFieldAt(null, ..)", "ops", () -> Rules.addFieldAt(none(), "a", VALUE)),
                call("addFieldAt(.., null, ..)", "path", () -> Rules.addFieldAt(OPS, none(), VALUE)),
                call("addFieldAt(.., null)", "defaultValue", () -> Rules.addFieldAt(OPS, "a", none())),
                call("ifFieldExists(null, .., rule)", "ops", () -> Rules.ifFieldExists(none(), "a", RULE)),
                call("ifFieldExists(.., null, rule)", "fieldName", () -> Rules.ifFieldExists(OPS, none(), RULE)),
                call("ifFieldExists(.., (rule) null)", "rule",
                        () -> Rules.ifFieldExists(OPS, "a", (TypeRewriteRule) none())),
                call("ifFieldExists(.., (function) null)", "transform",
                        () -> Rules.ifFieldExists(OPS, "a", (Function<Dynamic<Object>, Dynamic<Object>>) none())),
                call("ifFieldMissing(null, .., rule)", "ops", () -> Rules.ifFieldMissing(none(), "a", RULE)),
                call("ifFieldMissing(.., null, rule)", "fieldName", () -> Rules.ifFieldMissing(OPS, none(), RULE)),
                call("ifFieldMissing(.., (rule) null)", "rule",
                        () -> Rules.ifFieldMissing(OPS, "a", (TypeRewriteRule) none())),
                call("ifFieldMissing(.., (function) null)", "transform",
                        () -> Rules.ifFieldMissing(OPS, "a", (Function<Dynamic<Object>, Dynamic<Object>>) none())),
                call("ifFieldEquals(null, ..)", "ops", () -> Rules.ifFieldEquals(none(), "a", 1, RULE)),
                call("ifFieldEquals(.., null, ..)", "fieldName", () -> Rules.ifFieldEquals(OPS, none(), 1, RULE)),
                call("ifFieldEquals(.., null value, rule)", "value", () -> Rules.ifFieldEquals(OPS, "a", none(), RULE)),
                call("ifFieldEquals(.., null value, function)", "value",
                        () -> Rules.ifFieldEquals(OPS, "a", none(), TYPED_FUNCTION)),
                call("ifFieldEquals(.., (rule) null)", "rule",
                        () -> Rules.ifFieldEquals(OPS, "a", 1, (TypeRewriteRule) none())),
                call("ifFieldEquals(.., (function) null)", "transform",
                        () -> Rules.ifFieldEquals(OPS, "a", 1, (Function<Dynamic<Object>, Dynamic<Object>>) none())),
                call("conditionalTransform(null, ..)", "ops",
                        () -> Rules.conditionalTransform(none(), d -> true, TYPED_FUNCTION)),
                call("conditionalTransform(.., null, ..)", "condition",
                        () -> Rules.conditionalTransform(OPS, none(), TYPED_FUNCTION)),
                call("conditionalTransform(.., null)", "transform",
                        () -> Rules.conditionalTransform(OPS, d -> true, none())),
                call("log(null, rule)", "message", () -> Rules.log(none(), RULE)),
                call("log(message, null)", "rule", () -> Rules.log("m", none())),
                call("log(.., .., null)", "logger", () -> Rules.log("m", RULE, none())),
                call("Fixes.composite(null, ..)", "name", () -> Fixes.composite(none(), RULE)),
                call("Fixes.conditional(null, ..)", "name", () -> Fixes.conditional(none(), t -> true, RULE)),
                call("Fixes.conditional(.., null, ..)", "condition", () -> Fixes.conditional("n", none(), RULE)),
                call("Fixes.conditional(.., null)", "rule", () -> Fixes.conditional("n", t -> true, none())),
                call("Fixes.renameField(.., null type)", "containerType",
                        () -> Fixes.renameField(OPS, "a", "b", none())),
                call("Fixes.removeField(.., null type)", "containerType", () -> Fixes.removeField(OPS, "a", none())),
                call("Fixes.transformField(.., null type)", "containerType",
                        () -> Fixes.transformField(OPS, "a", FUNCTION, none()))
        );
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("nullArguments")
    @DisplayName("a null argument throws NullPointerException naming it")
    void rejectsNullArgument(@NotNull final Executable call, @NotNull final String parameter) {
        assertThatNullPointerException().isThrownBy(call::execute).withMessageContaining(parameter);
    }

    @NotNull
    static Stream<Arguments> nullElements() {
        return Stream.of(
                call("seq(rule, null)", "rules[1]", () -> Rules.seq(RULE, null)),
                call("seq(null)", "rules[0]", () -> Rules.seq(new TypeRewriteRule[]{null})),
                call("seq(null, rule, rule)", "rules[0]", () -> Rules.seq(null, RULE, RULE)),
                call("seqAll(rule, null)", "rules[1]", () -> Rules.seqAll(RULE, null)),
                call("seqAll(null)", "rules[0]", () -> Rules.seqAll(new TypeRewriteRule[]{null})),
                call("choice(rule, null)", "rules[1]", () -> Rules.choice(RULE, null)),
                call("choice(null)", "rules[0]", () -> Rules.choice(new TypeRewriteRule[]{null})),
                call("Fixes.composite(name, rule, null)", "rules[1]", () -> Fixes.composite("n", RULE, null))
        );
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("nullElements")
    @DisplayName("a null element of a composition throws NullPointerException naming its index")
    void rejectsNullElement(@NotNull final Executable call, @NotNull final String element) {
        assertThatNullPointerException().isThrownBy(call::execute).withMessage(element + " must not be null");
    }

    @NotNull
    static Stream<Arguments> pathRules() {
        return Stream.of(
                Arguments.of(Named.of("moveField source", (PathRule) p -> Rules.moveField(OPS, p, "b"))),
                Arguments.of(Named.of("moveField target", (PathRule) p -> Rules.moveField(OPS, "b", p))),
                Arguments.of(Named.of("copyField source", (PathRule) p -> Rules.copyField(OPS, p, "b"))),
                Arguments.of(Named.of("copyField target", (PathRule) p -> Rules.copyField(OPS, "b", p))),
                Arguments.of(Named.of("transformFieldAt", (PathRule) p -> Rules.transformFieldAt(OPS, p, FUNCTION))),
                Arguments.of(Named.of("renameFieldAt", (PathRule) p -> Rules.renameFieldAt(OPS, p, "n"))),
                Arguments.of(Named.of("removeFieldAt", (PathRule) p -> Rules.removeFieldAt(OPS, p))),
                Arguments.of(Named.of("addFieldAt", (PathRule) p -> Rules.addFieldAt(OPS, p, VALUE)))
        );
    }

    /**
     * Builds a rule from a path.
     */
    @FunctionalInterface
    private interface PathRule {
        @NotNull
        TypeRewriteRule build(@NotNull final String path);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("pathRules")
    @DisplayName("a path with an empty segment throws IllegalArgumentException that quotes the path")
    void rejectsEmptySegments(@NotNull final PathRule rule) {
        for (final String path : List.of("", ".", "a.", ".a", "a..b", "..", "a.b.")) {
            assertThatIllegalArgumentException().as(path).isThrownBy(() -> rule.build(path))
                    .withMessage("path must not have an empty segment: '" + path + "'");
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("pathRules")
    @DisplayName("a path of any other text is accepted, also with spaces, numbers and surrogate pairs")
    void acceptsOtherPaths(@NotNull final PathRule rule) {
        for (final String path : List.of("a", "a.b", " ", "0.1.2", "\uD83D\uDE00.x", "-1", "a b.c d", "01.\t")) {
            rule.build(path);
        }
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"char", "list", "object", "atomic"})
    @DisplayName("ifFieldEquals rejects a value that is no text, boolean or supported number")
    void ifFieldEqualsRejectsOtherValues(@NotNull final String kind) {
        final Object value = switch (kind) {
            case "char" -> 'c';
            case "list" -> List.of(1);
            case "object" -> new Object();
            default -> new java.util.concurrent.atomic.AtomicInteger(1);
        };
        assertThatIllegalArgumentException()
                .isThrownBy(() -> Rules.ifFieldEquals(OPS, "a", value, RULE))
                .withMessageContaining(value.getClass().getName());
        assertThatIllegalArgumentException()
                .isThrownBy(() -> Rules.ifFieldEquals(OPS, "a", value, TYPED_FUNCTION))
                .withMessageContaining(value.getClass().getName());
    }
}
