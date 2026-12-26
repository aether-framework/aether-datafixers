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
import de.splatgames.aether.datafixers.api.dsl.DSL;
import de.splatgames.aether.datafixers.api.schema.Schema;
import de.splatgames.aether.datafixers.api.type.TypeRegistry;
import de.splatgames.aether.datafixers.api.type.template.TypeTemplate;
import de.splatgames.aether.datafixers.core.type.SimpleTypeRegistry;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * A small model of type templates for property tests.
 *
 * <p>Each node knows the template it stands for, a readable text for failure messages, and the fields that the schema
 * tools are documented to find in it. Tests generate nodes with {@link SchemaGen}, change them in known ways and compare
 * what the tools report with what the model predicts.</p>
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
public final class SchemaModel {

    private SchemaModel() {
        // Holder of the node types
    }

    /**
     * One node of a generated template.
     *
     * @author Erik Pförtner
     * @since 1.0.0
     */
    public sealed interface Node permits Prim, Rec, ListOf, Opt, Sum, Tagged, Named, Recursive {

        /**
         * Returns the template this node stands for.
         *
         * @return a new template, never {@code null}
         */
        @NotNull
        TypeTemplate template();

        /**
         * Returns a readable text of the node for failure messages.
         *
         * @return the text, never {@code null}
         */
        @NotNull
        String text();
    }

    /**
     * A primitive type such as {@code int} or {@code string}.
     *
     * @param kind the identifier of the primitive, as the type describes itself
     * @author Erik Pförtner
     * @since 1.0.0
     */
    public record Prim(@NotNull String kind) implements Node {

        /**
         * The identifiers of all primitives the DSL offers.
         */
        public static final List<String> KINDS =
                List.of("bool", "int", "long", "float", "double", "string", "byte", "short");

        /**
         * {@inheritDoc}
         *
         * @return {@inheritDoc}
         */
        @Override
        @NotNull
        public TypeTemplate template() {
            return switch (this.kind) {
                case "bool" -> DSL.bool();
                case "int" -> DSL.intType();
                case "long" -> DSL.longType();
                case "float" -> DSL.floatType();
                case "double" -> DSL.doubleType();
                case "string" -> DSL.string();
                case "byte" -> DSL.byteType();
                case "short" -> DSL.shortType();
                default -> throw new IllegalStateException("unknown primitive " + this.kind);
            };
        }

        /**
         * {@inheritDoc}
         *
         * @return {@inheritDoc}
         */
        @Override
        @NotNull
        public String text() {
            return this.kind;
        }
    }

    /**
     * One field of a record.
     *
     * @param name     the field name
     * @param optional whether the field is declared with {@code DSL.optionalField}
     * @param type     the type of the field content
     * @author Erik Pförtner
     * @since 1.0.0
     */
    public record Field(@NotNull String name, boolean optional, @NotNull Node type) {

        /**
         * Returns the template of the field.
         *
         * @return a new template, never {@code null}
         */
        @NotNull
        public TypeTemplate template() {
            return this.optional
                    ? DSL.optionalField(this.name, this.type.template())
                    : DSL.field(this.name, this.type.template());
        }

        /**
         * Returns a readable text of the field.
         *
         * @return the text, never {@code null}
         */
        @NotNull
        public String text() {
            return (this.optional ? "?" : "") + this.name + ":" + this.type.text();
        }
    }

    /**
     * A record of at least one field with distinct names, built with {@code DSL.and}.
     *
     * @param fields the fields in declaration order
     * @author Erik Pförtner
     * @since 1.0.0
     */
    public record Rec(@NotNull List<Field> fields) implements Node {

        /**
         * Copies the field list.
         *
         * @param fields the fields in declaration order
         */
        public Rec {
            fields = List.copyOf(fields);
        }

        /**
         * {@inheritDoc}
         *
         * @return {@inheritDoc}
         */
        @Override
        @NotNull
        public TypeTemplate template() {
            if (this.fields.size() == 1) {
                return this.fields.get(0).template();
            }
            return DSL.and(this.fields.stream().map(Field::template).toArray(TypeTemplate[]::new));
        }

        /**
         * {@inheritDoc}
         *
         * @return {@inheritDoc}
         */
        @Override
        @NotNull
        public String text() {
            return this.fields.stream().map(Field::text).collect(Collectors.joining(", ", "{", "}"));
        }
    }

    /**
     * A list of elements.
     *
     * @param element the element type
     * @author Erik Pförtner
     * @since 1.0.0
     */
    public record ListOf(@NotNull Node element) implements Node {

        /**
         * {@inheritDoc}
         *
         * @return {@inheritDoc}
         */
        @Override
        @NotNull
        public TypeTemplate template() {
            return DSL.list(this.element.template());
        }

        /**
         * {@inheritDoc}
         *
         * @return {@inheritDoc}
         */
        @Override
        @NotNull
        public String text() {
            return "list[" + this.element.text() + "]";
        }
    }

    /**
     * An optional value.
     *
     * @param element the type of the value
     * @author Erik Pförtner
     * @since 1.0.0
     */
    public record Opt(@NotNull Node element) implements Node {

