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

package de.splatgames.aether.datafixers.codec.types;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import de.splatgames.aether.datafixers.api.dsl.DSL;
import de.splatgames.aether.datafixers.api.type.template.TypeTemplate;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Generates DSL templates together with JSON data that fits them.
 *
 * <p>A {@link Schema} is a template of primitives, lists, optionals, sums of distinguishable sides, named types,
 * products of fields, optional fields, optional parts and a remainder, tagged choices and two recursive types. Its
 * data generator returns Gson trees that the type built from the template reads, and writes back unchanged.</p>
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
final class TypeShapes {

    private TypeShapes() {
    }

    /**
     * What written data looks like; the two sides of a sum must differ in it. {@code ANY} may be {@code null}.
     */
    enum Kind { BOOL, NUMBER, STRING, LIST, OBJECT, ANY }

    /**
     * A template with a generator of data that fits it.
     *
     * @param template the template
     * @param data     generates data for the template
     * @param kind     what the data looks like
     * @param text     a description for failure messages
     */
    record Schema(@NotNull TypeTemplate template, @NotNull Function<Gen, JsonElement> data, @NotNull Kind kind,
                  @NotNull String text) {

        /**
         * Describes the shape, so that a failure names it.
         *
         * @return the description, never {@code null}
         */
        @NotNull
        @Override
        public String toString() {
            return this.text;
        }
    }

    /**
     * Returns a primitive schema.
     *
     * @param gen the generator, must not be {@code null}
     * @return the schema, never {@code null}
     */
    @NotNull
    static Schema primitive(@NotNull final Gen gen) {
        return switch (gen.nextInt(8)) {
            case 0 -> new Schema(DSL.bool(), g -> new JsonPrimitive(g.nextBoolean()), Kind.BOOL, "bool");
            case 1 -> new Schema(DSL.intType(), g -> new JsonPrimitive(g.anyInt()), Kind.NUMBER, "int");
            case 2 -> new Schema(DSL.longType(), g -> new JsonPrimitive(g.anyLong()), Kind.NUMBER, "long");
            case 3 -> new Schema(DSL.floatType(), g -> new JsonPrimitive(g.finiteFloat()), Kind.NUMBER, "float");
            case 4 -> new Schema(DSL.doubleType(), g -> new JsonPrimitive(g.finiteDouble()), Kind.NUMBER, "double");
            case 5 -> new Schema(DSL.byteType(), g -> new JsonPrimitive((byte) g.anyInt()), Kind.NUMBER, "byte");
            case 6 -> new Schema(DSL.shortType(), g -> new JsonPrimitive((short) g.anyInt()), Kind.NUMBER, "short");
            default -> new Schema(DSL.string(), g -> new JsonPrimitive(g.string(5)), Kind.STRING, "string");
        };
    }

    /**
     * Returns a schema of at most the given depth.
     *
     * @param gen   the generator, must not be {@code null}
     * @param depth how deep compound schemas may nest
     * @return the schema, never {@code null}
     */
    @NotNull
    static Schema any(@NotNull final Gen gen, final int depth) {
        if (depth <= 0 || gen.chance(0.25)) {
            return primitive(gen);
        }
        return switch (gen.nextInt(10)) {
            case 0, 1 -> list(any(gen, depth - 1));
            case 2 -> optional(definite(gen, depth - 1));
            case 3 -> sum(gen, depth - 1);
            case 4 -> named(gen, any(gen, depth - 1));
            case 5 -> taggedChoice(gen, depth - 1);
            case 6 -> gen.nextBoolean() ? linkedList(gen) : tree(gen);
            default -> product(gen, depth - 1);
        };
    }

    /**
     * Returns a schema whose data is never {@code null} and whose kind is known.
     */
    @NotNull
    private static Schema definite(@NotNull final Gen gen, final int depth) {
        while (true) {
            final Schema schema = any(gen, depth);
            if (schema.kind() != Kind.ANY) {
                return schema;
            }
        }
    }

    @NotNull
    static Schema list(@NotNull final Schema element) {
        return new Schema(DSL.list(element.template()), g -> {
            final JsonArray array = new JsonArray();
            g.listOf(4, () -> element.data().apply(g)).forEach(array::add);
            return array;
        }, Kind.LIST, "list<" + element + ">");
    }

