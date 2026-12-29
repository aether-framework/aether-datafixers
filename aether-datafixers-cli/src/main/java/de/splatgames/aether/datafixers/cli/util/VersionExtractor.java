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

package de.splatgames.aether.datafixers.cli.util;

import com.google.common.base.Preconditions;
import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import org.jetbrains.annotations.NotNull;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.regex.Pattern;

/**
 * Utility class for extracting data version numbers from Dynamic values.
 *
 * <p>This class provides functionality to locate and extract version information
 * from data structures using configurable field paths. It supports nested fields
 * via dot notation.</p>
 *
 * <h2>Field Path Syntax</h2>
 * <ul>
 *   <li>{@code dataVersion} - Access a top-level field</li>
 *   <li>{@code meta.version} - Access a nested field</li>
 *   <li>{@code data.metadata.schema_version} - Access deeply nested fields</li>
 * </ul>
 *
 * <h2>Example Usage</h2>
 * <pre>{@code
 * // JSON: {"dataVersion": 100}
 * DataVersion version = VersionExtractor.extract(jsonElement, GsonOps.INSTANCE, "dataVersion");
 * // version.getVersion() == 100
 *
 * // JSON: {"meta": {"version": 200}}
 * DataVersion version = VersionExtractor.extract(jsonElement, GsonOps.INSTANCE, "meta.version");
 * // version.getVersion() == 200
 * }</pre>
 *
 * <p>The version may also be a string of digits, such as {@code "100"}, because formats
 * like XML know no numbers.</p>
 *
 * <h2>Error Handling</h2>
 * <p>The extractor throws {@link IllegalArgumentException} for:</p>
 * <ul>
 *   <li>Empty field paths</li>
 *   <li>Invalid field path syntax (leading/trailing dots, consecutive dots)</li>
 *   <li>Missing fields in the data structure</li>
 *   <li>Values in the version field that are not a whole number in the range of an
 *       {@code int}, such as {@code 100.9} or {@code 5000000000}</li>
 * </ul>
 *
 * <h2>Thread Safety</h2>
 * <p>This class is stateless and thread-safe.</p>
 *
 * @author Erik Pförtner
 * @see DataVersion
 * @see Dynamic
 * @since 0.3.0
 */
public final class VersionExtractor {

    /**
     * A version that is stored as text. A sign, spaces, and a decimal point are not accepted.
     */
    private static final Pattern DIGITS = Pattern.compile("[0-9]+");

    /**
     * Private constructor to prevent instantiation.
     *
     * <p>This is a utility class with only static methods and should not be instantiated.</p>
     */
    private VersionExtractor() {
        // Utility class
    }

    /**
     * Extracts the data version from a specified field path within data.
     *
     * <p>This method navigates through the data structure following the field path
     * and extracts the integer version value. The field path supports dot notation
     * for accessing nested fields.</p>
     *
     * <h4>Algorithm</h4>
     * <ol>
     *   <li>Validates the field path syntax</li>
     *   <li>Wraps the raw data in a {@link Dynamic}</li>
     *   <li>Splits the field path by dots and traverses each segment</li>
     *   <li>Converts the final value, a number or a string of digits, to an integer
     *       without rounding or narrowing it</li>
     *   <li>Wraps the integer in a {@link DataVersion}</li>
     * </ol>
     *
     * <h4>Valid Field Paths</h4>
     * <ul>
     *   <li>{@code "version"} - Single field</li>
     *   <li>{@code "meta.version"} - Nested field</li>
     *   <li>{@code "a.b.c.version"} - Deeply nested field</li>
     * </ul>
     *
     * <h4>Invalid Field Paths</h4>
     * <ul>
     *   <li>{@code ""} - Empty</li>
     *   <li>{@code ".version"} - Leading dot</li>
     *   <li>{@code "version."} - Trailing dot</li>
     *   <li>{@code "meta..version"} - Consecutive dots</li>
     * </ul>
     *
     * @param <T>       the underlying data representation type (e.g., JsonElement, JsonNode)
     * @param data      the data to extract the version from, must not be {@code null}
     * @param ops       the {@link DynamicOps} implementation for the data format,
     *                  must not be {@code null}
     * @param fieldPath the dot-separated field path to the version field,
     *                  must not be {@code null} or empty
     * @return the extracted {@link DataVersion}, never {@code null}
     * @throws IllegalArgumentException if the field path is invalid, the field is
     *                                  not found, or the value is not a valid integer
     */
    @NotNull
    public static <T> DataVersion extract(@NotNull final T data,
                                          @NotNull final DynamicOps<T> ops,
                                          @NotNull final String fieldPath) {
        Preconditions.checkNotNull(data, "data must not be null");
        Preconditions.checkNotNull(ops, "ops must not be null");
        Preconditions.checkNotNull(fieldPath, "fieldPath must not be null");

        checkPath(fieldPath);
        final Dynamic<T> finalDynamic = getDynamic(data, ops, fieldPath);
        try {
            return new DataVersion(toInt(finalDynamic));
        } catch (final ArithmeticException | NumberFormatException e) {
            throw new IllegalArgumentException(
                    "Version field is not a valid integer: " + fieldPath
                            + " (" + kindOf(finalDynamic) + ")", e);
        }
    }

