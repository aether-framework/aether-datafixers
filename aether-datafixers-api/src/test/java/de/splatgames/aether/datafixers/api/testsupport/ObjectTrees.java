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


package de.splatgames.aether.datafixers.api.testsupport;

import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.stream.LongStream;

/**
 * Seeded generators of small trees for the test ops of this module ({@code LinkedHashMap}, {@code List}, texts,
 * integers, booleans) and of dotted paths. Names and segments come from a small alphabet, so that paths often hit
 * existing values and numbers meet both lists and objects. The depth stays at four.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
public final class ObjectTrees {

    /**
     * The fixed seeds of every property test of this module; a failure names its seed.
     */
    public static final long[] SEEDS = LongStream.rangeClosed(1, 8).map(i -> 0x9E3779B97F4A7C15L * i).toArray();

    private static final String[] NAMES = {"a", "b", "c", "0", "1", "2"};
    private static final String[] SEGMENTS = {"a", "b", "c", "0", "1", "2", "01", "-1", " "};
    private static final String[] TEXTS = {"", "x", "5", "\uD83D\uDE00", "a.b"};

    private ObjectTrees() {
        // static helpers only
    }

    /**
     * Creates a random object of depth at most three.
     *
     * @param random the source of randomness
     * @return a new mutable object
     */
    @NotNull
    public static Map<String, Object> object(@NotNull final SplittableRandom random) {
        return object(random, 3);
    }

    @NotNull
    private static Map<String, Object> object(@NotNull final SplittableRandom random, final int depth) {
        final Map<String, Object> object = new LinkedHashMap<>();
        final int size = random.nextInt(5);
        for (int i = 0; i < size; i++) {
            object.put(NAMES[random.nextInt(NAMES.length)], value(random, depth));
        }
        return object;
    }

    /**
     * Creates a random value of at most the given depth.
     *
     * @param random the source of randomness
     * @param depth  the remaining depth
     * @return a new value
     */
    @NotNull
    public static Object value(@NotNull final SplittableRandom random, final int depth) {
        final int kind = random.nextInt(10);
        if (depth > 0 && kind < 3) {
            return object(random, depth - 1);
        }
        if (depth > 0 && kind < 5) {
            final List<Object> list = new ArrayList<>();
            final int size = random.nextInt(4);
            for (int i = 0; i < size; i++) {
                list.add(value(random, depth - 1));
            }
            return List.copyOf(list);
        }
        return switch (random.nextInt(3)) {
            case 0 -> random.nextInt(-3, 10);
            case 1 -> random.nextBoolean();
            default -> TEXTS[random.nextInt(TEXTS.length)];
        };
    }

    /**
     * Creates a random field name.
     *
     * @param random the source of randomness
     * @return a name
     */
    @NotNull
    public static String name(@NotNull final SplittableRandom random) {
        return NAMES[random.nextInt(NAMES.length)];
    }

    /**
     * Creates a random path of one to three segments.
     *
     * @param random the source of randomness
     * @return the segments
     */
    @NotNull
    public static List<String> path(@NotNull final SplittableRandom random) {
        final int length = 1 + random.nextInt(3);
        final List<String> segments = new ArrayList<>();
        for (int i = 0; i < length; i++) {
            segments.add(SEGMENTS[random.nextInt(SEGMENTS.length)]);
        }
        return segments;
    }
}
