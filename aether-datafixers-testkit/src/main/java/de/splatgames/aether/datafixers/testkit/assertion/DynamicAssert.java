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
import de.splatgames.aether.datafixers.testkit.internal.DataEquality;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import org.assertj.core.api.AbstractAssert;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * AssertJ assertions for {@link Dynamic} objects.
 *
 * <p>Provides fluent assertions for verifying Dynamic structures including
 * type checks, field existence, value assertions, and nested navigation.</p>
 *
 * <h2>Type Assertions</h2>
 * <pre>{@code
 * assertThat(dynamic).isMap();
 * assertThat(dynamic).isList();
 * assertThat(dynamic).isString();
 * assertThat(dynamic).isNumber();
 * assertThat(dynamic).isBoolean();
 * }</pre>
 *
 * <h2>Field Assertions</h2>
 * <pre>{@code
 * assertThat(dynamic)
 *     .hasField("name")
 *     .hasFields("name", "age")
 *     .doesNotHaveField("deleted")
 *     .hasOnlyFields("name", "age", "active");
 * }</pre>
 *
 * <h2>Value Assertions</h2>
 * <pre>{@code
 * assertThat(dynamic)
 *     .hasStringField("name", "Alice")
 *     .hasIntField("age", 30)
 *     .hasBooleanField("active", true)
 *     .hasDoubleField("score", 95.5, 0.01);
 * }</pre>
 *
 * <h2>Navigation</h2>
 * <pre>{@code
 * // Navigate to nested field
 * assertThat(dynamic)
 *     .field("position")
 *         .hasIntField("x", 100);
 *
 * // Path-based navigation
 * assertThat(dynamic)
 *     .atPath("user.address.city")
 *     .hasStringValue("Berlin");
 *
 * // List index navigation
 * assertThat(dynamic)
 *     .field("items")
 *     .atIndex(0)
 *     .hasStringField("id", "sword");
 * }</pre>
 *
 * <h2>Equality and numbers</h2>
 * <p>Every check that compares data compares numbers by value, in the same way in all six formats:
 * {@link #isEqualTo(Dynamic)}, the integer checks such as {@link #hasIntValue(int)} and
 * {@link #containsIntValues(int...)}. {@code 5}, {@code 5L}, {@code 5.0} and {@code new BigDecimal("5.00")} are the
 * same number, {@code 1} and {@code 1.000001} are not; the comparison is exact, as {@link java.math.BigDecimal}.
 * The checks with a tolerance, such as {@link #hasDoubleValue(double, double)}, compare as {@code double}. A text is
 * never a number.</p>
 *
 * <h2>List Assertions</h2>
 * <pre>{@code
 * assertThat(dynamic)
 *     .isNotEmpty()
 *     .hasSize(3)
 *     .containsStringValues("a", "b", "c");
 * }</pre>
 *
 * @param <T> the underlying value type
 * @author Erik Pförtner
 * @see AetherAssertions
 * @since 0.2.0
 */
public final class DynamicAssert<T> extends AbstractAssert<DynamicAssert<T>, Dynamic<T>> {

    private final String path;

    /**
     * Creates a new assertion for the given Dynamic.
     *
     * @param actual the Dynamic to assert on
     */
    public DynamicAssert(@NotNull final Dynamic<T> actual) {
        this(actual, "");
    }

    private DynamicAssert(@NotNull final Dynamic<T> actual, @NotNull final String path) {
        super(actual, DynamicAssert.class);
        this.path = path;
    }

    /**
     * Asserts that the Dynamic is a map/object.
     *
     * @return this assertion for chaining
     */
    @NotNull
    public DynamicAssert<T> isMap() {
        isNotNull();
        if (!this.actual.isMap()) {
            failWithMessage("Expected%s to be a map but was: %s",
                    this.pathInfo(), this.describeActual());
        }
        return this;
    }

    /**
     * Asserts that the Dynamic is a list/array.
     *
     * @return this assertion for chaining
     */
    @NotNull
    public DynamicAssert<T> isList() {
        isNotNull();
        if (!this.actual.isList()) {
            failWithMessage("Expected%s to be a list but was: %s",
                    this.pathInfo(), this.describeActual());
        }
        return this;
    }

    /**
     * Asserts that the Dynamic is a string.
     *
     * @return this assertion for chaining
     */
    @NotNull
    public DynamicAssert<T> isString() {
        isNotNull();
        if (!this.actual.isString()) {
            failWithMessage("Expected%s to be a string but was: %s",
                    this.pathInfo(), this.describeActual());
        }
        return this;
    }

    /**
     * Asserts that the Dynamic is a number.
     *
     * @return this assertion for chaining
     */
    @NotNull
    public DynamicAssert<T> isNumber() {
        isNotNull();
        if (!this.actual.isNumber()) {
            failWithMessage("Expected%s to be a number but was: %s",
                    this.pathInfo(), this.describeActual());
        }
        return this;
    }

    /**
     * Asserts that the Dynamic is a boolean.
     *
     * @return this assertion for chaining
     */
    @NotNull
    public DynamicAssert<T> isBoolean() {
        isNotNull();
        if (!this.actual.isBoolean()) {
            failWithMessage("Expected%s to be a boolean but was: %s",
                    this.pathInfo(), this.describeActual());
        }
        return this;
    }

    /**
     * Asserts that the Dynamic has a field with the given key.
     *
     * @param key the field name
     * @return this assertion for chaining
     */
    @NotNull
    public DynamicAssert<T> hasField(@NotNull final String key) {
        isNotNull();
        if (!this.actual.has(key)) {
            failWithMessage("Expected%s to have field '%s' but it was not found. Available fields: %s",
                    this.pathInfo(), key, this.availableFields());
        }
        return this;
    }

    /**
     * Asserts that the Dynamic does NOT have a field with the given key.
     *
     * @param key the field name
     * @return this assertion for chaining
     */
    @NotNull
    public DynamicAssert<T> doesNotHaveField(@NotNull final String key) {
        isNotNull();
        if (this.actual.has(key)) {
            failWithMessage("Expected%s to NOT have field '%s' but it was found with value: %s",
                    this.pathInfo(), key, this.actual.get(key));
        }
        return this;
    }

    /**
     * Asserts that the Dynamic has all specified fields.
     *
     * @param keys the field names
     * @return this assertion for chaining
     */
    @NotNull
    public DynamicAssert<T> hasFields(@NotNull final String... keys) {
        isNotNull();
        for (final String key : keys) {
            if (!this.actual.has(key)) {
                failWithMessage("Expected%s to have field '%s' but it was not found. Available fields: %s",
                        this.pathInfo(), key, this.availableFields());
            }
        }
        return this;
    }

    /**
     * Asserts that the Dynamic has ONLY the specified fields.
     *
     * @param keys the field names
     * @return this assertion for chaining
     */
    @NotNull
    public DynamicAssert<T> hasOnlyFields(@NotNull final String... keys) {
        isNotNull();
        final List<String> actualFields = this.availableFieldsList();
        final List<String> expectedFields = List.of(keys);

        for (final String expected : expectedFields) {
            if (!actualFields.contains(expected)) {
                failWithMessage("Expected%s to have field '%s' but it was not found. Available fields: %s",
                        this.pathInfo(), expected, actualFields);
            }
        }

        for (final String actualField : actualFields) {
            if (!expectedFields.contains(actualField)) {
                failWithMessage("Expected%s to have only fields %s but found unexpected field '%s'",
                        this.pathInfo(), expectedFields, actualField);
            }
        }
        return this;
    }

    /**
     * Asserts that a field has a specific string value.
     *
     * @param key      the field name
     * @param expected the expected value
     * @return this assertion for chaining
     */
    @SuppressFBWarnings(
            value = "NP_NULL_ON_SOME_PATH_FROM_RETURN_VALUE",
            justification = "Objects.equals() safely handles null values"
    )
    @NotNull
    public DynamicAssert<T> hasStringField(@NotNull final String key, @NotNull final String expected) {
        this.hasField(key);
        final Dynamic<T> fieldValue = Objects.requireNonNull(this.actual.get(key), "field value guaranteed by hasField(key)");
        final String actualValue = fieldValue.asString().orElse(null);
        if (!Objects.equals(expected, actualValue)) {
            failWithMessage("Expected%s field '%s' to be '%s' but was '%s'",
                    this.pathInfo(), key, expected, actualValue);
        }
        return this;
    }

    /**
     * Asserts that a field has a specific integer value.
     *
     * <p>The number is compared without rounding or narrowing: {@code 3.0} passes for {@code 3}, {@code 3.7} and
     * numbers outside the range of the type fail.</p>
     *
     * @param key      the field name
     * @param expected the expected value
     * @return this assertion for chaining
     */
    @SuppressFBWarnings(
            value = "NP_NULL_ON_SOME_PATH_FROM_RETURN_VALUE",
            justification = "Objects.equals() safely handles null values"
    )
    @NotNull
    public DynamicAssert<T> hasIntField(@NotNull final String key, final int expected) {
        this.hasField(key);
        final Dynamic<T> fieldValue = Objects.requireNonNull(this.actual.get(key), "field value guaranteed by hasField(key)");
        final Number actualValue = fieldValue.asNumber().orElse(null);
        if (!isExactly(actualValue, expected)) {
            failWithMessage("Expected%s field '%s' to be %d but was %s",
                    this.pathInfo(), key, expected, actualValue);
        }
        return this;
    }

    /**
     * Asserts that a field has a specific long value.
     *
     * <p>The number is compared without rounding or narrowing: {@code 3.0} passes for {@code 3}, {@code 3.7} and
     * numbers outside the range of the type fail.</p>
     *
     * @param key      the field name
     * @param expected the expected value
     * @return this assertion for chaining
     */
    @SuppressFBWarnings(
            value = "NP_NULL_ON_SOME_PATH_FROM_RETURN_VALUE",
            justification = "Objects.equals() safely handles null values"
    )
    @NotNull
    public DynamicAssert<T> hasLongField(@NotNull final String key, final long expected) {
        this.hasField(key);
        final Dynamic<T> fieldValue = Objects.requireNonNull(this.actual.get(key), "field value guaranteed by hasField(key)");
        final Number actualValue = fieldValue.asNumber().orElse(null);
        if (!isExactly(actualValue, expected)) {
            failWithMessage("Expected%s field '%s' to be %d but was %s",
                    this.pathInfo(), key, expected, actualValue);
        }
        return this;
    }

    /**
     * Asserts that a field has a specific double value within epsilon.
     *
     * @param key      the field name
     * @param expected the expected value
     * @param epsilon  the tolerance
     * @return this assertion for chaining
     */
    @SuppressFBWarnings(
            value = "NP_NULL_ON_SOME_PATH_FROM_RETURN_VALUE",
            justification = "Null check via short-circuit evaluation prevents NPE"
    )
    @NotNull
    public DynamicAssert<T> hasDoubleField(@NotNull final String key, final double expected, final double epsilon) {
        this.hasField(key);
        final Dynamic<T> fieldValue = Objects.requireNonNull(this.actual.get(key), "field value guaranteed by hasField(key)");
        final Double actualValue = fieldValue.asDouble().orElse(null);
        if (!isWithin(actualValue, expected, epsilon)) {
            failWithMessage("Expected%s field '%s' to be %f (±%f) but was %s",
                    this.pathInfo(), key, expected, epsilon, actualValue);
        }
        return this;
    }

    /**
     * Asserts that a field has a specific boolean value.
     *
     * @param key      the field name
     * @param expected the expected value
     * @return this assertion for chaining
     */
    @SuppressFBWarnings(
            value = "NP_NULL_ON_SOME_PATH_FROM_RETURN_VALUE",
            justification = "Objects.equals() safely handles null values"
    )
    @NotNull
    public DynamicAssert<T> hasBooleanField(@NotNull final String key, final boolean expected) {
        this.hasField(key);
        final Dynamic<T> fieldValue = Objects.requireNonNull(this.actual.get(key), "field value guaranteed by hasField(key)");
        final Boolean actualValue = fieldValue.asBoolean().orElse(null);
        if (!Objects.equals(expected, actualValue)) {
            failWithMessage("Expected%s field '%s' to be %b but was %s",
                    this.pathInfo(), key, expected, actualValue);
        }
        return this;
    }

    /**
     * Asserts that this Dynamic has the given string value.
     *
     * @param expected the expected string
     * @return this assertion for chaining
     */
    @NotNull
    public DynamicAssert<T> hasStringValue(@NotNull final String expected) {
        isNotNull();
        final String actualValue = this.actual.asString().orElse(null);
        if (!Objects.equals(expected, actualValue)) {
            failWithMessage("Expected%s to be '%s' but was '%s'",
                    this.pathInfo(), expected, actualValue);
        }
        return this;
    }

    /**
     * Asserts that this Dynamic has the given integer value.
     *
     * <p>The number is compared without rounding or narrowing: {@code 3.0} passes for {@code 3}, {@code 3.7} and
     * numbers outside the range of the type fail.</p>
     *
     * @param expected the expected integer
     * @return this assertion for chaining
     */
    @NotNull
    public DynamicAssert<T> hasIntValue(final int expected) {
        isNotNull();
        final Number actualValue = this.actual.asNumber().orElse(null);
        if (!isExactly(actualValue, expected)) {
            failWithMessage("Expected%s to be %d but was %s",
                    this.pathInfo(), expected, actualValue);
        }
        return this;
    }

    /**
     * Asserts that this Dynamic has the given long value.
     *
     * <p>The number is compared without rounding or narrowing: {@code 3.0} passes for {@code 3}, {@code 3.7} and
     * numbers outside the range of the type fail.</p>
     *
     * @param expected the expected long
     * @return this assertion for chaining
     */
    @NotNull
    public DynamicAssert<T> hasLongValue(final long expected) {
        isNotNull();
        final Number actualValue = this.actual.asNumber().orElse(null);
        if (!isExactly(actualValue, expected)) {
            failWithMessage("Expected%s to be %d but was %s",
                    this.pathInfo(), expected, actualValue);
        }
        return this;
    }

    /**
     * Asserts that this Dynamic has the given double value within epsilon.
     *
     * @param expected the expected double
     * @param epsilon  the tolerance
     * @return this assertion for chaining
     */
    @NotNull
    public DynamicAssert<T> hasDoubleValue(final double expected, final double epsilon) {
        isNotNull();
        final Double actualValue = this.actual.asDouble().orElse(null);
        if (!isWithin(actualValue, expected, epsilon)) {
            failWithMessage("Expected%s to be %f (±%f) but was %s",
                    this.pathInfo(), expected, epsilon, actualValue);
        }
        return this;
    }

    /**
     * Asserts that this Dynamic has the given boolean value.
     *
     * @param expected the expected boolean
     * @return this assertion for chaining
     */
    @NotNull
    public DynamicAssert<T> hasBooleanValue(final boolean expected) {
        isNotNull();
        final Boolean actualValue = this.actual.asBoolean().orElse(null);
        if (!Objects.equals(expected, actualValue)) {
            failWithMessage("Expected%s to be %b but was %s",
                    this.pathInfo(), expected, actualValue);
        }
        return this;
    }

    /**
     * Navigates to a field and returns an assertion for it.
     *
     * @param key the field name
     * @return a new assertion for the field value
     */
    @NotNull
    public DynamicAssert<T> field(@NotNull final String key) {
        isNotNull();
        this.hasField(key);
        final String newPath = this.path.isEmpty() ? key : this.path + "." + key;
        return new DynamicAssert<>(
                Objects.requireNonNull(this.actual.get(key), "field value guaranteed by hasField(key)"),
                newPath);
    }

    /**
     * Navigates to a nested field using dot-separated path.
     *
     * <pre>{@code
     * assertThat(data).atPath("user.address.city").hasStringValue("Berlin");
     * }</pre>
     *
     * <p>Each part between two dots names a field, an empty part a field with the empty name. The path fails at the
     * first part that is not a field of the object reached so far.</p>
     *
     * @param dotPath the dot-separated path
     * @return a new assertion for the value at the path
     */
    @NotNull
    public DynamicAssert<T> atPath(@NotNull final String dotPath) {
        isNotNull();
        // Every part counts, an empty one at the end as well: "window." names a field without a name
        final String[] parts = dotPath.split("\\.", -1);
        Dynamic<T> current = this.actual;
        final StringBuilder currentPath = new StringBuilder(this.path);

        for (final String part : parts) {
            if (!current.has(part)) {
                failWithMessage("Path '%s' not found: field '%s' does not exist at '%s'. Available fields: %s",
                        dotPath, part, currentPath, this.fieldsOf(current));
            }
            current = Objects.requireNonNull(current.get(part), "path segment guaranteed by has(part) check");
            if (!currentPath.isEmpty()) {
                currentPath.append(".");
            }
            currentPath.append(part);
        }
        return new DynamicAssert<>(current, currentPath.toString());
    }

    /**
     * Navigates to a list element by index.
     *
     * @param index the list index (0-based)
     * @return a new assertion for the element
     */
    @NotNull
    public DynamicAssert<T> atIndex(final int index) {
        isNotNull();
        this.isList();
        final List<Dynamic<T>> elements = this.actual.asListStream()
                .result()
                .map(s -> s.collect(Collectors.toList()))
                .orElse(List.of());

        if (index < 0 || index >= elements.size()) {
            failWithMessage("Index %d out of bounds for list%s with size %d",
                    index, this.pathInfo(), elements.size());
        }

        final String newPath = this.path.isEmpty() ? "[" + index + "]" : this.path + "[" + index + "]";
        return new DynamicAssert<>(elements.get(index), newPath);
    }

    /**
     * Asserts that the Dynamic list has the expected size.
     *
     * @param expected the expected size
     * @return this assertion for chaining
     */
    @NotNull
    public DynamicAssert<T> hasSize(final int expected) {
        isNotNull();
        this.isList();
        final int actualSize = this.actual.asListStream()
                .result()
                .map(s -> (int) s.count())
                .orElse(0);

        if (actualSize != expected) {
            failWithMessage("Expected%s to have size %d but was %d",
                    this.pathInfo(), expected, actualSize);
        }
        return this;
    }

    /**
     * Asserts that the Dynamic list is empty.
     *
     * @return this assertion for chaining
     */
    @NotNull
    public DynamicAssert<T> isEmpty() {
        return this.hasSize(0);
    }

    /**
     * Asserts that the Dynamic list is not empty.
     *
     * @return this assertion for chaining
     */
    @NotNull
    public DynamicAssert<T> isNotEmpty() {
        isNotNull();
        this.isList();
        final long size = this.actual.asListStream()
                .result()
                .map(Stream::count)
                .orElse(0L);

        if (size == 0) {
            failWithMessage("Expected%s to not be empty", this.pathInfo());
        }
        return this;
    }

    /**
     * Asserts that the Dynamic list contains the expected string values.
     *
     * @param expected the expected values
     * @return this assertion for chaining
     */
    @NotNull
    public DynamicAssert<T> containsStringValues(@NotNull final String... expected) {
        isNotNull();
        this.isList();
        final List<Dynamic<T>> elements = this.actual.asListStream()
                .result()
                .map(s -> s.collect(Collectors.toList()))
                .orElse(List.of());

        final List<String> actualValues = new java.util.ArrayList<>();
        for (int i = 0; i < elements.size(); i++) {
            final Dynamic<T> element = elements.get(i);
            final String value = element.asString().orElse(null);
            if (value == null && !element.isString()) {
                failWithMessage("Expected%s element [%d] to be a string but was: %s",
                        this.pathInfo(), i, this.describeElement(element));
            }
            actualValues.add(value);
        }

        for (final String exp : expected) {
            if (!actualValues.contains(exp)) {
                failWithMessage("Expected%s to contain '%s' but values were: %s",
                        this.pathInfo(), exp, actualValues);
            }
        }
        return this;
    }

    /**
     * Asserts that the Dynamic list contains the expected integer values.
     *
     * <p>The numbers are compared without rounding or narrowing, as in {@link #hasIntValue(int)}.</p>
     *
     * @param expected the expected values
     * @return this assertion for chaining
     */
    @NotNull
    public DynamicAssert<T> containsIntValues(final int... expected) {
        isNotNull();
        this.isList();
        final List<Dynamic<T>> elements = this.actual.asListStream()
                .result()
                .map(s -> s.collect(Collectors.toList()))
                .orElse(List.of());

        final List<Number> actualValues = new java.util.ArrayList<>();
        for (int i = 0; i < elements.size(); i++) {
            final Dynamic<T> element = elements.get(i);
            final Number value = element.asNumber().orElse(null);
            if (value == null && !element.isNumber()) {
                failWithMessage("Expected%s element [%d] to be an integer but was: %s",
                        this.pathInfo(), i, this.describeElement(element));
            }
            actualValues.add(value);
        }

        for (final int exp : expected) {
            if (actualValues.stream().noneMatch(value -> isExactly(value, exp))) {
                failWithMessage("Expected%s to contain %d but values were: %s",
                        this.pathInfo(), exp, actualValues);
            }
        }
        return this;
    }

    /**
     * Asserts that this Dynamic holds the same data as the expected Dynamic.
     *
     * <p>The comparison is the same in all six formats: maps by their keys in any order, lists in order, numbers by
     * value. {@code 5}, {@code 5L}, {@code 5.0} and {@code new BigDecimal("5.00")} are equal; {@code 1} and
     * {@code 1.000001} are not, and two {@code long} values above 2<sup>53</sup> that differ by one are not either,
     * because numbers are compared exactly as {@link java.math.BigDecimal}, never as {@code double}. A {@code float}
     * or {@code double} counts with its shortest decimal text, so {@code 0.1f} equals {@code 0.1}. {@code -0.0}
     * equals {@code 0.0}; NaN equals NaN and an infinity equals the infinity of the same sign. A text never equals a
     * number: {@code "5"} is not {@code 5}, and a boolean never equals a number.</p>
     *
     * <pre>{@code
     * Dynamic<JsonNode> written = TestData.jacksonJson().object().put("level", 5L).build();
     * Dynamic<JsonNode> expected = TestData.jacksonJson().object().put("level", 5).build();
     * assertThat(written).isEqualTo(expected); // passes: 5L and 5 are the same number
     * }</pre>
     *
     * <p>On failure the message shows both values and names the first difference, for example
     * {@code First difference at 'level': expected the number 5 but was the number 6}.</p>
     *
     * @param expected the expected Dynamic
     * @return this assertion for chaining
     */
    @NotNull
    public DynamicAssert<T> isEqualTo(@NotNull final Dynamic<T> expected) {
        isNotNull();
        final String difference = DataEquality.firstDifference(this.actual, expected);
        if (difference != null) {
            failWithMessage("Expected%s to be equal to:%n  %s%nbut was:%n  %s%nFirst difference %s",
                    this.pathInfo(), expected.value(), this.actual.value(), difference);
        }
        return this;
    }

    /**
     * Applies custom validation using a consumer.
     *
     * @param requirements the validation consumer
     * @return this assertion for chaining
     */
    @NotNull
    public DynamicAssert<T> satisfies(@NotNull final Consumer<Dynamic<T>> requirements) {
        isNotNull();
        requirements.accept(this.actual);
        return this;
    }

    /**
     * Compares a number with an expected integer without rounding or narrowing.
     *
     * @param actual   the number to check, {@code null} if the value is not a number
     * @param expected the expected integer
     * @return {@code true} if both have the same numeric value
     */
    private static boolean isExactly(@Nullable final Number actual, final long expected) {
        // NaN and the infinities equal no integer
        return actual != null && DataEquality.sameNumber(actual, expected);
    }

    /**
     * Compares a number with an expected value and a tolerance.
     *
     * @param actual   the number to check, {@code null} if the value is not a number
     * @param expected the expected value
     * @param epsilon  the tolerance
     * @return {@code true} if both are the same value or differ by at most {@code epsilon}
     */
    private static boolean isWithin(@Nullable final Double actual, final double expected, final double epsilon) {
        return actual != null
                && (Double.compare(actual, expected) == 0 || Math.abs(expected - actual) <= epsilon);
    }

    /**
     * Helper to format the current path for error messages.
     *
     * @return formatted path info
     */
    @NotNull
    private String pathInfo() {
        return this.path.isEmpty() ? "" : " at '" + this.path + "'";
    }

    /**
     * Helper to describe the actual value for error messages.
     *
     * @return a string description of the actual value
     */
    @NotNull
    private String describeActual() {
        if (this.actual.isMap()) {
            return "map";
        }
        if (this.actual.isList()) {
            return "list";
        }
        if (this.actual.isString()) {
            return "string: " + this.actual.asString().orElse("?");
        }
        if (this.actual.isNumber()) {
            return "number: " + this.actual.asNumber().orElse(null);
        }
        if (this.actual.isBoolean()) {
            return "boolean: " + this.actual.asBoolean().orElse(null);
        }
        return "unknown: " + this.actual.value();
    }

    /**
     * Helper to get a list of available field names if this Dynamic is a map.
     *
     * @return list of field names or empty list if not a map
     */
    @NotNull
    private List<String> availableFieldsList() {
        return this.actual.asMapStream()
                .result()
                .map(s -> s.map(p -> Objects.requireNonNull(p.first(), "map entry key").asString().orElse("?")).collect(Collectors.toList()))
                .orElse(List.of());
    }

    /**
     * Helper to get a comma-separated string of available field names for error messages.
     *
     * @return comma-separated field names or "(none)" if not a map or no fields
     */
    @NotNull
    private String availableFields() {
        final List<String> fields = this.availableFieldsList();
        return fields.isEmpty() ? "(none)" : String.join(", ", fields);
    }

    /**
     * Helper to describe an element in a list for error messages.
     *
     * @param element the element to describe
     * @return a string description of the element
     */
    @NotNull
    private String describeElement(@NotNull final Dynamic<T> element) {
        if (element.isString()) {
            return "string: " + element.asString().orElse("?");
        }

        if (element.isNumber()) {
            return "number: " + element.asNumber().orElse(null);
        }

        if (element.isBoolean()) {
            return "boolean: " + element.asBoolean().orElse(null);
        }

        if (element.isMap()) {
            return "map";
        }

        if (element.isList()) {
            return "list";
        }
        return "unknown: " + element.value();
    }

    /**
     * Helper to get a comma-separated string of field names from a Dynamic map for error messages.
     *
     * @param d the Dynamic to extract field names from
     * @return comma-separated field names or "(none)" if not a map or no fields
     */
    @NotNull
    private String fieldsOf(@NotNull final Dynamic<T> d) {
        return d.asMapStream()
                .result()
                .map(s -> s.map(p -> Objects.requireNonNull(p.first(), "map entry key").asString().orElse("?")).collect(Collectors.joining(", ")))
                .orElse("(none)");
    }
}
