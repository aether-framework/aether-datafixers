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

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import de.splatgames.aether.datafixers.codec.testsupport.Format;
import de.splatgames.aether.datafixers.codec.testsupport.TreeGen;
import de.splatgames.aether.datafixers.codec.testsupport.Trees;
import de.splatgames.aether.datafixers.codec.xml.jackson.JacksonXmlOps;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.fail;

/**
 * Writes generated documents with the mapper of {@link JacksonXmlOps#INSTANCE} and a root name, and reads them back.
 *
 * <p>The expected result is what the documentation of XML and of converting between formats says: every value is
 * text, null is empty text, a list with one entry is a single value, an empty list is missing, and the rest of the
 * structure and the order of the fields stay. The documents use names that XML allows and text that XML can hold;
 * an empty object, which the documentation does not mention, comes back as empty text.</p>
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("XML text round trips of generated documents")
class XmlTextRoundTripTest {

    private static final int SEEDS = 300;

    @Test
    @DisplayName("writing and reading a document keeps its content as documented")
    void writeThenReadKeepsTheDocument() {
        TreeGen.seeds(SEEDS).forEach(seed -> {
            final Generator gen = new Generator(new SplittableRandom(seed), new TreeGen(seed, false, 3, 4));
            final Map<String, Object> model = gen.map(0);
            final Object tree = Trees.build(Format.JACKSON_XML.ops(), model);
            final String text;
            final JsonNode back;
            try {
                text = JacksonXmlOps.INSTANCE.mapper().writer().withRootName("root").writeValueAsString(tree);
                back = JacksonXmlOps.INSTANCE.mapper().readTree(text);
            } catch (final JsonProcessingException e) {
                throw new AssertionError("seed " + seed + ": " + e.getOriginalMessage() + " for " + model, e);
            }
            final String mismatch = mismatch("$", expectedRoot(model), Trees.read(Format.JACKSON_XML.ops(), back));
            if (mismatch != null) {
                fail("seed " + seed + ": " + mismatch + "\n--- text ---\n" + text);
            }
        });
    }

    /** The root element stays an object, also when it is empty. */
    @NotNull
    private static Object expectedRoot(@NotNull final Map<String, Object> model) {
        final Object expected = expected(model);
        return "".equals(expected) ? Map.of() : Objects.requireNonNull(expected);
    }

    /** What XML makes of a value; {@code null} for a value that is left out. */
    @Nullable
    private static Object expected(@NotNull final Object model) {
        if (model instanceof Map<?, ?> map) {
            final Map<String, Object> copy = new LinkedHashMap<>();
            map.forEach((key, value) -> {
                final Object element = expected(value);
                if (element != null) {
                    copy.put((String) key, element);
                }
            });
            return copy.isEmpty() ? "" : copy; // An element without children is empty text
        }
        if (model instanceof List<?> list) {
            if (list.isEmpty()) {
                return null;
            }
            final List<Object> elements = new ArrayList<>();
            list.forEach(element -> elements.add(expected(element)));
            return elements.size() == 1 ? elements.get(0) : elements;
        }
        if (model == Trees.NULL) {
            return "";
        }
        return model instanceof String ? model : new Text(model);
    }

    /** A number or boolean that must come back as its text. */
    private record Text(@NotNull Object value) {
    }

    @Nullable
    private static String mismatch(@NotNull final String path, @Nullable final Object expected,
                                   @NotNull final Object actual) {
        if (expected instanceof Text text) {
            return actual instanceof String string && sameText(text.value(), string) ? null
                    : path + ": expected the text of " + text.value() + " but was " + actual;
        }
        if (expected instanceof List<?> left && actual instanceof List<?> right && left.size() == right.size()) {
            for (int i = 0; i < left.size(); i++) {
                final String inner = mismatch(path + "[" + i + "]", left.get(i), right.get(i));
                if (inner != null) {
                    return inner;
                }
            }
            return null;
        }
        if (expected instanceof Map<?, ?> left && actual instanceof Map<?, ?> right
                && List.copyOf(left.keySet()).equals(List.copyOf(right.keySet()))) {
            for (final Map.Entry<?, ?> entry : left.entrySet()) {
                final String inner = mismatch(path + "." + entry.getKey(), entry.getValue(),
                        Objects.requireNonNull(right.get(entry.getKey())));
                if (inner != null) {
                    return inner;
                }
            }
            return null;
        }
        return actual.equals(expected) ? null : path + ": expected " + expected + " but was " + actual;
    }

    private static boolean sameText(@NotNull final Object value, @NotNull final String text) {
        if (value instanceof Boolean) {
            return value.toString().equals(text);
        }
        final Number number = (Number) value;
        if (Trees.isWhole(number)) {
            return number.toString().equals(text);
        }
        if (number instanceof BigDecimal decimal) {
            return decimal.compareTo(new BigDecimal(text)) == 0;
        }
        return Double.compare(number.doubleValue(), Double.parseDouble(text)) == 0
                || number instanceof Float && Float.compare(number.floatValue(), Float.parseFloat(text)) == 0;
    }

    /** Generates documents with names that XML allows, text that XML can hold, and no list inside a list. */
    private static final class Generator {

        @NotNull
        private final SplittableRandom random;

        @NotNull
        private final TreeGen values;

        Generator(@NotNull final SplittableRandom random, @NotNull final TreeGen values) {
            this.random = random;
            this.values = values;
        }

        @NotNull
        Map<String, Object> map(final int depth) {
            final Map<String, Object> map = new LinkedHashMap<>();
            final int size = this.random.nextInt(depth == 0 ? 1 : 0, 5);
            for (int i = 0; i < size; i++) {
                map.put(this.values.name(), this.value(depth, true));
            }
            return map;
        }

        @NotNull
        private Object value(final int depth, final boolean listAllowed) {
            return switch (this.random.nextInt(depth >= 3 ? 5 : 7)) {
                case 0 -> Trees.NULL;
                case 1 -> this.random.nextBoolean();
                case 2 -> this.text();
                case 3, 4 -> this.values.number();
                case 5 -> listAllowed ? this.list(depth + 1) : this.text();
                default -> this.map(depth + 1);
            };
        }

        @NotNull
        private List<Object> list(final int depth) {
            final List<Object> list = new ArrayList<>();
            final int size = this.random.nextInt(4);
            for (int i = 0; i < size; i++) {
                final Object element = this.value(depth, false);
                list.add(element instanceof Map<?, ?> map && map.isEmpty() ? "x" : element);
            }
            return list;
        }

        /** Text without the control characters that XML 1.0 cannot hold. */
        @NotNull
        private String text() {
            final StringBuilder text = new StringBuilder();
            this.values.text().codePoints().filter(c -> c == '\t' || c == '\n' || c == '\r'
                    || c >= 0x20 && c < 0xFFFE).forEach(text::appendCodePoint);
            return text.toString();
        }
    }
}