    @NotNull
    static Schema optional(@NotNull final Schema element) {
        return new Schema(DSL.optional(element.template()),
                g -> g.chance(0.3) ? JsonNull.INSTANCE : element.data().apply(g), Kind.ANY,
                "optional<" + element + ">");
    }

    @NotNull
    private static Schema sum(@NotNull final Gen gen, final int depth) {
        final Schema left = definite(gen, depth);
        Schema right = definite(gen, depth);
        while (right.kind() == left.kind()) {
            right = definite(gen, depth);
        }
        final Schema r = right;
        return new Schema(DSL.or(left.template(), right.template()),
                g -> g.nextBoolean() ? left.data().apply(g) : r.data().apply(g), Kind.ANY,
                "or<" + left + "," + right + ">");
    }

    @NotNull
    private static Schema named(@NotNull final Gen gen, @NotNull final Schema target) {
        final String name = "N" + gen.name();
        return new Schema(DSL.named(name, target.template()), target.data(), target.kind(),
                name + "=" + target);
    }

    /**
     * Returns a product of two to five components; component names are unique in the whole object.
     *
     * @param gen   the generator, must not be {@code null}
     * @param depth how deep the field types may nest
     * @return the schema, never {@code null}
     */
    @NotNull
    static Schema product(@NotNull final Gen gen, final int depth) {
        final Product product = new Product(gen, depth);
        final List<Component> components = product.components(gen.between(2, 5), true);
        final TypeTemplate[] templates = components.stream().map(Component::template).toArray(TypeTemplate[]::new);
        return new Schema(DSL.and(templates), g -> {
            final JsonObject object = new JsonObject();
            components.forEach(c -> c.write().accept(g, object));
            return object;
        }, Kind.OBJECT, "and" + components);
    }

    @NotNull
    private static Schema taggedChoice(@NotNull final Gen gen, final int depth) {
        final String tagField = "tag_" + gen.name();
        final Map<String, TypeTemplate> choices = new LinkedHashMap<>();
        final List<String> tags = new ArrayList<>();
        final List<Schema> bodies = new ArrayList<>();
        final int size = gen.between(1, 4);
        for (int i = 0; i < size; i++) {
            final String tag = "t" + i + gen.name();
            final Schema body = product(gen, depth);
            choices.put(tag, body.template());
            tags.add(tag);
            bodies.add(body);
        }
        return new Schema(DSL.taggedChoice(tagField, choices), g -> {
            final int index = g.nextInt(tags.size());
            final JsonObject object = new JsonObject();
            object.addProperty(tagField, tags.get(index));
            bodies.get(index).data().apply(g).getAsJsonObject().entrySet()
                    .forEach(e -> object.add(e.getKey(), e.getValue()));
            return object;
        }, Kind.OBJECT, "taggedChoice<" + tagField + ">" + tags);
    }

    /**
     * Returns the recursive type {@code node = (value: int, ?next: node)}.
     */
    @NotNull
    private static Schema linkedList(@NotNull final Gen gen) {
        final String name = "L" + gen.name();
        return new Schema(DSL.recursive(name, self -> DSL.and(DSL.field("value", DSL.intType()),
                DSL.optionalField("next", self))), g -> linkedData(g, g.nextInt(12)), Kind.OBJECT,
                "µ" + name + ".(value: int × ?next: " + name + ")");
    }

    @NotNull
    private static JsonElement linkedData(@NotNull final Gen gen, final int length) {
        final JsonObject node = new JsonObject();
        node.addProperty("value", gen.anyInt());
        if (length > 0) {
            node.add("next", linkedData(gen, length - 1));
        }
        return node;
    }

    /**
     * Returns the recursive type {@code tree = (label: string, children: List<tree>)}.
     */
    @NotNull
    private static Schema tree(@NotNull final Gen gen) {
        final String name = "T" + gen.name();
        return new Schema(DSL.recursive(name, self -> DSL.and(DSL.field("label", DSL.string()),
                DSL.field("children", DSL.list(self)))), g -> treeData(g, 4), Kind.OBJECT,
                "µ" + name + ".(label: string × children: List<" + name + ">)");
    }

