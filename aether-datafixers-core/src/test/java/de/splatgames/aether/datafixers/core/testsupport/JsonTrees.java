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


package de.splatgames.aether.datafixers.core.testsupport;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
import java.util.stream.LongStream;

/**
 * Seeded generators of small JSON trees and dotted paths for property tests.
 *
 * <p>Field names and path segments come from a small alphabet, so that random paths often hit existing fields,
 * numbers in a path meet both lists and objects, and renames collide with existing fields. Numbers are integers or
 * halves, so that Gson and Jackson agree on their equality. The depth stays at four, far below any recursion limit.</p>
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
public final class JsonTrees {

    /**
     * The fixed seeds of every property test; a failure names the seed, so that the case can be replayed.
     */
    public static final long[] SEEDS = LongStream.rangeClosed(1, 8).map(i -> 0x5DEECE66DL * i + 0xBL).toArray();

    /**
     * Names used for fields and for path segments. The numbers and {@code "01"} reach list entries or miss them.
     */
    private static final String[] NAMES = {"a", "b", "c", "d", "0", "1", "2"};

    /**
     * Path segments, the names plus segments that are never a valid list index.
     */
    private static final String[] SEGMENTS = {"a", "b", "c", "d", "0", "1", "2", "01", "-1", "x.y"};

    /**
     * Texts with edge cases: empty, a number as text, a surrogate pair, a line break.
     */
    private static final String[] TEXTS = {"", "x", "5", "true", "\uD83D\uDE00", "line\r\nbreak", "null"};

    private JsonTrees() {
        // static helpers only
    }

    /**
     * Creates a random tree whose root is an object.
     *
     * @param random the source of randomness
     * @return a new object
     */
    @NotNull
    public static JsonObject object(@NotNull final SplittableRandom random) {
        return (JsonObject) object(random, 3);
    }

    /**
     * Creates a random tree of any kind, an object most of the time.
     *
     * @param random the source of randomness
     * @return a new tree
     */
    @NotNull
    public static JsonElement tree(@NotNull final SplittableRandom random) {
        final int kind = random.nextInt(10);
        if (kind < 7) {
            return object(random, 3);
        }
        if (kind < 8) {
            return list(random, 3);
        }
        return primitive(random);
    }

    /**
     * Creates a random value of at most the given depth.
     *
     * @param random the source of randomness
     * @param depth  the remaining depth
     * @return a new value
     */
    @NotNull
    public static JsonElement value(@NotNull final SplittableRandom random, final int depth) {
        if (depth <= 0) {
            return primitive(random);
        }
        final int kind = random.nextInt(10);
        if (kind < 3) {
            return object(random, depth - 1);
        }
        if (kind < 5) {
            return list(random, depth - 1);
        }
        return primitive(random);
    }

    @NotNull
    private static JsonElement object(@NotNull final SplittableRandom random, final int depth) {
        final JsonObject object = new JsonObject();
        final int size = random.nextInt(5);
        for (int i = 0; i < size; i++) {
            object.add(NAMES[random.nextInt(NAMES.length)], value(random, depth));
        }
        return object;
    }

    @NotNull
    private static JsonElement list(@NotNull final SplittableRandom random, final int depth) {
        final JsonArray array = new JsonArray();
        final int size = random.nextInt(4);
        for (int i = 0; i < size; i++) {
            array.add(value(random, depth));
        }
        return array;
    }

    /**
     * Creates a random single value: null, a boolean, a number, or a text.
     *
     * @param random the source of randomness
     * @return a new single value
     */
    @NotNull
    public static JsonElement primitive(@NotNull final SplittableRandom random) {
        return switch (random.nextInt(6)) {
            case 0 -> JsonNull.INSTANCE;
            case 1 -> new JsonPrimitive(random.nextBoolean());
            case 2 -> new JsonPrimitive(random.nextInt(-3, 10));
            case 3 -> new JsonPrimitive(random.nextInt(-6, 6) + 0.5);
            default -> new JsonPrimitive(TEXTS[random.nextInt(TEXTS.length)]);
        };
    }

    /**
     * Creates a random field name.
     *
     * @param random the source of randomness
     * @return one of the names
     */
    @NotNull
    public static String name(@NotNull final SplittableRandom random) {
        return NAMES[random.nextInt(NAMES.length)];
    }

    /**
     * Creates a random path of one to three segments as a list. A segment may contain a dot; {@link #join} then
     * makes a path of more segments from it.
     *
     * @param random the source of randomness
     * @return the segments
     */
    @NotNull
    public static List<String> path(@NotNull final SplittableRandom random) {
        final int length = 1 + random.nextInt(3);
        final List<String> segments = new ArrayList<>();
        for (int i = 0; i < length; i++) {
            final String segment = SEGMENTS[random.nextInt(SEGMENTS.length)];
            if (segment.indexOf('.') >= 0) {
                segments.addAll(List.of(segment.split("\\.")));
            } else {
                segments.add(segment);
            }
        }
        return segments;
    }

    /**
     * Joins segments to a dotted path.
     *
     * @param segments the segments
     * @return the path text
     */
    @NotNull
    public static String join(@NotNull final List<String> segments) {
        return String.join(".", segments);
    }
}
