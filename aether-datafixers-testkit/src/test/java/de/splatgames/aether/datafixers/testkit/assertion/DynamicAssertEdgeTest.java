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

package de.splatgames.aether.datafixers.testkit.assertion;

import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.testkit.testsupport.Tree;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.Objects;
import java.util.stream.Stream;

import static de.splatgames.aether.datafixers.testkit.assertion.AetherAssertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Edge cases of {@link DynamicAssert} that its documentation decides, in each of the six formats.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("DynamicAssert edge cases in each format")
class DynamicAssertEdgeTest {

    @NotNull
    static Stream<String> formats() {
        return Tree.formatNames();
    }

    @NotNull
    private static <T> Dynamic<T> object(@NotNull final DynamicOps<T> ops, @NotNull final Object... keysAndValues) {
        T map = ops.emptyMap();
        for (int index = 0; index < keysAndValues.length; index += 2) {
            @SuppressWarnings("unchecked") final T value = (T) keysAndValues[index + 1];
            map = ops.set(map, (String) keysAndValues[index], value);
        }
        return new Dynamic<>(ops, map);
    }

    @NotNull
    private static DynamicOps<?> ops(@NotNull final String format) {
        return Objects.requireNonNull(Tree.FORMATS.get(format), format);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("formats")
    @DisplayName("hasField passes for a field whose value is null (not in TOML, which drops a null field)")
    void hasFieldPassesForNullValue(@NotNull final String format) {
        Assumptions.assumeFalse("jackson-toml".equals(format), "TOML has no null; set leaves the field out");
        nullField(ops(format));
    }

    private static <T> void nullField(@NotNull final DynamicOps<T> ops) {
        final Dynamic<T> data = object(ops, "gone", ops.empty(), "name", ops.createString("Alice"));

        assertThatCode(() -> assertThat(data).hasField("gone").hasFields("gone", "name").hasOnlyFields("name", "gone"))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> assertThat(data).doesNotHaveField("gone")).isInstanceOf(AssertionError.class);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("formats")
    @DisplayName("hasField on a value that is no object fails and lists no fields")
    void hasFieldOnScalarFails(@NotNull final String format) {
        scalarHasField(ops(format));
    }

    private static <T> void scalarHasField(@NotNull final DynamicOps<T> ops) {
        final Dynamic<T> data = new Dynamic<>(ops, ops.createString("text"));

        assertThatThrownBy(() -> assertThat(data).hasField("name")).isInstanceOf(AssertionError.class)
                .hasMessage("Expected to have field 'name' but it was not found. Available fields: (none)");
        assertThatThrownBy(() -> assertThat(data).isMap()).isInstanceOf(AssertionError.class)
                .hasMessage("Expected to be a map but was: string: text");
        assertThatThrownBy(() -> assertThat(data).hasSize(1)).isInstanceOf(AssertionError.class)
                .hasMessage("Expected to be a list but was: string: text");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("formats")
    @DisplayName("atPath does not move into a list, and names the step that failed")
    void atPathStopsAtList(@NotNull final String format) {
        pathIntoList(ops(format));
    }

    private static <T> void pathIntoList(@NotNull final DynamicOps<T> ops) {
        final Dynamic<T> data = object(ops, "items", ops.createList(Stream.of(ops.createString("sword"))),
                "window", object(ops, "width", ops.createInt(800)).value());

        assertThatThrownBy(() -> assertThat(data).atPath("items.0")).isInstanceOf(AssertionError.class)
                .hasMessage("Path 'items.0' not found: field '0' does not exist at 'items'. Available fields: (none)");
        assertThatThrownBy(() -> assertThat(data).atPath("window.height")).isInstanceOf(AssertionError.class)
                .hasMessage("Path 'window.height' not found: field 'height' does not exist at 'window'. "
                        + "Available fields: width");
        assertThatCode(() -> assertThat(data).atPath("window.width").hasIntValue(800)).doesNotThrowAnyException();
        assertThatThrownBy(() -> assertThat(data).atPath("window.width").hasIntValue(801))
                .isInstanceOf(AssertionError.class).hasMessage("Expected at 'window.width' to be 801 but was 800");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("formats")
    @DisplayName("atPath reads an empty part of the path as a field without a name, at the end as well")
    void atPathKeepsEmptyParts(@NotNull final String format) {
        emptyParts(ops(format));
    }

    private static <T> void emptyParts(@NotNull final DynamicOps<T> ops) {
        final Dynamic<T> data = object(ops, "window", object(ops, "width", ops.createInt(800)).value());

        assertThatThrownBy(() -> assertThat(data).atPath("window.")).isInstanceOf(AssertionError.class)
                .hasMessage("Path 'window.' not found: field '' does not exist at 'window'. Available fields: width");
        assertThatThrownBy(() -> assertThat(data).atPath("window.width..")).isInstanceOf(AssertionError.class)
                .hasMessageStartingWith("Path 'window.width..' not found: field '' does not exist at 'window.width'.");
        assertThatThrownBy(() -> assertThat(data).atPath(".window")).isInstanceOf(AssertionError.class)
                .hasMessage("Path '.window' not found: field '' does not exist at ''. Available fields: window");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("formats")
    @DisplayName("a list check names an entry of another type")
    void listCheckNamesWrongEntry(@NotNull final String format) {
        mixedList(ops(format));
    }

    private static <T> void mixedList(@NotNull final DynamicOps<T> ops) {
        final Dynamic<T> data = object(ops, "list",
                ops.createList(Stream.of(ops.createString("a"), ops.createInt(1), ops.createBoolean(true))));

        assertThatThrownBy(() -> assertThat(data).field("list").containsStringValues("a"))
                .isInstanceOf(AssertionError.class)
                .hasMessage("Expected at 'list' element [1] to be a string but was: number: 1");
        assertThatThrownBy(() -> assertThat(data).field("list").containsIntValues(1))
                .isInstanceOf(AssertionError.class)
                .hasMessage("Expected at 'list' element [0] to be an integer but was: string: a");
        assertThatCode(() -> assertThat(data).field("list").atIndex(2).hasBooleanValue(true))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> assertThat(data).field("list").atIndex(-1)).isInstanceOf(AssertionError.class)
                .hasMessage("Index -1 out of bounds for list at 'list' with size 3");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("formats")
    @DisplayName("integer checks pass at the limits of int and long and fail one beyond")
    void integerLimits(@NotNull final String format) {
        limits(ops(format));
    }

    private static <T> void limits(@NotNull final DynamicOps<T> ops) {
        final Dynamic<T> data = object(ops, "min", ops.createInt(Integer.MIN_VALUE),
                "max", ops.createLong(Long.MAX_VALUE), "zero", ops.createDouble(-0.0));

        assertThatCode(() -> assertThat(data).hasIntField("min", Integer.MIN_VALUE)
                .hasLongField("min", Integer.MIN_VALUE)
                .hasLongField("max", Long.MAX_VALUE)
                .hasIntField("zero", 0)
                .hasDoubleField("zero", 0.0, 0.0)).doesNotThrowAnyException();
        assertThatThrownBy(() -> assertThat(data).hasLongField("max", Long.MAX_VALUE - 1))
                .isInstanceOf(AssertionError.class)
                .hasMessage("Expected field 'max' to be 9223372036854775806 but was 9223372036854775807");
        assertThatThrownBy(() -> assertThat(data).hasIntField("max", -1)).isInstanceOf(AssertionError.class)
                .hasMessage("Expected field 'max' to be -1 but was 9223372036854775807");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("formats")
    @DisplayName("a double check passes within epsilon, inclusive, and fails beyond it")
    void doubleTolerance(@NotNull final String format) {
        tolerance(ops(format));
    }

    private static <T> void tolerance(@NotNull final DynamicOps<T> ops) {
        final Dynamic<T> data = object(ops, "score", ops.createDouble(95.5));

        assertThatCode(() -> assertThat(data).hasDoubleField("score", 95.0, 0.5).hasDoubleField("score", 96.0, 0.5))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> assertThat(data).hasDoubleField("score", 94.9, 0.5))
                .isInstanceOf(AssertionError.class).hasMessageContaining("Expected field 'score' to be ")
                .hasMessageEndingWith(" but was 95.5");
    }
}