        /**
         * {@inheritDoc}
         *
         * @return {@inheritDoc}
         */
        @Override
        @NotNull
        public TypeTemplate template() {
            return DSL.optional(this.element.template());
        }

        /**
         * {@inheritDoc}
         *
         * @return {@inheritDoc}
         */
        @Override
        @NotNull
        public String text() {
            return "optional[" + this.element.text() + "]";
        }
    }

    /**
     * A sum of two alternatives, built with {@code DSL.or}.
     *
     * @param left  the first alternative
     * @param right the second alternative
     * @author Erik Pförtner
     * @since 1.0.0
     */
    public record Sum(@NotNull Node left, @NotNull Node right) implements Node {

        /**
         * {@inheritDoc}
         *
         * @return {@inheritDoc}
         */
        @Override
        @NotNull
        public TypeTemplate template() {
            return DSL.or(this.left.template(), this.right.template());
        }

        /**
         * {@inheritDoc}
         *
         * @return {@inheritDoc}
         */
        @Override
        @NotNull
        public String text() {
            return "(" + this.left.text() + " + " + this.right.text() + ")";
        }
    }

    /**
     * A tagged choice.
     *
     * @param tag     the name of the tag field
     * @param choices the choices by tag value, at least one
     * @author Erik Pförtner
     * @since 1.0.0
     */
    public record Tagged(@NotNull String tag, @NotNull SortedMap<String, Node> choices) implements Node {

        /**
         * Copies the choices.
         *
         * @param tag     the name of the tag field
         * @param choices the choices by tag value
         */
        public Tagged {
            choices = new TreeMap<>(choices);
        }

        /**
         * {@inheritDoc}
         *
         * @return {@inheritDoc}
         */
        @Override
        @NotNull
        public TypeTemplate template() {
            final Map<String, TypeTemplate> templates = new LinkedHashMap<>();
            this.choices.forEach((key, node) -> templates.put(key, node.template()));
            return DSL.taggedChoice(this.tag, templates);
        }

        /**
         * {@inheritDoc}
         *
         * @return {@inheritDoc}
         */
        @Override
        @NotNull
        public String text() {
            return this.choices.entrySet().stream()
                    .map(entry -> entry.getKey() + "->" + entry.getValue().text())
                    .collect(Collectors.joining(", ", "choice " + this.tag + "{", "}"));
        }
    }

    /**
     * An alias, built with {@code DSL.named}.
     *
     * @param name   the alias name
     * @param target the aliased type
     * @author Erik Pförtner
     * @since 1.0.0
     */
    public record Named(@NotNull String name, @NotNull Node target) implements Node {

        /**
         * {@inheritDoc}
         *
         * @return {@inheritDoc}
         */
        @Override
        @NotNull
        public TypeTemplate template() {
            return DSL.named(this.name, this.target.template());
        }

        /**
         * {@inheritDoc}
         *
         * @return {@inheritDoc}
         */
        @Override
        @NotNull
        public String text() {
            return this.name + "=" + this.target.text();
        }
    }

    /**
     * A linked list of values, built with {@code DSL.recursive}: a required field {@code valueField} and an optional
     * field {@code next} that holds the type itself.
     *
     * @param name       the name of the recursive type
     * @param valueField the name of the value field
     * @param value      the type of the value field
     * @author Erik Pförtner
     * @since 1.0.0
     */
    public record Recursive(@NotNull String name, @NotNull String valueField, @NotNull Node value) implements Node {

        /**
         * {@inheritDoc}
         *
         * @return {@inheritDoc}
         */
        @Override
        @NotNull
        public TypeTemplate template() {
            return DSL.recursive(this.name, self -> DSL.and(
                    DSL.field(this.valueField, this.value.template()),
                    DSL.optionalField("next", self)));
        }

        /**
         * {@inheritDoc}
         *
         * @return {@inheritDoc}
         */
        @Override
        @NotNull
        public String text() {
            return "rec " + this.name + "{" + this.valueField + ":" + this.value.text() + ", ?next:^}";
        }
    }

    /**
     * Lists the fields the documentation promises for a node, as {@code FieldInfo.toString()} renders them without
     * the type: {@code [?]name (path: path)}, in declaration order, choices in the order of their tags.
     *
     * @param node the node
     * @return the expected fields, never {@code null}
     */
    @NotNull
    public static List<String> expectedFields(@NotNull final Node node) {
        final List<String> result = new ArrayList<>();
        collect(node, "", result);
        return result;
    }

