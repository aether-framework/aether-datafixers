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

package de.splatgames.aether.datafixers.api.type;

import com.google.common.base.Preconditions;
import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.api.codec.Codec;
import de.splatgames.aether.datafixers.api.codec.Codecs;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.api.internal.ValueText;
import de.splatgames.aether.datafixers.api.result.DataResult;
import de.splatgames.aether.datafixers.api.rewrite.TypeRewriteRule;
import de.splatgames.aether.datafixers.api.util.Either;
import de.splatgames.aether.datafixers.api.util.Pair;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Collections;
import java.util.Map;
import java.util.TreeMap;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Represents a type in the data fixing system.
 *
 * <p>Types define the structure of data and provide codecs for serialization.
 * They are the building blocks of schemas used for data migration, enabling type-safe transformations of persisted data
 * across versions.</p>
 *
 * <h2>Type Categories</h2>
 * <ul>
 *   <li><b>Primitive Types:</b> {@link #BOOL}, {@link #INT}, {@link #LONG}, {@link #FLOAT},
 *       {@link #DOUBLE}, {@link #BYTE}, {@link #SHORT}, {@link #STRING}</li>
 *   <li><b>Collection Types:</b> {@link #list(Type)}, {@link #optional(Type)}</li>
 *   <li><b>Algebraic Types:</b> {@link #product(Type, Type)} (Pair), {@link #sum(Type, Type)} (Either)</li>
 *   <li><b>Field Types:</b> {@link #field(String, Type)}, {@link #optionalField(String, Type)}</li>
 *   <li><b>Special Types:</b> {@link #PASSTHROUGH}, {@link #taggedChoice(String, Map)}, {@link #named(String, Type)}</li>
 * </ul>
 *
 * <h2>Usage Example</h2>
 * <pre>{@code
 * // Define a type for a Person structure
 * Type<Pair<String, Integer>> personType = Type.product(
 *     Type.field("name", Type.STRING),
 *     Type.field("age", Type.INT)
 * );
 *
 * // Read a typed value from dynamic data
 * DataResult<Typed<Pair<String, Integer>>> typed = personType.readTyped(dynamicData);
 *
 * // Write a value to dynamic format
 * DataResult<Dynamic<JsonElement>> encoded = personType.write(Pair.of("Alice", 30), GsonOps.INSTANCE);
 * }</pre>
 *
 * <h2>Integration with DataFixers</h2>
 * <p>Types are used by {@link de.splatgames.aether.datafixers.api.rewrite.TypeRewriteRule}
 * to match and transform data structures during version upgrades.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>Type instances are typically immutable and thread-safe.</p>
 *
 * @param <A> the Java type this Type represents
 * @author Erik Pförtner
 * @see Typed
 * @see TypeReference
 * @see Codec
 * @since 0.1.0
 */
public interface Type<A> {

    /**
     * Primitive type representing Java {@code boolean} values.
     *
     * <p>Serializes as a JSON boolean ({@code true}/{@code false}) or the
     * equivalent representation in other formats.</p>
     *
     * @see Codecs#BOOL
     */
    Type<Boolean> BOOL = primitive("bool", Codecs.BOOL);
    /**
     * Primitive type representing Java {@code int} values (32-bit signed integer).
     *
     * <p>Serializes as a JSON number or the equivalent representation in other
     * formats. Values outside the 32-bit range will cause a decode error.</p>
     *
     * @see Codecs#INT
     */
    Type<Integer> INT = primitive("int", Codecs.INT);
    /**
     * Primitive type representing Java {@code long} values (64-bit signed integer).
     *
     * <p>Serializes as a JSON number or the equivalent representation in other
     * formats. Values outside the 64-bit range will cause a decode error. Note that precision may be lost for very large
     * values in formats that use IEEE 754 floating-point numbers.</p>
     *
     * @see Codecs#LONG
     */
    Type<Long> LONG = primitive("long", Codecs.LONG);
    /**
     * Primitive type representing Java {@code float} values (32-bit IEEE 754 floating-point).
     *
     * <p>Serializes as a JSON number or the equivalent representation in other
     * formats.</p>
     *
     * @see Codecs#FLOAT
     */
    Type<Float> FLOAT = primitive("float", Codecs.FLOAT);
    /**
     * Primitive type representing Java {@code double} values (64-bit IEEE 754 floating-point).
     *
     * <p>Serializes as a JSON number or the equivalent representation in other
     * formats.</p>
     *
     * @see Codecs#DOUBLE
     */
    Type<Double> DOUBLE = primitive("double", Codecs.DOUBLE);
    /**
     * Primitive type representing Java {@code byte} values (8-bit signed integer).
     *
     * <p>Serializes as a JSON number or the equivalent representation in other
     * formats. Values outside the 8-bit range ({@code -128} to {@code 127}) will cause a decode error.</p>
     *
     * @see Codecs#BYTE
     */
    Type<Byte> BYTE = primitive("byte", Codecs.BYTE);
    /**
     * Primitive type representing Java {@code short} values (16-bit signed integer).
     *
     * <p>Serializes as a JSON number or the equivalent representation in other
     * formats. Values outside the 16-bit range ({@code -32768} to {@code 32767}) will cause a decode error.</p>
     *
     * @see Codecs#SHORT
     */
    Type<Short> SHORT = primitive("short", Codecs.SHORT);

    /**
     * Primitive type representing Java {@link String} values.
     *
     * <p>Serializes as a JSON string or the equivalent representation in other
     * formats.</p>
     *
     * @see Codecs#STRING
     */
    Type<String> STRING = primitive("string", Codecs.STRING);
    /**
     * Special type that preserves any value as-is without interpreting its structure.
     *
     * <p>The passthrough type wraps incoming data in a {@link Dynamic} and passes it
     * through unchanged. This is useful for data that should be preserved during migration without being parsed or
     * validated, such as opaque blobs, unknown extensions, or forward-compatible fields.</p>
     *
     * <p>As a component of a {@link #product(Type, Type)}, the passthrough type reads the whole object, declared fields
     * included. When the product is written, the declared fields win over their copies in the passthrough value.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * // Use PASSTHROUGH for fields whose structure is unknown or irrelevant
     * Type<Pair<String, Dynamic<?>>> entityType = Type.product(
     *     Type.field("name", Type.STRING),
     *     Type.field("metadata", Type.PASSTHROUGH)
     * );
     *
     * // The metadata field will be preserved as-is during migrations
     * }</pre>
     */
    Type<Dynamic<?>> PASSTHROUGH = new Type<>() {
        /**
         * {@inheritDoc}
         *
         * @return {@inheritDoc}
         */
        @NotNull
        @Override
        public TypeReference reference() {
            return new TypeReference("passthrough");
        }

        /**
         * {@inheritDoc}
         *
         * @return {@inheritDoc}
         */
        @NotNull
        @Override
        public Codec<Dynamic<?>> codec() {
            return new Codec<>() {
                /**
                 * {@inheritDoc}
                 *
                 * @param input {@inheritDoc}
                 * @param ops {@inheritDoc}
                 * @param prefix {@inheritDoc}
                 * @return {@inheritDoc}
                 */
                @NotNull
                @Override
                public <T> DataResult<T> encode(@NotNull final Dynamic<?> input,
                                                @NotNull final DynamicOps<T> ops,
                                                @NotNull final T prefix) {
                    Preconditions.checkNotNull(input, "input must not be null");
                    Preconditions.checkNotNull(ops, "ops must not be null");
                    Preconditions.checkNotNull(prefix, "prefix must not be null");
                    return Type.mergeBelow(ops, input.convert(ops).value(), prefix);
                }

                /**
                 * {@inheritDoc}
                 *
                 * @param ops {@inheritDoc}
                 * @param input {@inheritDoc}
                 * @return {@inheritDoc}
                 */
                @NotNull
                @Override
                public <T> DataResult<Pair<Dynamic<?>, T>> decode(@NotNull final DynamicOps<T> ops,
                                                                  @NotNull final T input) {
                    Preconditions.checkNotNull(ops, "ops must not be null");
                    Preconditions.checkNotNull(input, "input must not be null");
                    return DataResult.success(Pair.of(new Dynamic<>(ops, input), input));
                }
            };
        }

        /**
         * {@inheritDoc}
         *
         * @return {@inheritDoc}
         */
        @NotNull
        @Override
        public String describe() {
            return "...";
        }
    };

    /**
     * Creates a primitive type from a name and codec.
     *
     * <p>Primitive types are the building blocks for more complex types. They
     * represent simple, atomic values like integers, strings, or booleans. The name becomes the type's reference
     * ID.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * // Create a custom UUID type
     * Codec<UUID> uuidCodec = Codecs.STRING.xmap(
     *     UUID::fromString,
     *     UUID::toString
     * );
     * Type<UUID> uuidType = Type.primitive("uuid", uuidCodec);
     *
     * // Use the type
     * UUID id = UUID.randomUUID();
     * DataResult<Dynamic<JsonElement>> encoded = uuidType.write(id, GsonOps.INSTANCE);
     * }</pre>
     *
     * @param name  the type name (becomes the reference ID), must not be {@code null}
     * @param codec the codec for serialization, must not be {@code null}
     * @param <A>   the Java type this type represents
     * @return a new primitive type, never {@code null}
     * @throws NullPointerException if {@code name} or {@code codec} is {@code null}
     */
    @NotNull
    static <A> Type<A> primitive(@NotNull final String name,
                                 @NotNull final Codec<A> codec) {
        Preconditions.checkNotNull(name, "name must not be null");
        Preconditions.checkNotNull(codec, "codec must not be null");
        return new Type<>() {
            private final TypeReference ref = new TypeReference(name);

            /**
             * {@inheritDoc}
             *
             * @return {@inheritDoc}
             */
            @NotNull
            @Override
            public TypeReference reference() {
                return this.ref;
            }

            /**
             * {@inheritDoc}
             *
             * @return {@inheritDoc}
             */
            @NotNull
            @Override
            public Codec<A> codec() {
                return codec;
            }

            /**
             * {@inheritDoc}
             *
             * @return {@inheritDoc}
             */
            @NotNull
            @Override
            public String describe() {
                return name;
            }
        };
    }

    /**
     * Creates a list type containing elements of the specified type.
     *
     * <p>List types represent ordered, repeatable collections of elements.
     * They serialize as arrays in JSON or list tags in NBT.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * // Create a list of integers
     * Type<List<Integer>> intListType = Type.list(Type.INT);
     *
     * // Read from JSON: [1, 2, 3]
     * DataResult<List<Integer>> result = intListType.read(dynamic);
     *
     * // Create nested lists
     * Type<List<List<String>>> nestedType = Type.list(Type.list(Type.STRING));
     * }</pre>
     *
     * @param elementType the type of elements in the list, must not be {@code null}
     * @param <A>         the Java type of list elements
     * @return a new list type, never {@code null}
     * @throws NullPointerException if {@code elementType} is {@code null}
     */
    @NotNull
    static <A> Type<List<A>> list(@NotNull final Type<A> elementType) {
        Preconditions.checkNotNull(elementType, "elementType must not be null");
        return new Type<>() {
            private final TypeReference ref = new TypeReference("list[" + elementType.reference().getId() + "]");

            /**
             * {@inheritDoc}
             *
             * @return {@inheritDoc}
             */
            @NotNull
            @Override
            public TypeReference reference() {
                return this.ref;
            }

            /**
             * {@inheritDoc}
             *
             * @return {@inheritDoc}
             */
            @NotNull
            @Override
            public Codec<List<A>> codec() {
                return Codecs.list(elementType.codec());
            }

            /**
             * {@inheritDoc}
             *
             * @return {@inheritDoc}
             */
            @NotNull
            @Override
            public String describe() {
                return "List<" + elementType.describe() + ">";
            }

            /**
             * {@inheritDoc}
             *
             * @return {@inheritDoc}
             */
            @NotNull
            @Override
            public List<Type<?>> children() {
                return List.of(elementType);
            }
        };
    }

    /**
     * Creates an optional type that may or may not contain a value.
     *
     * <p>Optional types represent nullable or absent values. When reading, a missing
     * value results in {@link Optional#empty()}. When writing, empty optionals are typically omitted from the
     * output.</p>
     *
     * <p>Only a missing value is empty. A value that is there has to fit the element type; if it does not, reading
     * fails with the element's error, as for {@link #optionalField(String, Type)}, so that reading and writing data
     * never drops a value of the wrong type. What counts as missing depends on the element type:</p>
     * <ul>
     *   <li>An element that declares only fields of an object (fields, optional fields, tagged choices, and products,
     *       named and optional types of them) is a part of that object. It is missing while the object is null or
     *       contains none of the fields the element declares. Inside a {@link #product(Type, Type)}, an optional field
     *       group is therefore empty while none of its fields is there, and an error while only some are.</li>
     *   <li>Any other element is missing only while the value is null ({@link DynamicOps#empty()}).</li>
     * </ul>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * // Create an optional string type
     * Type<Optional<String>> optStringType = Type.optional(Type.STRING);
     *
     * // Reading present value: "hello" -> Optional.of("hello")
     * // Reading absent value: null -> Optional.empty()
     * // Reading a value of the wrong type: 42 -> error
     *
     * // An optional part of an object
     * Type<Pair<Integer, Optional<Integer>>> point = Type.product(
     *     Type.field("x", Type.INT),
     *     Type.optional(Type.field("y", Type.INT)));
     * // {"x": 1}          -> (1, Optional.empty())
     * // {"x": 1, "y": 2}  -> (1, Optional.of(2))
     * // {"x": 1, "y": ""} -> error
     * }</pre>
     *
     * @param elementType the type of the optional element, must not be {@code null}
     * @param <A>         the Java type of the optional element
     * @return a new optional type, never {@code null}
     * @throws NullPointerException if {@code elementType} is {@code null}
     */
    @NotNull
    static <A> Type<Optional<A>> optional(@NotNull final Type<A> elementType) {
        Preconditions.checkNotNull(elementType, "elementType must not be null");
        return new OptionalType<>(elementType);
    }

    /**
     * Creates a product type (pair) combining two types.
     *
     * <p>Product types represent "AND" combinations - values that contain both
     * a first component and a second component. They are the algebraic dual of sum types and correspond to tuples or
     * pairs in most languages.</p>
     *
     * <p>Both components read from and write to the same object, so they have to be field types, products of field
     * types, or other types that work on objects. Writing two values that do not share an object, such as two
     * primitives, is an error.</p>
     *
     * <p>Undeclared fields are dropped when the value is written, unless the product contains {@link #PASSTHROUGH}. That
     * component holds the whole object. A value that was changed through a declared field wins over its old copy there,
     * and an {@link #optionalField(String, Type)} that was set to {@link Optional#empty()} is removed. This also holds if
     * {@link #PASSTHROUGH} stands inside {@link #named(String, Type)} or {@link #optional(Type)}.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * // Create a pair of name and age
     * Type<Pair<String, Integer>> personType = Type.product(
     *     Type.field("name", Type.STRING),
     *     Type.field("age", Type.INT)
     * );
     *
     * // Read from JSON: {"name": "Alice", "age": 30}
     * Pair<String, Integer> person = personType.read(dynamic).result().orElseThrow();
     * String name = person.first();   // "Alice"
     * Integer age = person.second();  // 30
     *
     * // Nested products for multiple fields
     * Type<Pair<String, Pair<Integer, Boolean>>> triple = Type.product(
     *     Type.field("name", Type.STRING),
     *     Type.product(Type.field("age", Type.INT), Type.field("admin", Type.BOOL))
     * );
     * }</pre>
     *
     * @param first  the type of the first component, must not be {@code null}
     * @param second the type of the second component, must not be {@code null}
     * @param <A>    the Java type of the first component
     * @param <B>    the Java type of the second component
     * @return a new product type, never {@code null}
     * @throws NullPointerException if {@code first} or {@code second} is {@code null}
     */
    @NotNull
    static <A, B> Type<Pair<A, B>> product(@NotNull final Type<A> first,
                                           @NotNull final Type<B> second) {
        Preconditions.checkNotNull(first, "first must not be null");
        Preconditions.checkNotNull(second, "second must not be null");
        return new ProductType<>(first, second);
    }

    /**
     * Creates a sum type (either) representing one of two alternatives.
     *
     * <p>Sum types represent "OR" combinations - values that are either of the
     * left type or the right type, but not both. They are the algebraic dual of product types and correspond to tagged
     * unions or discriminated unions.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * // Create an either of string or integer
     * Type<Either<String, Integer>> stringOrInt = Type.sum(Type.STRING, Type.INT);
     *
     * // Parse could result in either type
     * Either<String, Integer> value = stringOrInt.read(dynamic).result().orElseThrow();
     *
     * String text = value.fold(
     *     str -> "Got string: " + str,
     *     num -> "Got number: " + num
     * );
     *
     * // Check which side
     * if (value.isLeft()) {
     *     String s = value.left().orElseThrow();
     * }
     * }</pre>
     *
     * @param left  the type of the left alternative, must not be {@code null}
     * @param right the type of the right alternative, must not be {@code null}
     * @param <A>   the Java type of the left alternative
     * @param <B>   the Java type of the right alternative
     * @return a new sum type, never {@code null}
     * @throws NullPointerException if {@code left} or {@code right} is {@code null}
     */
    @NotNull
    static <A, B> Type<Either<A, B>> sum(@NotNull final Type<A> left,
                                         @NotNull final Type<B> right) {
        Preconditions.checkNotNull(left, "left must not be null");
        Preconditions.checkNotNull(right, "right must not be null");
        return new Type<>() {
            private final TypeReference ref = new TypeReference(
                    "(" + left.reference().getId() + " + " + right.reference().getId() + ")"
            );

            /**
             * {@inheritDoc}
             *
             * @return {@inheritDoc}
             */
            @NotNull
            @Override
            public TypeReference reference() {
                return this.ref;
            }

            /**
             * {@inheritDoc}
             *
             * @return {@inheritDoc}
             */
            @NotNull
            @Override
            public Codec<Either<A, B>> codec() {
                return Codecs.either(left.codec(), right.codec());
            }

            /**
             * {@inheritDoc}
             *
             * @return {@inheritDoc}
             */
            @NotNull
            @Override
            public String describe() {
                return "(" + left.describe() + " + " + right.describe() + ")";
            }

            /**
             * {@inheritDoc}
             *
             * @return {@inheritDoc}
             */
            @NotNull
            @Override
            public List<Type<?>> children() {
                return List.of(left, right);
            }
        };
    }

    /**
     * Creates a required field type that reads/writes a named field from a map structure.
     *
     * <p>Field types wrap another type to read from a specific field in a map/object.
     * The field must be present when reading; otherwise, parsing fails. Use {@link #optionalField(String, Type)} for
     * optional fields.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * // Create a field type for "name" field
     * Type<String> nameField = Type.field("name", Type.STRING);
     *
     * // Read from JSON: {"name": "Alice"}
     * String name = nameField.read(dynamic).result().orElseThrow();  // "Alice"
     *
     * // Combine fields using products
     * Type<Pair<String, Integer>> personFields = Type.product(
     *     Type.field("name", Type.STRING),
     *     Type.field("age", Type.INT)
     * );
     * }</pre>
     *
     * @param name      the field name in the map/object, must not be {@code null}
     * @param fieldType the type of the field's value, must not be {@code null}
     * @param <A>       the Java type of the field's value
     * @return a new field type, never {@code null}
     * @throws NullPointerException if {@code name} or {@code fieldType} is {@code null}
     */
    @NotNull
    static <A> Type<A> field(@NotNull final String name,
                             @NotNull final Type<A> fieldType) {
        Preconditions.checkNotNull(name, "name must not be null");
        Preconditions.checkNotNull(fieldType, "fieldType must not be null");
        return new FieldType<>(name, fieldType, false);
    }

    /**
     * Creates an optional field type that may or may not be present in a map structure.
     *
     * <p>Optional field types wrap another type to read from a specific field that
     * may be absent. When the field is missing, the result is {@link Optional#empty()}. This is ideal for fields that
     * were added in later versions or have defaults.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * // Create an optional field for "nickname"
     * Type<Optional<String>> nicknameField = Type.optionalField("nickname", Type.STRING);
     *
     * // Read from JSON: {"name": "Alice"}
     * Optional<String> nickname = nicknameField.read(dynamic).result().orElseThrow();
     * // nickname is Optional.empty() since field is missing
     *
     * // Read from JSON: {"name": "Alice", "nickname": "Ali"}
     * // nickname is Optional.of("Ali")
     *
     * // Useful for schema evolution
     * Type<Optional<Integer>> versionField = Type.optionalField("version", Type.INT);
     * }</pre>
     *
     * @param name      the field name in the map/object, must not be {@code null}
     * @param fieldType the type of the field's value when present, must not be {@code null}
     * @param <A>       the Java type of the field's value
     * @return a new optional field type, never {@code null}
     * @throws NullPointerException if {@code name} or {@code fieldType} is {@code null}
     */
    @NotNull
    static <A> Type<Optional<A>> optionalField(@NotNull final String name,
                                               @NotNull final Type<A> fieldType) {
        Preconditions.checkNotNull(name, "name must not be null");
        Preconditions.checkNotNull(fieldType, "fieldType must not be null");
        return new OptionalFieldType<>(name, fieldType);
    }

    /**
     * Creates a named alias for another type, useful for recursive definitions.
     *
     * <p>Named types give an alias to another type, primarily for enabling recursive
     * type definitions where a type needs to reference itself. The name becomes the type's reference ID while
     * delegating to the target type's codec.</p>
     *
     * <p>A named type has the {@linkplain #children() children} of its target. The target itself is no child, because it
     * describes the same value. So a traversal visits the value once, under the name of the alias.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * // Define a recursive tree type
     * // The "TreeNode" name allows self-reference in the codec
     * Type<TreeNode> treeType = Type.named("TreeNode", nodeType);
     *
     * // Named types also improve describe() output
     * Type<Person> personType = Type.named("Person", complexPersonType);
     * System.out.println(personType.describe());  // "Person=..."
     * }</pre>
     *
     * @param name       the name for this type (becomes the reference ID), must not be {@code null}
     * @param targetType the type to delegate to, must not be {@code null}
     * @param <A>        the Java type
     * @return a new named type, never {@code null}
     * @throws NullPointerException if {@code name} or {@code targetType} is {@code null}
     */
    @NotNull
    static <A> Type<A> named(@NotNull final String name,
                             @NotNull final Type<A> targetType) {
        Preconditions.checkNotNull(name, "name must not be null");
        Preconditions.checkNotNull(targetType, "targetType must not be null");
        return new Type<>() {
            private final TypeReference ref = new TypeReference(name);

            /**
             * {@inheritDoc}
             *
             * @return {@inheritDoc}
             */
            @NotNull
            @Override
            public TypeReference reference() {
                return this.ref;
            }

            /**
             * {@inheritDoc}
             *
             * @return {@inheritDoc}
             */
            @NotNull
            @Override
            public Codec<A> codec() {
                return targetType.codec();
            }

            /**
             * {@inheritDoc}
             *
             * @return {@inheritDoc}
             */
            @NotNull
            @Override
            public String describe() {
                return name + "=" + targetType.describe();
            }

            /**
             * {@inheritDoc}
             *
             * <p>An alias declares nothing itself, so this is the declared type of the target.</p>
             *
             * @return {@inheritDoc}
             */
            @NotNull
            @Override
            public Type<?> declaredType() {
                return targetType.declaredType();
            }

            /**
             * {@inheritDoc}
             *
             * @return {@inheritDoc}
             */
            @NotNull
            @Override
            public List<Type<?>> children() {
                // The alias and its target hold the same value, so the target itself is no child
                return targetType.children();
            }
        };
    }

    /**
     * Creates a tagged choice type (discriminated union) with the specified tag field.
     *
     * <p>Tagged choice types represent polymorphic data where a discriminator field
     * determines the structure of the remaining data. This is the primary way to model inheritance, variants, or
     * "oneOf" patterns in serialized data.</p>
     *
     * <p>When reading, the codec first extracts the tag field value, looks up the
     * corresponding type from the choices map, and returns the tag together with the whole object, tag field included. An
     * unknown tag is an error. The content is not checked against the type of the choice: a field with a wrong type is
     * passed on as it is.</p>
     *
     * <p>When writing, the first element of the pair decides about the variant: it replaces the tag that the data may
     * contain. All other fields are written unchanged.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * // Define entity types with different structures
     * Type<Pair<String, Dynamic<?>>> entityType = Type.taggedChoice("type",
     *     Map.of(
     *         "player", Type.product(
     *             Type.field("name", Type.STRING),
     *             Type.field("level", Type.INT)
     *         ),
     *         "monster", Type.product(
     *             Type.field("species", Type.STRING),
     *             Type.field("hostile", Type.BOOL)
     *         ),
     *         "item", Type.field("itemId", Type.STRING)
     *     )
     * );
     *
     * // Reading JSON: {"type": "player", "name": "Alice", "level": 42}
     * DataResult<Pair<String, Dynamic<?>>> result = entityType.read(dynamic);
     * result.ifSuccess(pair -> {
     *     String tag = pair.first();        // "player"
     *     Dynamic<?> data = pair.second();  // Contains full object including type
     * });
     *
     * // Useful for version migration where entity types changed
     * TypeRewriteRule rule = Rules.transformField(
     *     GsonOps.INSTANCE,
     *     "name",
     *     name -> name.createString(name.asString().orElse("").toUpperCase())
     * );
     * }</pre>
     *
     * <h4>Common Use Cases</h4>
     * <ul>
     *   <li>Entity types (player, monster, NPC) with different fields</li>
     *   <li>Block or item variants with type-specific properties</li>
     *   <li>Event types with different payloads</li>
     *   <li>Polymorphic configuration entries</li>
     * </ul>
     *
     * @param tagField the name of the discriminator field (e.g., "type", "kind"), must not be {@code null}
     * @param choices  a map from tag values to their corresponding types, must not be {@code null} or empty
     * @return a new tagged choice type that decodes based on the tag field, never {@code null}
     * @throws NullPointerException if {@code tagField} or {@code choices} is {@code null}
     * @see TaggedChoiceType
     */
    @NotNull
    static Type<Pair<String, Dynamic<?>>> taggedChoice(@NotNull final String tagField,
                                                       @NotNull final Map<String, Type<?>> choices) {
        Preconditions.checkNotNull(tagField, "tagField must not be null");
        Preconditions.checkNotNull(choices, "choices must not be null");
        return new TaggedChoiceType(tagField, choices);
    }

    /**
     * Puts the fields of an object below the fields that a prefix already contains.
     *
     * <p>Fields of the prefix win. A value or prefix that is {@link DynamicOps#empty()} adds nothing. If one of the two
     * is not an object, there is nothing to merge and the value is returned as it is.</p>
     *
     * @param ops    the dynamic operations of both values, must not be {@code null}
     * @param value  the value to write, must not be {@code null}
     * @param prefix the prefix that was written before, must not be {@code null}
     * @param <T>    the underlying data format type
     * @return a {@link DataResult} containing the merged object or an error, never {@code null}
     */
    @NotNull
    private static <T> DataResult<T> mergeBelow(@NotNull final DynamicOps<T> ops,
                                                @NotNull final T value,
                                                @NotNull final T prefix) {
        if (ops.isMap(value) && ops.isMap(prefix)) {
            return ops.mergeToMap(value, prefix);
        }
        return DataResult.success(value.equals(ops.empty()) ? prefix : value);
    }

    /**
     * Returns the type reference that uniquely identifies this type.
     *
     * <p>The type reference serves as the type's identity in the data fixing system.
     * Two types with equal references are considered the same type for matching purposes in
     * {@link de.splatgames.aether.datafixers.api.rewrite.TypeRewriteRule}.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Type<String> stringType = Type.STRING;
     * TypeReference ref = stringType.reference();
     * System.out.println(ref.getId());  // "string"
     *
     * // Use for type matching
     * if (someType.reference().equals(playerType.reference())) {
     *     // This is a player type
     * }
     * }</pre>
     *
     * @return the type reference identifier, never {@code null}
     */
    @NotNull
    TypeReference reference();

    /**
     * Returns the codec used for serializing and deserializing values of this type.
     *
     * <p>The codec handles conversion between Java objects of type {@code A} and
     * their serialized representations. It is used by {@link #read(Dynamic)} and {@link #write(Object, DynamicOps)} for
     * data transformation.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Type<String> stringType = Type.STRING;
     * Codec<String> codec = stringType.codec();
     *
     * // Encode a value
     * DataResult<JsonElement> encoded = codec.encodeStart(GsonOps.INSTANCE, "hello");
     *
     * // Decode a value
     * DataResult<Pair<String, JsonElement>> decoded = codec.decode(GsonOps.INSTANCE, jsonElement);
     * }</pre>
     *
     * @return the codec for this type, never {@code null}
     */
    @NotNull
    Codec<A> codec();

    /**
     * Returns a human-readable description of this type for debugging and logging.
     *
     * <p>The description provides a textual representation of the type structure,
     * useful for error messages, logs, and debugging. By default, it returns the type reference ID, but complex types
     * override this to show their structure.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Type<String> stringType = Type.STRING;
     * System.out.println(stringType.describe());  // "string"
     *
     * Type<List<Integer>> listType = Type.list(Type.INT);
     * System.out.println(listType.describe());  // "List<int>"
     *
     * Type<Pair<String, Integer>> pairType = Type.product(Type.STRING, Type.INT);
     * System.out.println(pairType.describe());  // "(string × int)"
     * }</pre>
     *
     * @return a human-readable description of this type, never {@code null}
     */
    @NotNull
    default String describe() {
        return reference().getId();
    }

    /**
     * Returns the child types that this type contains.
     *
     * <p>Child types are used by traversal combinators to recursively transform
     * nested data structures. Primitive types have no children (return an empty list), while composite types return
     * their component types.</p>
     *
     * <h4>Child Types by Type Category</h4>
     * <ul>
     *   <li><b>Primitive Types</b> ({@code BOOL}, {@code INT}, etc.): No children</li>
     *   <li><b>List Types</b>: Single child (element type)</li>
     *   <li><b>Optional Types</b>: Single child (element type)</li>
     *   <li><b>Product Types</b>: Two children (first and second)</li>
     *   <li><b>Sum Types</b>: Two children (left and right)</li>
     *   <li><b>Field Types</b>: Single child (field type)</li>
     *   <li><b>Named Types</b>: The children of the target type: the alias and its target hold the same value</li>
     *   <li><b>Tagged Choice Types</b>: All choice variant types</li>
     * </ul>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * // Primitive - no children
     * Type<String> stringType = Type.STRING;
     * List<Type<?>> empty = stringType.children();  // []
     *
     * // List - one child
     * Type<List<Integer>> listType = Type.list(Type.INT);
     * List<Type<?>> listChildren = listType.children();  // [INT]
     *
     * // Product - two children
     * Type<Pair<String, Integer>> pairType = Type.product(Type.STRING, Type.INT);
     * List<Type<?>> pairChildren = pairType.children();  // [STRING, INT]
     * }</pre>
     *
     * @return an unmodifiable list of child types, empty for primitives, never {@code null}
     * @see de.splatgames.aether.datafixers.api.rewrite.Rules#all(TypeRewriteRule)
     * @see de.splatgames.aether.datafixers.api.rewrite.Rules#everywhere(TypeRewriteRule)
     */
    @NotNull
    default List<Type<?>> children() {
        return List.of();
    }

    /**
     * Returns the type that declares the structure of this type.
     *
     * <p>Most types declare their structure themselves and return {@code this}. A type that only gives another type
     * a different {@link TypeReference}, such as an alias created by {@link #named(String, Type)} or a type registered
     * with {@link de.splatgames.aether.datafixers.api.schema.Schema}, returns the declared type of that other type.
     * Tools that inspect the fields of a type start from the declared type, because {@link #children()} describes only
     * what the traversal combinators visit.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Type<?> registered = schema.require(new TypeReference("player"));
     * registered.reference().getId();  // "player"
     * registered.declaredType();       // the type built from the template, with its fields
     * }</pre>
     *
     * @return the type that declares the structure, {@code this} by default, never {@code null}
     * @since 1.0.0
     */
    @NotNull
    default Type<?> declaredType() {
        return this;
    }

    /**
     * Reads (deserializes) a value of this type from a dynamic representation.
     *
     * <p>This method uses the type's codec to parse the dynamic value into a
     * typed Java object. If parsing fails (e.g., missing fields, wrong format), an error result is returned.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * // Given JSON: {"name": "Alice", "age": 30}
     * Dynamic<JsonElement> dynamic = new Dynamic<>(GsonOps.INSTANCE, jsonElement);
     *
     * Type<Person> personType = ...;
     * DataResult<Person> result = personType.read(dynamic);
     *
     * result.ifSuccess(person -> {
     *     System.out.println(person.name());  // "Alice"
     * });
     *
     * result.ifError(error -> {
     *     System.err.println("Parse failed: " + error);
     * });
     * }</pre>
     *
     * @param dynamic the dynamic value to read from, must not be {@code null}
     * @param <T>     the underlying data format type (e.g., JsonElement)
     * @return a {@link DataResult} containing the parsed value or an error, never {@code null}
     * @throws NullPointerException if {@code dynamic} is {@code null}
     */
    @NotNull
    default <T> DataResult<A> read(@NotNull final Dynamic<T> dynamic) {
        Preconditions.checkNotNull(dynamic, "dynamic must not be null");
        return codec().parse(dynamic.ops(), dynamic.value());
    }

    /**
     * Writes (serializes) a value of this type to a dynamic representation.
     *
     * <p>This method uses the type's codec to encode the Java object into the
     * target format specified by the {@link DynamicOps}. The result is wrapped in a {@link Dynamic} for convenient
     * manipulation.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Person person = new Person("Alice", 30);
     * Type<Person> personType = ...;
     *
     * // Write to JSON format
     * DataResult<Dynamic<JsonElement>> result = personType.write(person, GsonOps.INSTANCE);
     *
     * result.ifSuccess(dynamic -> {
     *     JsonElement json = dynamic.value();
     *     System.out.println(json);  // {"name":"Alice","age":30}
     * });
     *
     * // Write to NBT format
     * DataResult<Dynamic<Tag>> nbtResult = personType.write(person, NbtOps.INSTANCE);
     * }</pre>
     *
     * <h4>Shared Values</h4>
     * <p>The result may hold parts of the value instead of copies: a type that keeps data as it was read, such as the
     * remainder of a product or {@link #PASSTHROUGH}, writes the same tree that it read. Read and written trees are
     * not meant to be changed. To change a result in place, copy it first with
     * {@link DynamicOps#convertTo(DynamicOps, Object)} of its own ops.</p>
     *
     * @param value the value to serialize, must not be {@code null}
     * @param ops   the dynamic operations for the target format, must not be {@code null}
     * @param <T>   the underlying data format type (e.g., JsonElement, Tag)
     * @return a {@link DataResult} containing the encoded dynamic or an error, never {@code null}
     * @throws NullPointerException if {@code value} or {@code ops} is {@code null}
     */
    @NotNull
    default <T> DataResult<Dynamic<T>> write(@NotNull final A value,
                                             @NotNull final DynamicOps<T> ops) {
        Preconditions.checkNotNull(value, "value must not be null");
        Preconditions.checkNotNull(ops, "ops must not be null");
        return codec().encodeStart(ops, value).map(t -> new Dynamic<>(ops, t));
    }

    /**
     * Reads a value from dynamic data and wraps it as a {@link Typed} value.
     *
     * <p>This method combines parsing with type tagging, producing a {@link Typed}
     * that carries both the value and its type information. This is the primary entry point for reading data into the
     * type-safe data fixing system.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * // Parse JSON into a typed player
     * Dynamic<JsonElement> dynamic = new Dynamic<>(GsonOps.INSTANCE, jsonElement);
     * Type<Player> playerType = ...;
     *
     * DataResult<Typed<Player>> result = playerType.readTyped(dynamic);
     *
     * result.ifSuccess(typed -> {
     *     Player player = typed.value();
     *     Type<Player> type = typed.type();
     *
     *     // The typed value can be used with TypeRewriteRules
     *     Typed<?> migrated = migrationRule.apply(typed);
     * });
     * }</pre>
     *
     * @param dynamic the dynamic value to read from, must not be {@code null}
     * @param <T>     the underlying data format type (e.g., JsonElement)
     * @return a {@link DataResult} containing the typed value or an error, never {@code null}
     * @throws NullPointerException if {@code dynamic} is {@code null}
     * @see Typed
     */
    @NotNull
    default <T> DataResult<Typed<A>> readTyped(@NotNull final Dynamic<T> dynamic) {
        Preconditions.checkNotNull(dynamic, "dynamic must not be null");
        return read(dynamic).map(value -> new Typed<>(this, value));
    }

    /**
     * A type that extracts a named field from a map/object structure.
     *
     * <p>{@code FieldType} wraps another type and configures it to read from or
     * write to a specific field in a map-like structure. This enables building complex record types by combining
     * multiple field types using products.</p>
     *
     * <h2>Purpose</h2>
     * <p>Field types bridge between positional type composition (products) and
     * named fields in serialized data. They translate field access operations into the appropriate map get/put
     * operations.</p>
     *
     * <h2>Usage Example</h2>
     * <pre>{@code
     * // Type.field returns a field type
     * Type.FieldType<String> nameField = (Type.FieldType<String>) Type.field("name", Type.STRING);
     *
     * // Access field metadata
     * String fieldName = nameField.name();           // "name"
     * Type<String> innerType = nameField.fieldType(); // Type.STRING
     * boolean isOpt = nameField.isOptional();        // false
     *
     * // Read from JSON: {"name": "Alice", "age": 30}
     * DataResult<String> name = nameField.read(dynamic);  // "Alice"
     *
     * // The metadata is only needed for introspection
     * Type<String> nameType = Type.field("name", Type.STRING);
     * Type<Optional<String>> nickType = Type.optionalField("nickname", Type.STRING);
     * }</pre>
     *
     * <h2>Thread Safety</h2>
     * <p>This class is immutable and thread-safe.</p>
     *
     * @param <A> the Java type of the field's value
     * @see Type#field(String, Type)
     * @see Type#optionalField(String, Type)
     */
    final class FieldType<A> implements Type<A> {
        /**
         * The field name used to extract data from map/object structures.
         */
        private final String name;

        /**
         * The underlying type of the field's value.
         */
        private final Type<A> fieldType;

        /**
         * Whether this field is optional ({@code true}) or required ({@code false}).
         */
        private final boolean optional;

        /**
         * The computed type reference identifier for this field type.
         */
        private final TypeReference ref;

        /**
         * Creates a new field type with the specified configuration.
         *
         * <h4>Example</h4>
         * <pre>{@code
         * // Required field
         * FieldType<Integer> ageField = new FieldType<>("age", Type.INT, false);
         *
         * // Optional field
         * FieldType<String> bioField = new FieldType<>("bio", Type.STRING, true);
         * }</pre>
         *
         * @param name      the field name in the map/object, must not be {@code null}
         * @param fieldType the type of the field's value, must not be {@code null}
         * @param optional  {@code true} if the field is optional, {@code false} if required
         */
        FieldType(@NotNull final String name,
                  @NotNull final Type<A> fieldType,
                  final boolean optional) {
            Preconditions.checkNotNull(name, "name must not be null");
            Preconditions.checkNotNull(fieldType, "fieldType must not be null");
            this.name = name;
            this.fieldType = fieldType;
            this.optional = optional;
            this.ref = new TypeReference(
                    (optional ? "?" : "") + name + ":" + fieldType.reference().getId()
            );
        }

        /**
         * {@inheritDoc}
         *
         * @return the type reference for this field, never {@code null}
         */
        @NotNull
        @Override
        public TypeReference reference() {
            return this.ref;
        }

        /**
         * {@inheritDoc}
         *
         * @return the codec for this field's value type, never {@code null}
         */
        @NotNull
        @Override
        public Codec<A> codec() {
            return this.fieldType.codec().fieldOf(this.name).codec();
        }

        /**
         * {@inheritDoc}
         *
         * <p>The description format is {@code "name: type"} for required fields
         * or {@code "?name: type"} for optional fields.</p>
         *
         * @return a human-readable description of this field type, never {@code null}
         */
        @NotNull
        @Override
        public String describe() {
            return (this.optional ? "?" : "") + this.name + ": " + this.fieldType.describe();
        }

        /**
         * Returns the field name used to extract data from map structures.
         *
         * <h4>Example</h4>
         * <pre>{@code
         * Type.FieldType<String> nameField = (Type.FieldType<String>) Type.field("name", Type.STRING);
         * String fieldName = nameField.name();  // "name"
         * }</pre>
         *
         * @return the field name, never {@code null}
         */
        @NotNull
        public String name() {
            return this.name;
        }

        /**
         * Returns whether this field is optional.
         *
         * <p>Fields created with {@link Type#field(String, Type)} are required and produce an error on missing input.
         * {@link Type#optionalField(String, Type)} returns a different type, whose value is an {@link Optional}.</p>
         *
         * <h4>Example</h4>
         * <pre>{@code
         * Type.FieldType<String> required = (Type.FieldType<String>) Type.field("name", Type.STRING);
         * required.isOptional();  // false
         * }</pre>
         *
         * @return {@code true} if this field is optional, {@code false} if required
         */
        public boolean isOptional() {
            return this.optional;
        }

        /**
         * Returns the underlying type of the field's value.
         *
         * <h4>Example</h4>
         * <pre>{@code
         * Type.FieldType<Integer> ageField = (Type.FieldType<Integer>) Type.field("age", Type.INT);
         * Type<Integer> innerType = ageField.fieldType();  // Type.INT
         *
         * // Use to access nested type information
         * TypeReference ref = ageField.fieldType().reference();
         * }</pre>
         *
         * @return the type of the field's value, never {@code null}
         */
        @NotNull
        @SuppressFBWarnings(
                value = "EI_EXPOSE_REP",
                justification = "Type instances are immutable descriptors intended to be shared. Exposing the inner type is part of the API contract."
        )
        public Type<A> fieldType() {
            return this.fieldType;
        }

        /**
         * {@inheritDoc}
         *
         * <p>Returns a single-element list containing the field's inner type.</p>
         *
         * @return an immutable list containing the inner type, never {@code null}
         */
        @NotNull
        @Override
        public List<Type<?>> children() {
            return List.of(this.fieldType);
        }
    }

    /**
     * Type implementation for a named field that may be missing from a map or object structure.
     *
     * <p>Reading a map without the field gives {@link Optional#empty()}. Writing an empty optional leaves the field
     * out. Instances are created by {@link Type#optionalField(String, Type)}.</p>
     *
     * <h2>Example</h2>
     * <pre>{@code
     * Type<Optional<String>> field = Type.optionalField("nickname", Type.STRING);
     *
     * if (field instanceof Type.OptionalFieldType<?> optionalField) {
     *     optionalField.name();       // "nickname"
     *     optionalField.fieldType();  // Type.STRING
     * }
     * }</pre>
     *
     * @param <A> the Java type of the field's value when present
     * @see Type#optionalField(String, Type)
     * @see FieldType
     * @since 1.0.0
     */
    final class OptionalFieldType<A> implements Type<Optional<A>> {
        /**
         * The name of the field in the map or object structure.
         */
        private final String name;

        /**
         * The type of the value when the field is present.
         */
        private final Type<A> fieldType;

        /**
         * The type reference of this field type.
         */
        private final TypeReference ref;

        /**
         * Creates a new optional field type.
         *
         * @param name      the name of the field, must not be {@code null}
         * @param fieldType the type of the value when present, must not be {@code null}
         * @throws NullPointerException if {@code name} or {@code fieldType} is {@code null}
         */
        OptionalFieldType(@NotNull final String name,
                          @NotNull final Type<A> fieldType) {
            Preconditions.checkNotNull(name, "name must not be null");
            Preconditions.checkNotNull(fieldType, "fieldType must not be null");
            this.name = name;
            this.fieldType = fieldType;
            this.ref = new TypeReference("?" + name + ":" + fieldType.reference().getId());
        }

        /**
         * {@inheritDoc}
         *
         * @return {@inheritDoc}
         */
        @NotNull
        @Override
        public TypeReference reference() {
            return this.ref;
        }

        /**
         * {@inheritDoc}
         *
         * @return {@inheritDoc}
         */
        @NotNull
        @Override
        public Codec<Optional<A>> codec() {
            return this.fieldType.codec().optionalFieldOf(this.name).codec();
        }

        /**
         * {@inheritDoc}
         *
         * @return {@inheritDoc}
         */
        @NotNull
        @Override
        public String describe() {
            return "?" + this.name + ": " + this.fieldType.describe();
        }

        /**
         * Returns the name of the field.
         *
         * @return the field name, never {@code null}
         */
        @NotNull
        public String name() {
            return this.name;
        }

        /**
         * Returns the type of the value when the field is present.
         *
         * @return the type of the value, never {@code null}
         */
        @NotNull
        @SuppressFBWarnings(
                value = "EI_EXPOSE_REP",
                justification = "Type instances are immutable descriptors intended to be shared. Exposing the inner type is part of the API contract."
        )
        public Type<A> fieldType() {
            return this.fieldType;
        }

        /**
         * {@inheritDoc}
         *
         * @return {@inheritDoc}
         */
        @NotNull
        @Override
        public List<Type<?>> children() {
            return List.of(this.fieldType);
        }
    }

    /**
     * A discriminated union type where a tag field determines the variant's structure.
     *
     * <p>{@code TaggedChoiceType} implements polymorphic serialization by using a
     * discriminator field to identify which variant the data represents. The tag value is looked up in a choices map. The
     * data itself is passed on as a {@link Dynamic} and is not checked against the type of the variant.</p>
     *
     * <h2>Serialization Format</h2>
     * <p>The serialized form includes the tag field alongside the variant's data:</p>
     * <pre>{@code
     * // For tag "player" with data {name: "Alice", level: 5}:
     * {"type": "player", "name": "Alice", "level": 5}
     *
     * // For tag "monster" with data {species: "dragon"}:
     * {"type": "monster", "species": "dragon"}
     * }</pre>
     *
     * <h2>Usage Example</h2>
     * <pre>{@code
     * // Create a tagged choice type
     * TaggedChoiceType entityChoice = new TaggedChoiceType("type", Map.of(
     *     "player", Type.product(
     *         Type.field("name", Type.STRING),
     *         Type.field("level", Type.INT)
     *     ),
     *     "monster", Type.field("species", Type.STRING)
     * ));
     *
     * // Access metadata
     * String discriminator = entityChoice.tagField();        // "type"
     * Type<?> playerType = entityChoice.getChoice("player"); // player's type
     * Map<String, Type<?>> allTypes = entityChoice.choices(); // all variants
     *
     * // Parse polymorphic data
     * DataResult<Pair<String, Dynamic<?>>> result = entityChoice.read(dynamic);
     * result.ifSuccess(pair -> {
     *     String variant = pair.first();  // "player" or "monster"
     *     Dynamic<?> data = pair.second(); // The full parsed data
     * });
     * }</pre>
     *
     * <h2>Thread Safety</h2>
     * <p>This class is immutable and thread-safe. The choices map is defensively
     * copied during construction. {@link #choices()}, {@link #children()} and {@link #describe()} list the variants
     * sorted by tag, so that they do not depend on the order of the given map.</p>
     *
     * @see Type#taggedChoice(String, Map)
     */
    final class TaggedChoiceType implements Type<Pair<String, Dynamic<?>>> {
        /**
         * The name of the discriminator field used to identify the active variant.
         */
        private final String tagField;

        /**
         * An unmodifiable mapping from tag values to their corresponding variant types.
         */
        private final Map<String, Type<?>> choices;

        /**
         * The computed type reference identifier for this tagged choice type.
         */
        private final TypeReference ref;

        /**
         * Creates a new tagged choice type with the specified discriminator and variants.
         *
         * <h4>Example</h4>
         * <pre>{@code
         * TaggedChoiceType messageType = new TaggedChoiceType("kind", Map.of(
         *     "text", Type.field("content", Type.STRING),
         *     "image", Type.field("url", Type.STRING),
         *     "video", Type.product(
         *         Type.field("url", Type.STRING),
         *         Type.field("duration", Type.INT)
         *     )
         * ));
         * }</pre>
         *
         * @param tagField the name of the discriminator field, must not be {@code null}
         * @param choices  mapping from tag values to their corresponding types, must not be {@code null}; the map is
         *                 defensively copied
         */
        TaggedChoiceType(@NotNull final String tagField,
                         @NotNull final Map<String, Type<?>> choices) {
            Preconditions.checkNotNull(tagField, "tagField must not be null");
            Preconditions.checkNotNull(choices, "choices must not be null");
            this.tagField = tagField;
            // Sorted by tag: Map.copyOf rejects nulls, but its order changes from run to run
            this.choices = Collections.unmodifiableMap(new TreeMap<>(Map.copyOf(choices)));
            this.ref = new TypeReference("TaggedChoice<" + tagField + ">");
        }

        /**
         * {@inheritDoc}
         *
         * @return the type reference for this tagged choice type, never {@code null}
         */
        @NotNull
        @Override
        public TypeReference reference() {
            return this.ref;
        }

        /**
         * {@inheritDoc}
         *
         * <p>The codec reads the tag field to determine the variant and returns the whole object without checking it
         * against the type of the variant. When encoding, it writes the tag of the pair into the variant's data.</p>
         *
         * @return the codec for this tagged choice type, never {@code null}
         */
        @NotNull
        @Override
        public Codec<Pair<String, Dynamic<?>>> codec() {
            return new Codec<>() {
                /**
                 * {@inheritDoc}
                 *
                 * @param input {@inheritDoc}
                 * @param ops {@inheritDoc}
                 * @param prefix {@inheritDoc}
                 * @return {@inheritDoc}
                 */
                @NotNull
                @Override
                public <T> DataResult<T> encode(@NotNull final Pair<String, Dynamic<?>> input,
                                                @NotNull final DynamicOps<T> ops,
                                                @NotNull final T prefix) {
                    Preconditions.checkNotNull(input, "input must not be null");
                    Preconditions.checkNotNull(ops, "ops must not be null");
                    Preconditions.checkNotNull(prefix, "prefix must not be null");
                    final String tag = input.first();
                    final Dynamic<?> value = input.second();

                    if (tag == null) {
                        return DataResult.error("Tag value is null");
                    }

                    if (value == null) {
                        return DataResult.error("Dynamic value is null");
                    }

                    final Type<?> type = choices.get(tag);
                    if (type == null) {
                        return DataResult.error("Unknown tag: " + unknownTag(tag, choices));
                    }

                    // The tag of the pair decides: the value may contain the tag it was read with
                    return Type.mergeBelow(ops, value.convert(ops).value(), prefix).flatMap(fields -> {
                        if (!ops.isMap(fields) && !fields.equals(ops.empty())) {
                            return DataResult.error("Value of tag '" + tag + "' is not an object: "
                                    + ValueText.kindOf(ops, fields));
                        }
                        final T name = ops.createString(tagField);
                        if (ops.has(fields, tagField)) {
                            return ops.mergeToMap(fields, name, ops.createString(tag));
                        }
                        final T tagOnly = ops.createMap(Stream.of(Pair.of(name, ops.createString(tag))));
                        return ops.isMap(fields) ? ops.mergeToMap(tagOnly, fields) : DataResult.success(tagOnly);
                    });
                }

                /**
                 * {@inheritDoc}
                 *
                 * @param ops {@inheritDoc}
                 * @param input {@inheritDoc}
                 * @return {@inheritDoc}
                 */
                @NotNull
                @Override
                public <T> DataResult<Pair<Pair<String, Dynamic<?>>, T>> decode(@NotNull final DynamicOps<T> ops,
                                                                                @NotNull final T input) {
                    Preconditions.checkNotNull(ops, "ops must not be null");
                    Preconditions.checkNotNull(input, "input must not be null");
                    // Get the tag value
                    final T tagValue = ops.get(input, tagField);
                    if (tagValue == null) {
                        return DataResult.error("Missing tag field: " + tagField);
                    }

                    final DataResult<String> tagString = ops.getStringValue(tagValue);
                    if (tagString.isError()) {
                        return DataResult.error("Tag field is not a string");
                    }

                    final String tag = tagString.result().orElseThrow();
                    final Type<?> type = choices.get(tag);
                    if (type == null) {
                        return DataResult.error("Unknown tag value: " + unknownTag(tag, choices));
                    }

                    // Create a Dynamic from the input (including the tag field)
                    final Dynamic<T> dynamic = new Dynamic<>(ops, input);

                    return DataResult.success(Pair.of(
                            Pair.of(tag, dynamic),
                            input
                    ));
                }
            };
        }

        /**
         * {@inheritDoc}
         *
         * <p>The description shows the tag field and all available variants,
         * formatted as {@code "TaggedChoice<tagField>{variant1 -> type1, variant2 -> type2}"}.</p>
         *
         * <h4>Example Output</h4>
         * <pre>{@code
         * "TaggedChoice<type>{player -> (name: string × level: int), monster -> species: string}"
         * }</pre>
         *
         * @return a human-readable description of this tagged choice type, never {@code null}
         */
        @NotNull
        @Override
        public String describe() {
            final String choicesStr = this.choices.entrySet().stream()
                    .map(e -> e.getKey() + " -> " + e.getValue().describe())
                    .collect(Collectors.joining(", "));
            return "TaggedChoice<" + this.tagField + ">{" + choicesStr + "}";
        }

        /**
         * Returns the name of the discriminator field used to identify variants.
         *
         * <p>This is the field name that the codec looks for when decoding data
         * to determine which variant type to use.</p>
         *
         * <h4>Example</h4>
         * <pre>{@code
         * TaggedChoiceType entityType = new TaggedChoiceType("entityType", Map.of(
         *     "player", Type.STRING,
         *     "npc", Type.INT
         * ));
         *
         * String discriminator = entityType.tagField();  // "entityType"
         * }</pre>
         *
         * @return the tag field name, never {@code null}
         */
        @NotNull
        public String tagField() {
            return this.tagField;
        }

        /**
         * Returns an unmodifiable view of all variant mappings.
         *
         * <p>The returned map contains all tag values and their corresponding types.
         * This can be used to enumerate available variants or validate tag values.</p>
         *
         * <h4>Example</h4>
         * <pre>{@code
         * TaggedChoiceType messageType = new TaggedChoiceType("kind", Map.of(
         *     "text", Type.STRING,
         *     "image", Type.STRING,
         *     "audio", Type.STRING
         * ));
         *
         * Map<String, Type<?>> variants = messageType.choices();
         * System.out.println(variants.keySet());  // [audio, image, text]
         *
         * // Check if a variant exists
         * boolean hasVideo = variants.containsKey("video");  // false
         * }</pre>
         *
         * @return an unmodifiable map of tag values to types, sorted by tag, never {@code null}
         */
        @NotNull
        public Map<String, Type<?>> choices() {
            return this.choices;
        }

        /**
         * Looks up the type for a specific tag value.
         *
         * <p>This is useful when you need to access a specific variant's type
         * for custom processing or validation.</p>
         *
         * <h4>Example</h4>
         * <pre>{@code
         * TaggedChoiceType entityType = new TaggedChoiceType("type", Map.of(
         *     "player", Type.product(
         *         Type.field("name", Type.STRING),
         *         Type.field("level", Type.INT)
         *     ),
         *     "item", Type.field("itemId", Type.STRING)
         * ));
         *
         * Type<?> playerType = entityType.getChoice("player");  // the player product type
         * Type<?> unknownType = entityType.getChoice("unknown"); // null
         *
         * if (playerType != null) {
         *     System.out.println(playerType.describe());
         * }
         * }</pre>
         *
         * @param tag the tag value to look up, must not be {@code null}
         * @return the type for the specified tag, or {@code null} if no such variant exists
         * @throws NullPointerException if {@code tag} is {@code null}
         */
        @Nullable
        public Type<?> getChoice(@NotNull final String tag) {
            Preconditions.checkNotNull(tag, "tag must not be null");
            return this.choices.get(tag);
        }

        /**
         * {@inheritDoc}
         *
         * <p>Returns all variant types from the choices map.</p>
         *
         * @return an immutable list of all variant types, never {@code null}
         */
        @NotNull
        @Override
        public List<Type<?>> children() {
            return List.copyOf(this.choices.values());
        }
    }

    /**
     * Describes a tag that a tagged choice does not know, without its content: a tag comes from the data, and a
     * message can reach a log.
     *
     * @param tag     the tag, must not be {@code null}
     * @param choices the tags that the choice knows, must not be {@code null}
     * @return such as {@code "a text of 7 characters, expected one of: preview, terminal"}
     */
    @NotNull
    private static String unknownTag(@NotNull final String tag, @NotNull final Map<String, ?> choices) {
        final int most = 10; // Tags of the schema, but a schema can have many
        final List<String> known = choices.keySet().stream().sorted().toList();
        final String names = known.size() <= most ? String.join(", ", known)
                : String.join(", ", known.subList(0, most)) + " and " + (known.size() - most) + " more";
        return "a text of " + tag.length() + " characters, expected one of: " + names;
    }
}
