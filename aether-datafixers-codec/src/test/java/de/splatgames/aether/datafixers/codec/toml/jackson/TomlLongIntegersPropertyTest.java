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

package de.splatgames.aether.datafixers.codec.toml.jackson;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import de.splatgames.aether.datafixers.codec.testsupport.Format;
import de.splatgames.aether.datafixers.codec.testsupport.TreeGen;
import de.splatgames.aether.datafixers.codec.testsupport.Trees;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.fail;

/**
 * Writes generated TOML documents by hand, in many layouts, and reads them with the mapper of
 * {@link JacksonTomlOps#INSTANCE}, whose input decorator changes the spelling of integers with 19 or more digits.
 *
 * <p>Each document holds integers of every length and sign, written with underscores and a plus sign, in tables,
 * inline tables, arrays of tables, nested arrays with comments and line breaks, beside text in all four kinds of
 * quotes that contains the same digits, equals signs, brackets and quotes, and beside decimals in the spelling the
 * mapper gives a negative long integer inside (19 or more digits, about 40 zeros after the point). The oracle is the
 * model the text was written from: every integer keeps its exact value, every decimal its digits and scale, every
 * other value its text. Each failure names the seed.</p>
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("TOML with long integers in generated layouts")
class TomlLongIntegersPropertyTest {

    private static final int SEEDS = 400;

    private static final String[] DIGITS = {
        "1234567890123456789", "9223372036854775807", "9223372036854775808", "9999999999999999999",
        "12345678901234567890", "123456789012345678901234567890", "1000000000000000000", "999999999999999999", "42",
        "0", "7"
    };

    @Test
    @DisplayName("every generated document reads back as its model")
    void generatedDocumentsReadBack() {
        TreeGen.seeds(SEEDS).forEach(seed -> {
            final Writer writer = new Writer(new SplittableRandom(seed));
            final Map<String, Object> model = writer.table(0);
            final String text = writer.document(model);
            final JsonNode read;
            try {
                read = JacksonTomlOps.INSTANCE.mapper().readTree(text);
            } catch (final JsonProcessingException e) {
                throw new AssertionError("seed " + seed + ": " + e.getOriginalMessage() + "\n" + text, e);
            }
            final String mismatch = Trees.mismatch(sorted(model), sorted(Trees.read(Format.JACKSON_TOML.ops(), read)));
            final String scale = exactDecimals(model, read);
            if (mismatch != null || scale != null) {
                fail("seed " + seed + ": " + (mismatch != null ? mismatch : scale) + "\n--- text ---\n" + text);
            }
        });
    }

    /**
     * Finds a decimal of the model that is read with another scale, which {@link Trees#mismatch} does not compare.
     *
     * @param model the model
     * @param read  the tree read from the text
     * @return {@code null} if every decimal has its scale, otherwise the first difference
     */
    @Nullable
    private static String exactDecimals(@NotNull final Object model, @Nullable final JsonNode read) {
        if (model instanceof BigDecimal decimal) {
            return read != null && read.isBigDecimal() && read.decimalValue().equals(decimal) ? null
                    : "decimal " + decimal + " read as " + read;
        }
        if (model instanceof Map<?, ?> map && read != null) {
            for (final Map.Entry<?, ?> entry : map.entrySet()) {
                final String inner = exactDecimals(entry.getValue(), read.get((String) entry.getKey()));
                if (inner != null) {
                    return inner;
                }
            }
        }
        if (model instanceof List<?> list && read != null) {
            for (int i = 0; i < list.size(); i++) {
                final String inner = exactDecimals(list.get(i), read.get(i));
                if (inner != null) {
                    return inner;
                }
            }
        }
        return null;
    }

    /** Puts the keys of every map into a fixed order: TOML tables have none, and headers move a table to the end. */
    @NotNull
    private static Object sorted(@NotNull final Object model) {
        if (model instanceof Map<?, ?> map) {
            final Map<String, Object> copy = new LinkedHashMap<>();
            new TreeMap<>(map).forEach((key, value) -> copy.put((String) key, sorted(value)));
            return copy;
        }
        if (model instanceof List<?> list) {
            final List<Object> copy = new ArrayList<>();
            list.forEach(element -> copy.add(sorted(element)));
            return copy;
        }
        return model;
    }

    /** Generates a model and writes it as TOML text with random layout choices. */
    private static final class Writer {

        @NotNull
        private final SplittableRandom random;

        /** The text each decimal of the model is written with, which a BigDecimal does not keep. */
        @NotNull
        private final Map<BigDecimal, String> decimals = new IdentityHashMap<>();

        private int names;

        Writer(@NotNull final SplittableRandom random) {
            this.random = random;
        }

        @NotNull
        Map<String, Object> table(final int depth) {
            final Map<String, Object> table = new LinkedHashMap<>();
            final int size = 1 + this.random.nextInt(5);
            for (int i = 0; i < size; i++) {
                table.put(this.key(), this.value(depth));
            }
            return table;
        }

        @NotNull
        private Object value(final int depth) {
            final int choice = this.random.nextInt(depth >= 3 ? 4 : 7);
            return switch (choice) {
                case 0, 1 -> this.integer();
                case 2 -> this.text();
                case 3 -> this.random.nextBoolean() ? this.decimal() : this.random.nextBoolean();
                case 4 -> this.list(depth + 1);
                case 5 -> this.tables(depth + 1);
                default -> this.table(depth + 1);
            };
        }

        @NotNull
        private Object integer() {
            final String digits = DIGITS[this.random.nextInt(DIGITS.length)];
            final BigInteger value = new BigInteger(digits);
            final BigInteger signed = this.random.nextBoolean() ? value.negate() : value;
            return signed.bitLength() < Long.SIZE ? (Object) signed.longValueExact() : signed;
        }

        @NotNull
        private BigDecimal decimal() {
            if (this.random.nextInt(3) == 0) {
                final TomlSpellings.Spelling marked = TomlSpellings.marked(this.random::nextInt);
                final BigDecimal decimal = (BigDecimal) marked.expected();
                this.decimals.put(decimal, marked.text());
                return decimal;
            }
            final String digits = DIGITS[this.random.nextInt(DIGITS.length)];
            final String text = switch (this.random.nextInt(3)) {
                case 0 -> digits + "." + DIGITS[this.random.nextInt(DIGITS.length)];
                case 1 -> digits + "e" + this.random.nextInt(-30, 30);
                default -> "0." + digits;
            };
            final String signed = this.random.nextBoolean() ? "-" + text : text;
            final BigDecimal decimal = new BigDecimal(signed);
            this.decimals.put(decimal, signed.replace("e", this.random.nextBoolean() ? "e" : "E"));
            return decimal;
        }

        @NotNull
        private String text() {
            final String[] parts = {"=", "[", "]", "{", "}", ",", "#", "\"", "'", " ", "\t", "\n", "\\", "x",
                "-", "+", "_", ".", "\"\"\"", "'''", DIGITS[this.random.nextInt(DIGITS.length)]};
            final StringBuilder text = new StringBuilder();
            final int length = this.random.nextInt(6);
            for (int i = 0; i < length; i++) {
                text.append(parts[this.random.nextInt(parts.length)]);
            }
            return text.toString();
        }

        @NotNull
        private List<Object> list(final int depth) {
            final List<Object> list = new ArrayList<>();
            final int size = this.random.nextInt(4);
            for (int i = 0; i < size; i++) {
                list.add(this.random.nextInt(3) == 0 && depth < 3 ? this.list(depth + 1) : this.value(3));
            }
            return list;
        }

        @NotNull
        private List<Object> tables(final int depth) {
            final List<Object> list = new ArrayList<>();
            final int size = 1 + this.random.nextInt(3);
            for (int i = 0; i < size; i++) {
                list.add(this.table(depth));
            }
            return list;
        }

        @NotNull
        private String key() {
            this.names++;
            return switch (this.random.nextInt(4)) {
                case 0 -> DIGITS[this.random.nextInt(DIGITS.length)] + "_" + this.names;
                case 1 -> "-" + DIGITS[this.random.nextInt(DIGITS.length)] + "-" + this.names;
                case 2 -> "k = [" + this.names + "] #\"'";
                default -> "k" + this.names;
            };
        }

        @NotNull
        String document(@NotNull final Map<String, Object> model) {
            final StringBuilder text = new StringBuilder();
            this.comment(text);
            final List<Map.Entry<String, Object>> later = new ArrayList<>();
            for (final Map.Entry<String, Object> entry : model.entrySet()) {
                if (this.isTable(entry.getValue()) && this.random.nextBoolean()
                        || this.isTableList(entry.getValue()) && this.random.nextBoolean()) {
                    later.add(entry);
                    continue;
                }
                this.keyValue(text, this.key(entry.getKey()), entry.getValue());
            }
            for (final Map.Entry<String, Object> entry : later) {
                this.section(text, this.key(entry.getKey()), entry.getValue());
            }
            return text.toString();
        }

        private boolean isTable(@Nullable final Object value) {
            return value instanceof Map<?, ?>;
        }

        private boolean isTableList(@Nullable final Object value) {
            return value instanceof List<?> list && !list.isEmpty() && list.stream().allMatch(this::isTable);
        }

        @SuppressWarnings("unchecked")
        private void section(@NotNull final StringBuilder text, @NotNull final String path,
                             @NotNull final Object value) {
            if (value instanceof Map<?, ?> map) {
                text.append(this.space()).append('[').append(this.space()).append(path).append(this.space())
                        .append(']');
                this.comment(text);
                final List<Map.Entry<String, Object>> later = new ArrayList<>();
                for (final Map.Entry<String, Object> entry : ((Map<String, Object>) map).entrySet()) {
                    if (this.isTable(entry.getValue()) && this.random.nextBoolean()) {
                        later.add(entry);
                        continue;
                    }
                    this.keyValue(text, this.key(entry.getKey()), entry.getValue());
                }
                for (final Map.Entry<String, Object> entry : later) {
                    this.section(text, path + "." + this.key(entry.getKey()), entry.getValue());
                }
            } else {
                for (final Object table : (List<Object>) value) {
                    text.append("[[").append(this.space()).append(path).append(this.space()).append("]]");
                    this.comment(text);
                    for (final Map.Entry<String, Object> entry : ((Map<String, Object>) table).entrySet()) {
                        this.keyValue(text, this.key(entry.getKey()), entry.getValue());
                    }
                }
            }
        }

        private void keyValue(@NotNull final StringBuilder text, @NotNull final String key,
                              @NotNull final Object value) {
            text.append(this.space()).append(key).append(this.space()).append('=').append(this.space());
            this.inline(text, value);
            this.comment(text);
        }

        @SuppressWarnings("unchecked")
        private void inline(@NotNull final StringBuilder text, @NotNull final Object value) {
            if (value instanceof Map<?, ?> map) {
                text.append('{').append(this.space());
                boolean first = true;
                for (final Map.Entry<String, Object> entry : ((Map<String, Object>) map).entrySet()) {
                    if (!first) {
                        text.append(this.space()).append(',').append(this.space());
                    }
                    first = false;
                    text.append(this.key(entry.getKey())).append(this.space()).append('=').append(this.space());
                    this.inline(text, entry.getValue());
                }
                text.append(this.space()).append('}');
            } else if (value instanceof List<?> list) {
                text.append('[');
                for (int i = 0; i < list.size(); i++) {
                    this.arrayGap(text);
                    this.inline(text, list.get(i));
                    if (i < list.size() - 1 || this.random.nextBoolean()) {
                        this.arrayGap(text);
                        text.append(',');
                    }
                }
                this.arrayGap(text);
                text.append(']');
            } else if (value instanceof String string) {
                text.append(this.quoted(string));
            } else if (value instanceof BigDecimal decimal) {
                text.append(this.decimals.get(decimal));
            } else if (value instanceof Long || value instanceof BigInteger) {
                text.append(this.spelled(value.toString()));
            } else {
                text.append(value);
            }
        }

        /** Writes an integer with a plus sign and underscores between digits, sometimes. */
        @NotNull
        private String spelled(@NotNull final String integer) {
            final String signed = !integer.startsWith("-") && this.random.nextInt(4) == 0 ? "+" + integer : integer;
            if (this.random.nextBoolean()) {
                return signed;
            }
            final StringBuilder spelled = new StringBuilder();
            for (int i = 0; i < signed.length(); i++) {
                final char c = signed.charAt(i);
                if (i > 0 && Character.isDigit(c) && Character.isDigit(signed.charAt(i - 1))
                        && this.random.nextInt(4) == 0) {
                    spelled.append('_');
                }
                spelled.append(c);
            }
            return spelled.toString();
        }

        private void arrayGap(@NotNull final StringBuilder text) {
            switch (this.random.nextInt(5)) {
                case 0 -> text.append('\n');
                case 1 -> {
                    text.append(' ');
                    this.comment(text);
                }
                case 2 -> text.append(this.random.nextBoolean() ? "\r\n" : "\t");
                default -> text.append(this.space());
            }
        }

        @NotNull
        private String key(@NotNull final String key) {
            if (key.matches("[A-Za-z0-9_-]+") && this.random.nextBoolean()) {
                return key;
            }
            return this.random.nextBoolean() || key.indexOf('\'') >= 0 ? basic(key) : "'" + key + "'";
        }

        @NotNull
        private String quoted(@NotNull final String value) {
            final int choice = this.random.nextInt(4);
            if (choice == 1 && value.indexOf('\'') < 0 && value.indexOf('\n') < 0) {
                return "'" + value + "'";
            }
            if (choice == 2 && !value.contains("'''") && !value.startsWith("\n") && !value.endsWith("'")) {
                return "'''" + value + "'''";
            }
            if (choice == 3 && !value.startsWith("\n")) {
                return "\"\"\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"\"\"";
            }
            return basic(value);
        }

        @NotNull
        private static String basic(@NotNull final String value) {
            return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")
                    .replace("\t", "\\t") + "\"";
        }

        @NotNull
        private String space() {
            return switch (this.random.nextInt(4)) {
                case 0 -> "";
                case 1 -> "\t";
                default -> " ";
            };
        }

        private void comment(@NotNull final StringBuilder text) {
            if (this.random.nextInt(3) == 0) {
                text.append(" # ").append(DIGITS[this.random.nextInt(DIGITS.length)]).append(" = [\"'{");
            }
            text.append(this.random.nextInt(4) == 0 ? "\r\n" : "\n");
        }
    }
}
