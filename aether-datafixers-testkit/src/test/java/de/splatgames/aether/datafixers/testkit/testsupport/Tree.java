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

package de.splatgames.aether.datafixers.testkit.testsupport;

import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.codec.json.jackson.JacksonJsonOps;
import de.splatgames.aether.datafixers.codec.toml.jackson.JacksonTomlOps;
import de.splatgames.aether.datafixers.codec.xml.jackson.JacksonXmlOps;
import de.splatgames.aether.datafixers.codec.yaml.jackson.JacksonYamlOps;
import de.splatgames.aether.datafixers.codec.yaml.snakeyaml.SnakeYamlOps;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.SplittableRandom;
import java.util.stream.Collectors;
import java.util.stream.LongStream;
import java.util.stream.Stream;

/**
 * A format-free model of a data tree for property tests, with a seeded generator and a way to build the same tree in
 * each of the six formats.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
public final class Tree {

    /**
     * The six formats of the codec module, by name.
     */
    public static final Map<String, DynamicOps<?>> FORMATS = formats();

    private Tree() {
        // Holder of the node types
    }

    @NotNull
    private static Map<String, DynamicOps<?>> formats() {
        final Map<String, DynamicOps<?>> result = new LinkedHashMap<>();
        result.put("gson", GsonOps.INSTANCE);
        result.put("jackson-json", JacksonJsonOps.INSTANCE);
        result.put("jackson-yaml", JacksonYamlOps.INSTANCE);
        result.put("snakeyaml", SnakeYamlOps.INSTANCE);
        result.put("jackson-toml", JacksonTomlOps.INSTANCE);
        result.put("jackson-xml", JacksonXmlOps.INSTANCE);
        return Collections.unmodifiableMap(result);
    }

    /**
     * Returns the names of the six formats, for {@code @MethodSource}.
     *
     * @return the names, never {@code null}
     */
    @NotNull
    public static Stream<String> formatNames() {
        return FORMATS.keySet().stream();
    }

    /**
     * Returns the fixed seeds the property tests run with.
     *
     * @param count the number of seeds
     * @return the seeds, never {@code null}
     */
    @NotNull
    public static LongStream seeds(final int count) {
        return LongStream.range(0, count).map(index -> 0x7E57L + index * 0x9E3779B97F4A7C15L);
    }

    /**
     * One node of a tree.
     *
     * @author Erik Pförtner
     * @since 1.0.0
     */
    public sealed interface Node permits Str, Int, Bool, Items, Obj {

        /**
         * Returns a readable text of the node.
         *
         * @return the text, never {@code null}
         */
        @NotNull
        String text();
    }

    /**
     * A text.
     *
     * @param value the text
     * @author Erik Pförtner
     * @since 1.0.0
     */
    public record Str(@NotNull String value) implements Node {

        /**
         * {@inheritDoc}
         *
         * @return {@inheritDoc}
         */
        @Override
        @NotNull
        public String text() {
            return '"' + this.value + '"';
        }
    }

    /**
     * An integer.
     *
     * @param value the number
     * @author Erik Pförtner
     * @since 1.0.0
     */
    public record Int(int value) implements Node {

        /**
         * {@inheritDoc}
         *
         * @return {@inheritDoc}
         */
        @Override
        @NotNull
        public String text() {
            return Integer.toString(this.value);
        }
    }

    /**
     * A boolean.
     *
     * @param value the boolean
     * @author Erik Pförtner
     * @since 1.0.0
     */
    public record Bool(boolean value) implements Node {

        /**
         * {@inheritDoc}
         *
         * @return {@inheritDoc}
         */
        @Override
        @NotNull
        public String text() {
            return Boolean.toString(this.value);
        }
    }

    /**
     * A list.
     *
     * @param items the entries in order
     * @author Erik Pförtner
     * @since 1.0.0
     */
    public record Items(@NotNull List<Node> items) implements Node {

        /**
         * Copies the entries.
         *
         * @param items the entries in order
         */
        public Items {
            items = List.copyOf(items);
        }

        /**
         * {@inheritDoc}
         *
         * @return {@inheritDoc}
         */
        @Override
        @NotNull
        public String text() {
            return this.items.stream().map(Node::text).collect(Collectors.joining(",", "[", "]"));
        }
    }

    /**
     * An object with fields in insertion order.
     *
     * @param fields the fields
     * @author Erik Pförtner
     * @since 1.0.0
     */
    public record Obj(@NotNull Map<String, Node> fields) implements Node {

        /**
         * Copies the fields, keeping their order.
         *
         * @param fields the fields
         */
        public Obj {
            fields = Collections.unmodifiableMap(new LinkedHashMap<>(fields));
        }

        /**
         * {@inheritDoc}
         *
         * @return {@inheritDoc}
         */
        @Override
        @NotNull
        public String text() {
            return this.fields.entrySet().stream()
                    .map(entry -> '"' + entry.getKey() + "\":" + entry.getValue().text())
                    .collect(Collectors.joining(",", "{", "}"));
        }
    }

    /**
     * Builds the tree in a format.
     *
     * @param ops  the format
     * @param node the tree
     * @param <T>  the value type of the format
     * @return the tree as a dynamic value, never {@code null}
     */
    @NotNull
    public static <T> Dynamic<T> dynamic(@NotNull final DynamicOps<T> ops, @NotNull final Node node) {
        return new Dynamic<>(ops, build(ops, node));
    }

    @NotNull
    private static <T> T build(@NotNull final DynamicOps<T> ops, @NotNull final Node node) {
        if (node instanceof Str str) {
            return ops.createString(str.value());
        }
        if (node instanceof Int number) {
            return ops.createInt(number.value());
        }
        if (node instanceof Bool bool) {
            return ops.createBoolean(bool.value());
        }
        if (node instanceof Items items) {
            return ops.createList(items.items().stream().map(item -> build(ops, item)));
        }
        T result = ops.emptyMap();
        for (final Map.Entry<String, Node> entry : ((Obj) node).fields().entrySet()) {
            result = ops.set(result, entry.getKey(), build(ops, entry.getValue()));
        }
        return result;
    }

    /**
     * A seeded generator of trees whose root is an object.
     *
     * @author Erik Pförtner
     * @since 1.0.0
     */
    public static final class Gen {

        private static final List<String> KEYS = List.of(
                "name", "level", "pos", "x", "y", "items", "größe", "名前", "a_b", "id", "on", "emoji😀");

        private static final List<String> TEXTS = List.of(
                "", "Alice", "a b", "größe", "名前", "😀", "line\nbreak", "tab\t", "\"quoted\"", "0", "true");

        private final SplittableRandom random;

        /**
         * Creates a generator for a seed.
         *
         * @param seed the seed
         */
        public Gen(final long seed) {
            this.random = new SplittableRandom(seed);
        }

        /**
         * Returns the random source.
         *
         * @return the random source, never {@code null}
         */
        @NotNull
        public SplittableRandom random() {
            return this.random;
        }

        /**
         * Generates an object of up to six fields, nested at most four levels.
         *
         * @return a new object, never {@code null}
         */
        @NotNull
        public Obj object() {
            return this.object(0);
        }

        @NotNull
        private Obj object(final int depth) {
            final List<String> keys = new ArrayList<>(KEYS);
            Collections.shuffle(keys, new Random(this.random.nextLong()));
            final int count = this.random.nextInt(7);
            final Map<String, Node> fields = new LinkedHashMap<>();
            for (int index = 0; index < count; index++) {
                fields.put(keys.get(index), this.node(depth + 1));
            }
            return new Obj(fields);
        }

        /**
         * Generates a scalar: a text, an integer or a boolean.
         *
         * @return a new scalar, never {@code null}
         */
        @NotNull
        public Node scalar() {
            return switch (this.random.nextInt(3)) {
                case 0 -> new Str(TEXTS.get(this.random.nextInt(TEXTS.size())));
                case 1 -> new Int(this.random.nextInt(5) == 0
                        ? new int[] {Integer.MIN_VALUE, Integer.MAX_VALUE, 0, -1}[this.random.nextInt(4)]
                        : this.random.nextInt(-1000, 1000));
                default -> new Bool(this.random.nextBoolean());
            };
        }

        @NotNull
        private Node node(final int depth) {
            if (depth >= 4) {
                return this.scalar();
            }
            return switch (this.random.nextInt(6)) {
                case 0 -> this.object(depth);
                case 1 -> {
                    final List<Node> items = new ArrayList<>();
                    final int count = this.random.nextInt(4);
                    for (int index = 0; index < count; index++) {
                        items.add(this.scalar());
                    }
                    yield new Items(items);
                }
                default -> this.scalar();
            };
        }

        /**
         * Returns the tree with the fields of every object in a new random order.
         *
         * @param node the tree
         * @return the reordered tree, never {@code null}
         */
        @NotNull
        public Node shuffled(@NotNull final Node node) {
            if (node instanceof Obj obj) {
                final List<String> keys = new ArrayList<>(obj.fields().keySet());
                Collections.shuffle(keys, new Random(this.random.nextLong()));
                final Map<String, Node> fields = new LinkedHashMap<>();
                keys.forEach(key -> fields.put(key, this.shuffled(Objects.requireNonNull(obj.fields().get(key)))));
                return new Obj(fields);
            }
            return node;
        }
    }
}
