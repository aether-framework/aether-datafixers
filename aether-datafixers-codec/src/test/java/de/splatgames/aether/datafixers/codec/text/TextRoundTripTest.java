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

package de.splatgames.aether.datafixers.codec.text;

import de.splatgames.aether.datafixers.codec.testsupport.Format;
import de.splatgames.aether.datafixers.codec.testsupport.TextFormats;
import de.splatgames.aether.datafixers.codec.testsupport.TreeGen;
import de.splatgames.aether.datafixers.codec.testsupport.Trees;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.fail;

/**
 * Writes generated documents with each format as text and reads them back.
 *
 * <p>The expected result is the documented one: text, booleans, null (where the format has it), lists, maps and the
 * order of fields come back unchanged, a whole number keeps its exact value, and decimals change only as the page
 * that compares the adapters says: JSON with Jackson and both YAML adapters read a decimal as a {@code double},
 * Gson and TOML keep all digits, and TOML loses the sign of {@code -0.0}.</p>
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("Text round trips of generated documents")
class TextRoundTripTest {

    private static final int SEEDS = 300;

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = Format.class, names = "JACKSON_XML", mode = EnumSource.Mode.EXCLUDE)
    @DisplayName("writing and reading a document keeps its content as documented")
    void writeThenReadKeepsTheDocument(@NotNull final Format format) {
        TreeGen.seeds(SEEDS).forEach(seed -> {
            final Map<String, Object> model = withoutLineBreaksOfYaml11(format, finiteOnlyForJson(format,
                    new TreeGen(seed, format.hasNull(), 5, 6).document()));
            final Object tree = Trees.build(format.ops(), model);
            final String text;
            final Object back;
            try {
                text = TextFormats.write(format, tree);
                back = TextFormats.read(format, text);
            } catch (final RuntimeException e) {
                throw new AssertionError("seed " + seed + ", " + format + ": " + e + " for " + model, e);
            }
            final Object expected = expectedAfterText(format, Trees.expectedIn(format, model));
            final String mismatch = mismatch(format, "$", expected, Trees.read(format.ops(), back));
            if (mismatch != null) {
                fail("seed " + seed + ", " + format + ": " + mismatch + "\n--- text ---\n" + text);
            }
        });
    }

    /** JSON has no NaN and no infinity, so documents for the two JSON adapters leave them out. */
    @NotNull
    @SuppressWarnings("unchecked")
    private static Map<String, Object> finiteOnlyForJson(@NotNull final Format format,
                                                         @NotNull final Map<String, Object> model) {
        if (format != Format.GSON && format != Format.JACKSON_JSON) {
            return model;
        }
        return (Map<String, Object>) replaceNonFinite(model);
    }

    /**
     * SnakeYAML reads YAML 1.1, where NEL, LINE SEPARATOR and PARAGRAPH SEPARATOR are line breaks; it writes them
     * as they are and reads them back as a line feed. It also writes a byte order mark as it is, and drops it when
     * it stands at the start of the text. Jackson writes a NEL in a key as it is, and reads it back as a space.
     * The documents for the two YAML adapters replace these characters.
     */
    @NotNull
    @SuppressWarnings("unchecked")
    private static Map<String, Object> withoutLineBreaksOfYaml11(@NotNull final Format format,
                                                               @NotNull final Map<String, Object> model) {
        final String characters = switch (format) {
            case SNAKE_YAML -> "[\\u0085\\u2028\\u2029\\uFEFF]";
            case JACKSON_YAML -> "\\u0085";
            default -> null;
        };
        if (characters == null) {
            return model;
        }
        return (Map<String, Object>) replaceText(model, text -> text.replaceAll(characters, "?"));
    }

    @NotNull
    private static Object replaceText(@NotNull final Object model,
                                      @NotNull final java.util.function.UnaryOperator<String> function) {
        if (model instanceof String text) {
            return function.apply(text);
        }
        if (model instanceof Map<?, ?> map) {
            final Map<String, Object> copy = new LinkedHashMap<>();
            map.forEach((key, value) -> copy.put(function.apply((String) key), replaceText(value, function)));
            return copy;
        }
        return transform(model, element -> replaceText(element, function));
    }

    @NotNull
    private static Object replaceNonFinite(@NotNull final Object model) {
        if (model instanceof Double number && !Double.isFinite(number)) {
            return 0.5;
        }
        if (model instanceof Float number && !Float.isFinite(number)) {
            return 0.5f;
        }
        return transform(model, TextRoundTripTest::replaceNonFinite);
    }

    @NotNull
    private static Object expectedAfterText(@NotNull final Format format, @NotNull final Object model) {
        if (model instanceof BigDecimal decimal) {
            if (format == Format.SNAKE_YAML) {
                return decimal.doubleValue(); // SnakeYAML writes it with the tag of a float
            }
            if (decimal.scale() == 0 && format != Format.JACKSON_TOML) {
                return decimal.toBigIntegerExact(); // Its text has no point
            }
            return format == Format.GSON || format == Format.JACKSON_TOML ? decimal : decimal.doubleValue();
        }
        return transform(model, element -> expectedAfterText(format, element));
    }

    @NotNull
    private static Object transform(@NotNull final Object model,
                                    @NotNull final java.util.function.UnaryOperator<Object> function) {
        if (model instanceof List<?> list) {
            final List<Object> copy = new ArrayList<>(list.size());
            list.forEach(element -> copy.add(function.apply(element)));
            return copy;
        }
        if (model instanceof Map<?, ?> map) {
            final Map<String, Object> copy = new LinkedHashMap<>();
            map.forEach((key, value) -> copy.put((String) key, function.apply(value)));
            return copy;
        }
        return model;
    }

    @Nullable
    private static String mismatch(@NotNull final Format format, @NotNull final String path,
                                   @NotNull final Object expected, @NotNull final Object actual) {
        if (expected instanceof Number left && actual instanceof Number right) {
            return sameAfterText(format, left, right) ? null
                    : path + ": expected " + left + " (" + left.getClass().getSimpleName() + ") but was " + right
                    + " (" + right.getClass().getSimpleName() + ")";
        }
        if (expected instanceof List<?> left && actual instanceof List<?> right) {
            if (left.size() != right.size()) {
                return path + ": " + left.size() + " entries expected, but " + actual;
            }
            for (int i = 0; i < left.size(); i++) {
                final String inner = mismatch(format, path + "[" + i + "]", left.get(i), right.get(i));
                if (inner != null) {
                    return inner;
                }
            }
            return null;
        }
        if (expected instanceof Map<?, ?> left && actual instanceof Map<?, ?> right) {
            if (!List.copyOf(left.keySet()).equals(List.copyOf(right.keySet()))) {
                return path + ": keys " + left.keySet() + " expected, but " + right.keySet();
            }
            final Iterator<?> values = right.values().iterator();
            for (final Map.Entry<?, ?> entry : left.entrySet()) {
                final String inner = mismatch(format, path + "." + entry.getKey(), entry.getValue(), values.next());
                if (inner != null) {
                    return inner;
                }
            }
            return null;
        }
        return expected.equals(actual) ? null : path + ": expected " + quoted(expected) + " but was "
                + quoted(actual);
    }

    @NotNull
    private static String quoted(@NotNull final Object value) {
        if (!(value instanceof String text)) {
            return value + " (" + value.getClass().getSimpleName() + ")";
        }
        final StringBuilder escaped = new StringBuilder("\"");
        text.codePoints().forEach(c -> escaped.append(c >= 0x20 && c < 0x7F ? Character.toString(c)
                : String.format("\\u{%X}", c)));
        return escaped.append('"').toString();
    }

    private static boolean sameAfterText(@NotNull final Format format, @NotNull final Number expected,
                                         @NotNull final Number actual) {
        final boolean wholeText = isWholeText(actual);
        if (Trees.isWhole(expected)) {
            return wholeText && new BigInteger(expected.toString()).equals(new BigInteger(actual.toString()));
        }
        if (wholeText) {
            return false;
        }
        if (expected instanceof BigDecimal decimal) {
            return decimal.compareTo(new BigDecimal(actual.toString())) == 0;
        }
        if (expected instanceof Float number) {
            return sameDouble(format, number, actual.floatValue());
        }
        return sameDouble(format, expected.doubleValue(), actual.doubleValue());
    }

    private static boolean sameDouble(@NotNull final Format format, final double expected, final double actual) {
        if (format == Format.JACKSON_TOML && expected == 0.0) {
            return actual == 0.0; // TOML loses the sign of -0.0, as documented
        }
        return Double.compare(expected, actual) == 0;
    }

    /** A number read from text: whole if its class is whole, or for Gson if its text has no point and exponent. */
    private static boolean isWholeText(@NotNull final Number number) {
        if (Trees.isWhole(number)) {
            return true;
        }
        if (number instanceof Float || number instanceof Double || number instanceof BigDecimal) {
            return false;
        }
        final String text = number.toString();
        return text.indexOf('.') < 0 && text.indexOf('e') < 0 && text.indexOf('E') < 0;
    }
}