    private static void collect(@NotNull final Node node, @NotNull final String prefix,
                                @NotNull final List<String> out) {
        if (node instanceof Rec rec) {
            for (final Field field : rec.fields()) {
                final String path = join(prefix, field.name());
                out.add(entry(field.name(), field.optional(), path));
                collect(field.type(), path, out);
            }
        } else if (node instanceof ListOf list) {
            collect(list.element(), prefix, out);
        } else if (node instanceof Opt opt) {
            collect(opt.element(), prefix, out);
        } else if (node instanceof Named named) {
            collect(named.target(), prefix, out);
        } else if (node instanceof Sum sum) {
            collect(sum.left(), prefix, out);
            collect(sum.right(), prefix, out);
        } else if (node instanceof Tagged tagged) {
            out.add(entry(tagged.tag(), false, join(prefix, tagged.tag())));
            tagged.choices().forEach((key, choice) -> collect(choice, prefix + "[" + key + "]", out));
        } else if (node instanceof Recursive recursive) {
            final String valuePath = join(prefix, recursive.valueField());
            out.add(entry(recursive.valueField(), false, valuePath));
            collect(recursive.value(), valuePath, out);
            // The field that leads back into the type is listed, but not entered
            out.add(entry("next", true, join(prefix, "next")));
        }
        // A primitive declares no field
    }

    /**
     * Returns a canonical form of a node: the fields of every record sorted by name, the choices sorted by tag,
     * aliases removed and recursive types given one name. Two nodes whose canonical forms differ declare different
     * data in a way the documentation of {@code TypeIntrospector.hasSameStructure} says matters.
     *
     * @param node the node
     * @return the canonical node, never {@code null}
     */
    @NotNull
    public static Node canonical(@NotNull final Node node) {
        if (node instanceof Rec rec) {
            final List<Field> fields = new ArrayList<>();
            for (final Field field : rec.fields()) {
                fields.add(new Field(field.name(), field.optional(), canonical(field.type())));
            }
            fields.sort(Comparator.comparing(Field::name));
            return new Rec(fields);
        }
        if (node instanceof ListOf list) {
            return new ListOf(canonical(list.element()));
        }
        if (node instanceof Opt opt) {
            return new Opt(canonical(opt.element()));
        }
        if (node instanceof Sum sum) {
            return new Sum(canonical(sum.left()), canonical(sum.right()));
        }
        if (node instanceof Named named) {
            return canonical(named.target());
        }
        if (node instanceof Tagged tagged) {
            final SortedMap<String, Node> choices = new TreeMap<>();
            tagged.choices().forEach((key, choice) -> choices.put(key, canonical(choice)));
            return new Tagged(tagged.tag(), choices);
        }
        if (node instanceof Recursive recursive) {
            return new Recursive("R", recursive.valueField(), canonical(recursive.value()));
        }
        return node;
    }

    /**
     * Returns the node with every alias and recursive type renamed. The data it declares stays the same.
     *
     * @param node the node
     * @return the renamed node, never {@code null}
     */
    @NotNull
    public static Node renamed(@NotNull final Node node) {
        if (node instanceof Rec rec) {
            final List<Field> fields = new ArrayList<>();
            for (final Field field : rec.fields()) {
                fields.add(new Field(field.name(), field.optional(), renamed(field.type())));
            }
            return new Rec(fields);
        }
        if (node instanceof ListOf list) {
            return new ListOf(renamed(list.element()));
        }
        if (node instanceof Opt opt) {
            return new Opt(renamed(opt.element()));
        }
        if (node instanceof Sum sum) {
            return new Sum(renamed(sum.left()), renamed(sum.right()));
        }
        if (node instanceof Named named) {
            return new Named(named.name() + "Renamed", renamed(named.target()));
        }
        if (node instanceof Tagged tagged) {
            final SortedMap<String, Node> choices = new TreeMap<>();
            tagged.choices().forEach((key, choice) -> choices.put(key, renamed(choice)));
            return new Tagged(tagged.tag(), choices);
        }
        if (node instanceof Recursive recursive) {
            return new Recursive(recursive.name() + "Renamed", recursive.valueField(), recursive.value());
        }
        return node;
    }

    @NotNull
    private static String entry(@NotNull final String name, final boolean optional, @NotNull final String path) {
        return (optional ? "?" : "") + name + " (path: " + path + ")";
    }

    @NotNull
    private static String join(@NotNull final String prefix, @NotNull final String name) {
        return prefix.isEmpty() ? name : prefix + "." + name;
    }

    /**
     * Builds a schema that registers each node of the map as the template of its type.
     *
     * @param version the schema version
     * @param types   the nodes by type reference
     * @return a new schema, never {@code null}
     */
    @NotNull
    public static Schema schema(final int version, @NotNull final Map<TypeReference, Node> types) {
        final Map<TypeReference, Node> copy = new LinkedHashMap<>(types);
        return new Schema(version, null) {
            @NotNull
            @Override
            protected TypeRegistry createTypeRegistry() {
                return new SimpleTypeRegistry();
            }

            @Override
            protected void registerTypes() {
                copy.forEach((reference, node) -> registerType(reference, node.template()));
            }
        };
    }

    /**
     * Renders a map of types for failure messages, sorted by type id.
     *
     * @param types the nodes by type reference
     * @return the text, never {@code null}
     */
    @NotNull
    public static String text(@NotNull final Map<TypeReference, Node> types) {
        return types.entrySet().stream()
                .sorted(Map.Entry.comparingByKey(Comparator.comparing(TypeReference::getId)))
                .map(entry -> entry.getKey().getId() + " = " + entry.getValue().text())
                .collect(Collectors.joining("\n"));
    }
}
