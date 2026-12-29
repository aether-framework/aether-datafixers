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

package de.splatgames.aether.datafixers.schematools.testsupport;

import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.schematools.testsupport.SchemaModel.Field;
import de.splatgames.aether.datafixers.schematools.testsupport.SchemaModel.ListOf;
import de.splatgames.aether.datafixers.schematools.testsupport.SchemaModel.Named;
import de.splatgames.aether.datafixers.schematools.testsupport.SchemaModel.Node;
import de.splatgames.aether.datafixers.schematools.testsupport.SchemaModel.Opt;
import de.splatgames.aether.datafixers.schematools.testsupport.SchemaModel.Prim;
import de.splatgames.aether.datafixers.schematools.testsupport.SchemaModel.Rec;
import de.splatgames.aether.datafixers.schematools.testsupport.SchemaModel.Recursive;
import de.splatgames.aether.datafixers.schematools.testsupport.SchemaModel.Sum;
import de.splatgames.aether.datafixers.schematools.testsupport.SchemaModel.Tagged;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.SplittableRandom;
import java.util.TreeMap;
import java.util.stream.LongStream;

/**
 * A seeded generator of {@link SchemaModel} nodes and schemas.
 *
 * <p>All randomness comes from one {@link SplittableRandom}, so a seed reproduces a case exactly. The nesting depth
 * stays moderate (at most {@link #MAX_DEPTH}).</p>
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
public final class SchemaGen {

    /**
     * The deepest nesting a generated node reaches.
     */
    public static final int MAX_DEPTH = 4;

    /**
     * The type references generated schemas draw from.
     */
    public static final List<TypeReference> REFERENCES = List.of(
            new TypeReference("player"), new TypeReference("world"), new TypeReference("entity"),
            new TypeReference("item"), new TypeReference("config"));

    /**
     * Field names, including some outside ASCII; {@code next} is left out because recursive nodes use it.
     */
    private static final List<String> NAMES = List.of(
            "a", "b", "c", "name", "level", "xp", "pos", "x", "y", "größe", "名前", "type", "id_2");

    private static final List<String> TAGS = List.of("kind", "type", "variant");

    private static final List<String> CHOICES = List.of("cat", "dog", "fish", "äpfel", "z");

    private final SplittableRandom random;

    /**
     * Creates a generator for one seed.
     *
     * @param seed the seed
     */
    public SchemaGen(final long seed) {
        this.random = new SplittableRandom(seed);
    }

    /**
     * Returns the fixed seeds that the property tests run with.
     *
     * @param count the number of seeds
     * @return the seeds, never {@code null}
     */
    @NotNull
    public static LongStream seeds(final int count) {
        return LongStream.range(0, count).map(index -> 0x5EEDL * 31 + index * 0x9E3779B97F4A7C15L);
    }

    /**
     * Returns the random source, for decisions a test makes itself.
     *
     * @return the random source, never {@code null}
     */
    @NotNull
    public SplittableRandom random() {
        return this.random;
    }

    /**
     * Generates a node of any kind.
     *
     * @param depth the current depth; {@code 0} at the top
     * @return a new node, never {@code null}
     */
    @NotNull
    public Node node(final int depth) {
        if (depth >= MAX_DEPTH) {
            return this.prim();
        }
        final int choice = this.random.nextInt(14);
        return switch (choice) {
            case 0, 1, 2, 3 -> this.prim();
            case 4, 5, 6 -> this.record(depth + 1);
            case 7 -> new ListOf(this.node(depth + 1));
            case 8 -> new Opt(this.node(depth + 1));
            case 9 -> new Sum(this.node(depth + 1), this.node(depth + 1));
            case 10, 11 -> this.tagged(depth + 1);
            case 12 -> new Named(this.pick(List.of("Id", "Pos", "Name")), this.node(depth + 1));
            default -> new Recursive(this.pick(List.of("Chain", "Link")), this.pick(NAMES), this.prim());
        };
    }

    /**
     * Generates a primitive.
     *
     * @return a new primitive, never {@code null}
     */
    @NotNull
    public Prim prim() {
        return new Prim(this.pick(Prim.KINDS));
    }

    /**
     * Generates a record of one to five fields with distinct names.
     *
     * @param depth the current depth
     * @return a new record, never {@code null}
     */
    @NotNull
    public Rec record(final int depth) {
        final List<String> names = new ArrayList<>(NAMES);
        Collections.shuffle(names, new Random(this.random.nextLong()));
        final int count = 1 + this.random.nextInt(5);
        final List<Field> fields = new ArrayList<>();
        for (int index = 0; index < count; index++) {
            fields.add(new Field(names.get(index), this.random.nextInt(4) == 0, this.node(depth)));
        }
        return new Rec(fields);
    }

    /**
     * Generates a record whose fields all have primitive types.
     *
     * @return a new record, never {@code null}
     */
    @NotNull
    public Rec flatRecord() {
        return this.record(MAX_DEPTH);
    }

    /**
     * Generates a tagged choice of one to three choices.
     *
     * @param depth the current depth
     * @return a new tagged choice, never {@code null}
     */
    @NotNull
    public Tagged tagged(final int depth) {
        final Map<String, Node> choices = new TreeMap<>();
        final int count = 1 + this.random.nextInt(3);
        while (choices.size() < count) {
            choices.put(this.pick(CHOICES), this.record(Math.min(depth + 1, MAX_DEPTH)));
        }
        return new Tagged(this.pick(TAGS), new TreeMap<>(choices));
    }

    /**
     * Generates a map of one to all {@link #REFERENCES} to top-level records or tagged choices.
     *
     * @return the types, never {@code null}
     */
    @NotNull
    public Map<TypeReference, Node> types() {
        final List<TypeReference> refs = new ArrayList<>(REFERENCES);
        Collections.shuffle(refs, new Random(this.random.nextLong()));
        final int count = 1 + this.random.nextInt(refs.size());
        final Map<TypeReference, Node> result = new LinkedHashMap<>();
        for (int index = 0; index < count; index++) {
            result.put(refs.get(index), this.random.nextInt(5) == 0 ? this.tagged(1) : this.record(1));
        }
        return result;
    }

    /**
     * Returns the node with the fields of every record in a new random order. The structure stays the same.
     *
     * @param node the node
     * @return the reordered node, never {@code null}
     */
    @NotNull
    public Node shuffled(@NotNull final Node node) {
        if (node instanceof Rec rec) {
            final List<Field> fields = new ArrayList<>();
            for (final Field field : rec.fields()) {
                fields.add(new Field(field.name(), field.optional(), this.shuffled(field.type())));
            }
            Collections.shuffle(fields, new Random(this.random.nextLong()));
            return new Rec(fields);
        }
        if (node instanceof ListOf list) {
            return new ListOf(this.shuffled(list.element()));
        }
        if (node instanceof Opt opt) {
            return new Opt(this.shuffled(opt.element()));
        }
        if (node instanceof Sum sum) {
            return new Sum(this.shuffled(sum.left()), this.shuffled(sum.right()));
        }
        if (node instanceof Named named) {
            return new Named(named.name(), this.shuffled(named.target()));
        }
        if (node instanceof Tagged tagged) {
            final Map<String, Node> choices = new TreeMap<>();
            tagged.choices().forEach((key, choice) -> choices.put(key, this.shuffled(choice)));
            return new Tagged(tagged.tag(), new TreeMap<>(choices));
        }
        return node;
    }

    /**
     * Returns a variant of the types: some types dropped, some added, some top-level records changed.
     *
     * @param types the original types
     * @return the changed types, never {@code null}
     */
    @NotNull
    public Map<TypeReference, Node> mutated(@NotNull final Map<TypeReference, Node> types) {
        final Map<TypeReference, Node> result = new LinkedHashMap<>();
        types.forEach((reference, node) -> {
            final int action = this.random.nextInt(6);
            if (action == 0) {
                return;
            }
            result.put(reference, action == 1 && node instanceof Rec rec ? this.changedRecord(rec) : node);
        });
        for (final TypeReference reference : REFERENCES) {
            if (!result.containsKey(reference) && !types.containsKey(reference) && this.random.nextInt(4) == 0) {
                result.put(reference, this.record(1));
            }
        }
        return result;
    }

    @NotNull
    private Rec changedRecord(@NotNull final Rec rec) {
        final List<Field> fields = new ArrayList<>(rec.fields());
        final int index = this.random.nextInt(fields.size());
        final Field old = fields.get(index);
        fields.set(index, switch (this.random.nextInt(3)) {
            case 0 -> new Field(old.name(), !old.optional(), old.type());
            case 1 -> new Field(old.name(), old.optional(), this.node(2));
            default -> new Field(old.name(), old.optional(), new ListOf(old.type()));
        });
        return new Rec(fields);
    }

    @NotNull
    private <T> T pick(@NotNull final List<T> values) {
        return values.get(this.random.nextInt(values.size()));
    }
}