    @NotNull
    private static JsonElement treeData(@NotNull final Gen gen, final int depth) {
        final JsonObject node = new JsonObject();
        node.addProperty("label", gen.string(3));
        final JsonArray children = new JsonArray();
        if (depth > 0) {
            gen.listOf(3, () -> treeData(gen, depth - 1)).forEach(children::add);
        }
        node.add("children", children);
        return node;
    }

    /**
     * Returns a small JSON tree of any shape, for remainders and foreign data.
     *
     * @param gen   the generator, must not be {@code null}
     * @param depth how deep it may nest
     * @return the tree, never {@code null}
     */
    @NotNull
    static JsonElement json(@NotNull final Gen gen, final int depth) {
        final int kind = depth <= 0 ? gen.nextInt(5) : gen.nextInt(7);
        return switch (kind) {
            case 0 -> new JsonPrimitive(gen.anyInt());
            case 1 -> new JsonPrimitive(gen.string(4));
            case 2 -> new JsonPrimitive(gen.nextBoolean());
            case 3 -> new JsonPrimitive(gen.finiteDouble());
            case 4 -> JsonNull.INSTANCE;
            case 5 -> {
                final JsonArray array = new JsonArray();
                gen.listOf(3, () -> json(gen, depth - 1)).forEach(array::add);
                yield array;
            }
            default -> {
                final JsonObject object = new JsonObject();
                final int size = gen.nextInt(4);
                for (int i = 0; i < size; i++) {
                    object.add(gen.oneOf("value", "next", "label", "children", gen.name()), json(gen, depth - 1));
                }
                yield object;
            }
        };
    }

    /**
     * One component of a product, with the code that writes its data into the object.
     *
     * @param template the template of the component
     * @param write    writes the data of the component
     * @param text     a description
     */
    private record Component(@NotNull TypeTemplate template,
                             @NotNull java.util.function.BiConsumer<Gen, JsonObject> write,
                             @NotNull String text) {

        /**
         * Describes the shape, so that a failure names it.
         *
         * @return the description, never {@code null}
         */
        @NotNull
        @Override
        public String toString() {
            return this.text;
        }
    }

    /**
     * Hands out unique field names and at most one remainder for one object.
     */
    private static final class Product {

        private final Gen gen;
        private final int depth;
        private final List<String> names = new ArrayList<>();
        private boolean remainder;

        Product(@NotNull final Gen gen, final int depth) {
            this.gen = gen;
            this.depth = depth;
        }

        @NotNull
        List<Component> components(final int count, final boolean allowNesting) {
            final List<Component> components = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                components.add(component(allowNesting));
            }
            return components;
        }

        @NotNull
        private String name() {
            final String name = "f" + this.names.size() + "_" + this.gen.name();
            this.names.add(name);
            return name;
        }

        @NotNull
        private Component component(final boolean allowNesting) {
            final int choice = this.gen.nextInt(allowNesting ? 6 : 5);
            if (choice == 4 && !this.remainder) {
                this.remainder = true;
                return new Component(DSL.remainder(), (g, object) -> {
                    final int extra = g.nextInt(3);
                    for (int i = 0; i < extra; i++) {
                        object.add("x" + i + "_" + g.name(), json(g, 2));
                    }
                }, "...");
            }
            if (choice == 5) {
                final List<Component> nested = components(2, false);
                return new Component(DSL.and(nested.get(0).template(), nested.get(1).template()),
                        (g, object) -> nested.forEach(c -> c.write().accept(g, object)), "and" + nested);
            }
            final String name = name();
            final Schema type = any(this.gen, this.depth);
            return switch (choice) {
                case 1 -> new Component(DSL.optionalField(name, type.template()), (g, object) -> {
                    if (g.nextBoolean()) {
                        object.add(name, type.data().apply(g));
                    }
                }, "?" + name + ": " + type);
                case 2 -> {
                    final Schema definite = definite(this.gen, this.depth);
                    yield new Component(DSL.optional(DSL.field(name, definite.template())), (g, object) -> {
                        if (g.nextBoolean()) {
                            object.add(name, definite.data().apply(g));
                        }
                    }, "optional<" + name + ": " + definite + ">");
                }
                default -> new Component(DSL.field(name, type.template()),
                        (g, object) -> object.add(name, type.data().apply(g)), name + ": " + type);
            };
        }
    }
}
