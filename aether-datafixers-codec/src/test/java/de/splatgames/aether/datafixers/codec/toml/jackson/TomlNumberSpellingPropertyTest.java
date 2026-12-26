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
import com.fasterxml.jackson.dataformat.toml.TomlMapper;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
import java.util.stream.LongStream;

import static org.junit.jupiter.api.Assertions.fail;

/**
 * Reads generated TOML documents full of numbers with the mapper of {@link JacksonTomlOps#INSTANCE} and checks that
 * each number is read as it is written: an integer with its exact value, a decimal with its exact digits and scale,
 * {@code inf} and {@code nan} as doubles, and dates as their text. Each document is also written and read again.
 *
 * <p>Many of the decimals have the spelling the mapper uses inside for long negative integers, so that a decimal
 * that is mistaken for such an integer, or the other way round, shows. Each failure names the seed.</p>
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("TOML numbers in every spelling")
class TomlNumberSpellingPropertyTest {

    private static final int SEEDS = 600;

    private final TomlMapper mapper = JacksonTomlOps.INSTANCE.mapper();

    @Test
    @DisplayName("every number of a generated document is read as it is written, also after writing it again")
    void everyNumberReadsAsWritten() {
        LongStream.range(1, SEEDS + 1L).map(i -> i * 0x9E3779B97F4A7C15L).forEach(seed -> {
            final SplittableRandom random = new SplittableRandom(seed);
            final Document document = Document.generate(random::nextInt);
            final String problem = document.check(this.mapper, true);
            if (problem != null) {
                fail("seed " + seed + ": " + problem + "\n--- text ---\n" + document.text());
            }
        });
    }

    @Test
    @DisplayName("a copy of the mapper reads every number the same way, though it writes with the defaults of Jackson")
    void copyReadsAsWritten() {
        final TomlMapper copy = this.mapper.copy();
        LongStream.range(1, 101).map(i -> i * 0x9E3779B97F4A7C15L).forEach(seed -> {
            final SplittableRandom random = new SplittableRandom(seed);
            final Document document = Document.generate(random::nextInt);
            final String problem = document.check(copy, false);
            if (problem != null) {
                fail("seed " + seed + ": " + problem + "\n--- text ---\n" + document.text());
            }
        });
    }

    /**
     * A generated document: each value is named {@code v<n>} and placed at the top, in an array, an inline table or
     * a table; {@link #check(TomlMapper)} finds every value again by its place.
     *
     * @param text      the TOML text
     * @param spellings the values in the order of their names
     * @param places    for each value the way to find it: {@code top}, {@code array}, {@code inline} or {@code table}
     */
    record Document(@NotNull String text, @NotNull List<TomlSpellings.Spelling> spellings,
                    @NotNull List<String> places) {

        @NotNull
        static Document generate(@NotNull final TomlSpellings.Choices choices) {
            final StringBuilder top = new StringBuilder();
            final StringBuilder table = new StringBuilder("[t]\n");
            final List<TomlSpellings.Spelling> spellings = new ArrayList<>();
            final List<String> places = new ArrayList<>();
            final int count = 1 + choices.next(8);
            for (int i = 0; i < count; i++) {
                final TomlSpellings.Spelling spelling = TomlSpellings.next(choices);
                spellings.add(spelling);
                final String name = "v" + i;
                switch (choices.next(4)) {
                    case 0 -> {
                        places.add("array");
                        top.append(name).append(" = [ ").append(spelling.text()).append(" ,\n# ")
                                .append(spelling.text()).append("\n]\n");
                    }
                    case 1 -> {
                        places.add("inline");
                        top.append(name).append(" = {x = ").append(spelling.text()).append("}\n");
                    }
                    case 2 -> {
                        places.add("table");
                        table.append(name).append("=").append(spelling.text()).append(" # = 1\n");
                    }
                    default -> {
                        places.add("top");
                        top.append(name).append(" = ").append(spelling.text()).append('\n');
                    }
                }
            }
            return new Document(top.append(table).toString(), spellings, places);
        }

        /**
         * Reads the text, then writes and reads it again, and compares every value.
         *
         * @param mapper    the mapper
         * @param roundTrip whether to write the tree and read it again
         * @return {@code null} if all values are as written, otherwise the first difference
         */
        @Nullable
        String check(@NotNull final TomlMapper mapper, final boolean roundTrip) {
            try {
                final JsonNode read = mapper.readTree(this.text);
                final String first = this.compare(read, false);
                if (first != null || !roundTrip) {
                    return first;
                }
                final String written = mapper.writeValueAsString(read);
                final String again = this.compare(mapper.readTree(written), true);
                return again == null ? null : "after writing: " + again + "\n--- written ---\n" + written;
            } catch (final JsonProcessingException e) {
                return "not read: " + e.getOriginalMessage();
            }
        }

        @Nullable
        private String compare(@NotNull final JsonNode root, final boolean written) {
            for (int i = 0; i < this.spellings.size(); i++) {
                final String name = "v" + i;
                final JsonNode node = switch (this.places.get(i)) {
                    case "array" -> root.path(name).get(0);
                    case "inline" -> root.path(name).get("x");
                    case "table" -> root.path("t").get(name);
                    default -> root.get(name);
                };
                final TomlSpellings.Spelling spelling = this.spellings.get(i);
                final String mismatch = (written ? spelling.written() : spelling).mismatch(node);
                if (mismatch != null) {
                    return name + " " + mismatch;
                }
            }
            return null;
        }
    }
}