    /**
     * Names the kind of a value of the file for a message, never its content: the value may be private, and a value
     * with aliases or one that contains itself has no text of a known size.
     *
     * @param value the value
     * @return the kind, such as {@code a text of 12 characters}, {@code a number} or {@code a map}
     */
    @NotNull
    private static String kindOf(@NotNull final Dynamic<?> value) {
        if (value.isString()) {
            return "a text of " + value.asString().result().orElse("").length() + " characters";
        }
        if (value.isNumber()) {
            return "a number";
        }
        if (value.isBoolean()) {
            return "a boolean";
        }
        if (value.isList()) {
            return "a list";
        }
        if (value.isMap()) {
            return "a map";
        }
        return "a value of another kind";
    }

    /**
     * Tells whether the version field holds a string and not a number.
     *
     * @param <T>       the underlying data representation type
     * @param data      the data that holds the version, must not be {@code null}
     * @param ops       the {@link DynamicOps} implementation for the data format,
     *                  must not be {@code null}
     * @param fieldPath the dot-separated field path to the version field,
     *                  must not be {@code null}
     * @return {@code true} if the version is stored as a string
     * @throws IllegalArgumentException if the field path is invalid or the field is not found
     * @since 1.0.0
     */
    public static <T> boolean isString(@NotNull final T data,
                                       @NotNull final DynamicOps<T> ops,
                                       @NotNull final String fieldPath) {
        Preconditions.checkNotNull(data, "data must not be null");
        Preconditions.checkNotNull(ops, "ops must not be null");
        Preconditions.checkNotNull(fieldPath, "fieldPath must not be null");

        return getDynamic(data, ops, fieldPath).isString();
    }

    /**
     * Checks that a field path consists of names joined by single dots.
     *
     * <p>{@link VersionWriter} checks with this method too, so that both accept the same paths.</p>
     *
     * @param fieldPath the dot-separated path, must not be {@code null}
     * @throws IllegalArgumentException if the path is empty, starts or ends with a dot, or contains
     *                                  two dots in a row
     */
    static void checkPath(@NotNull final String fieldPath) {
        Preconditions.checkNotNull(fieldPath, "fieldPath must not be null");
        if (fieldPath.isEmpty()) {
            throw new IllegalArgumentException("Field path cannot be empty");
        }
        if (fieldPath.startsWith(".") || fieldPath.endsWith(".") || fieldPath.contains("..")) {
            throw new IllegalArgumentException("Invalid field path format: " + fieldPath);
        }
    }

    /**
     * Converts the value of the version field without a loss.
     *
     * @param value the value of the version field, must not be {@code null}
     * @return the value as an integer
     * @throws ArithmeticException   if the value is a number with a fraction or outside
     *                               the range of an {@code int}
     * @throws NumberFormatException if the value is neither a finite number nor a string
     *                               of digits
     */
    private static int toInt(@NotNull final Dynamic<?> value) {
        if (value.isString()) {
            final String text = value.asString().result().orElse("");
            if (!DIGITS.matcher(text).matches()) {
                throw new NumberFormatException("Not a string of digits");
            }
            return Integer.parseInt(text);
        }
        final Number number = value.asNumber().result()
                .orElseThrow(() -> new NumberFormatException("Not a number"));
        // The number itself: printing many digits and reading them again takes the square of their count
        if (number instanceof BigDecimal exact) {
            return exact.intValueExact();
        }
        if (number instanceof BigInteger whole) {
            return whole.intValueExact();
        }
        // Through the text, because intValue() narrows and doubleValue() rounds
        return new BigDecimal(number.toString()).intValueExact();
    }

    /**
     * Navigates through the data structure using the provided field path and returns
     * the corresponding {@link Dynamic} value.
     *
     * <p>This method supports nested field paths using dot notation. It validates
     * the field path format and traverses the data structure accordingly.</p>
     *
     * @param <T>       the underlying data representation type
     * @param data      the raw data to wrap in a {@link Dynamic}, must not be {@code null}
     * @param ops       the {@link DynamicOps} implementation for the data format,
     *                  must not be {@code null}
     * @param fieldPath the dot-separated field path to navigate, must not be {@code null}
     * @return the {@link Dynamic} value at the specified field path, never {@code null}
     * @throws IllegalArgumentException if the field path is invalid or if any segment
     *                                  of the path is not found in the data structure
     * @since 1.0.0
     */
    private static <T> @NotNull Dynamic<T> getDynamic(@NotNull final T data,
                                                      @NotNull final DynamicOps<T> ops,
                                                      @NotNull final String fieldPath) {
        if (fieldPath.startsWith(".") || fieldPath.endsWith(".") || fieldPath.contains("..")) {
            throw new IllegalArgumentException(
                    "Invalid field path format: " + fieldPath);
        }

        Dynamic<T> dynamic = new Dynamic<>(ops, data);

        // Support nested paths like "meta.version"
        final String[] parts = fieldPath.split("\\.");

        for (final String part : parts) {
            if (part.isEmpty()) {
                throw new IllegalArgumentException(
                        "Invalid field path format: " + fieldPath);
            }
            final Dynamic<T> next = dynamic.get(part);
            if (next == null) {
                throw new IllegalArgumentException(
                        "Version field not found: " + fieldPath);
            }
            dynamic = next;
        }

        return dynamic;
    }
}
