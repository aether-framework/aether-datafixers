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

package de.splatgames.aether.datafixers.schematools.introspection;

import com.google.common.base.Preconditions;
import de.splatgames.aether.datafixers.api.type.Type;
import de.splatgames.aether.datafixers.schematools.introspection.TypeStructure.TypeKind;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * Utility class for extracting structural information from types.
 *
 * <p>This class provides methods to introspect {@link Type} instances and
 * extract their structure, including fields, children, and type kind.
 * The extracted information can be used for schema comparison, validation,
 * and analysis.</p>
 *
 * <h2>Supported Type Kinds</h2>
 * <ul>
 *   <li><b>Primitives:</b> int, string, bool, long, float, double, byte, short</li>
 *   <li><b>Collections:</b> List, Optional</li>
 *   <li><b>Algebraic:</b> Product (pairs), Sum (either)</li>
 *   <li><b>Structured:</b> FieldType, TaggedChoiceType</li>
 *   <li><b>Special:</b> Named, Passthrough</li>
 * </ul>
 *
 * <h2>Usage Example</h2>
 * <pre>{@code
 * // Introspect a type
 * Type<?> playerType = schema.require(TypeReferences.PLAYER);
 * TypeStructure structure = TypeIntrospector.introspect(playerType);
 *
 * // Check the type kind
 * if (structure.kind() == TypeStructure.TypeKind.FIELD) {
 *     System.out.println("This is a field type");
 * }
 *
 * // Extract fields
 * List<FieldInfo> fields = TypeIntrospector.extractFields(playerType);
 * for (FieldInfo field : fields) {
 *     System.out.println(field.name() + ": " + field.fieldType().describe());
 * }
 *
 * // Check for a specific field
 * if (TypeIntrospector.hasField(playerType, "name")) {
 *     System.out.println("Type has a 'name' field");
 * }
 * }</pre>
 *
 * <h2>Thread Safety</h2>
 * <p>This class is stateless and thread-safe.</p>
 *
 * @author Erik Pförtner
 * @see TypeStructure
 * @see FieldInfo
 * @since 0.3.0
 */
public final class TypeIntrospector {

    /**
     * Set of type reference IDs that are recognized as primitive types.
     *
     * <p>These IDs correspond to the built-in primitive types in the type system:
     * boolean, numeric types (int, long, float, double, byte, short), and string.</p>
     */
    private static final Set<String> PRIMITIVE_TYPE_IDS = Set.of(
            "bool", "int", "long", "float", "double", "byte", "short", "string"
    );

    /**
     * Private constructor to prevent instantiation of this utility class.
     *
     * @throws UnsupportedOperationException if called via reflection
     */
    private TypeIntrospector() {
        // Utility class - prevent instantiation
    }

    /**
     * Introspects a type and returns its structural representation.
     *
     * <p>This method analyzes the type to determine its kind, extract fields
     * (if applicable), and recursively introspect child types.</p>
     *
     * @param type the type to introspect, must not be {@code null}
     * @return the structural representation of the type, never {@code null}
     * @throws NullPointerException if {@code type} is {@code null}
     */
    @NotNull
    public static TypeStructure introspect(@NotNull final Type<?> type) {
        Preconditions.checkNotNull(type, "type must not be null");
        return introspectInternal(type, "", newTypeSet());
    }

    /**
     * Extracts all fields from a type.
     *
     * <p>This method recursively searches the type structure for {@link Type.FieldType} and
     * {@link Type.OptionalFieldType} instances and extracts their field information. The search starts at the
     * {@linkplain Type#declaredType() declared type}, so the fields of a type registered with a schema are found.
     * The result depends on the type's structure:</p>
     * <ul>
     *   <li>FieldType, OptionalFieldType: Returns the field, followed by the fields inside it</li>
     *   <li>Product/Sum: Recursively extracts fields from children</li>
     *   <li>TaggedChoiceType: Returns the tag field, followed by the fields of every choice, ordered by tag
     *       value</li>
     *   <li>Primitive: Returns an empty list</li>
     * </ul>
     *
     * <p><b>Recursive behavior:</b> Fields are extracted recursively from nested types.
     * The result includes both parent fields and their nested children using dot-notation
     * paths. For example, a type with field "player" containing nested field "position"
     * with sub-field "x" produces entries: {@code ["player", "player.position",
     * "player.position.x"]}.</p>
     *
     * <p><b>Tagged choices:</b> The path of a field inside a choice contains the tag in brackets, because the same
     * field can have another type in another choice. A choice by the field "kind" whose tag "sword" has the field
     * "damage" produces {@code ["kind", "[sword].damage"]}, and {@code ["item", "item.kind", "item[sword].damage"]}
     * if it is the content of a field "item". The type of the tag field names all tags, such as
     * {@code one of [book, sword]}.</p>
     *
     * <p><b>Recursive types:</b> A type that contains itself is entered once. All its fields are listed, also those
     * that hold the type itself, but not again for each level of nesting.</p>
     *
     * @param type the type to extract fields from, must not be {@code null}
     * @return a list of fields found in the type, never {@code null}
     * @throws NullPointerException if {@code type} is {@code null}
     */
    @NotNull
    public static List<FieldInfo> extractFields(@NotNull final Type<?> type) {
        Preconditions.checkNotNull(type, "type must not be null");
        return extractFieldsInternal(type, "", newTypeSet());
    }

    /**
     * Checks if a type contains a field with the specified name.
     *
     * <p>This method searches recursively through the type structure to find
     * a field with the given name. It checks required and optional fields as well as the
     * tag field and the variants of a TaggedChoiceType.</p>
     *
     * @param type      the type to search, must not be {@code null}
     * @param fieldName the field name to look for, must not be {@code null}
     * @return {@code true} if the type contains a field with the given name,
     *         {@code false} otherwise
     * @throws NullPointerException if any argument is {@code null}
     */
    public static boolean hasField(@NotNull final Type<?> type, @NotNull final String fieldName) {
        Preconditions.checkNotNull(type, "type must not be null");
        Preconditions.checkNotNull(fieldName, "fieldName must not be null");

        return extractFields(type).stream()
                .anyMatch(field -> field.name().equals(fieldName));
    }

    /**
     * Checks if two types describe the same data.
     *
     * <p>The order of the fields inside a type does not matter, at any depth, and neither do the order of the choices
     * of a tagged choice and the names of aliases and recursive types. The names, the types, and the optionality of
     * all fields do, and so does everything else that the types declare.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Type<?> first = Type.product(Type.field("x", Type.INT), Type.field("y", Type.INT));
     * Type<?> second = Type.product(Type.field("y", Type.INT), Type.field("x", Type.INT));
     *
     * TypeIntrospector.hasSameStructure(first, second);  // true
     * }</pre>
     *
     * @param first  the first type, must not be {@code null}
     * @param second the second type, must not be {@code null}
     * @return {@code true} if both types have the same structure
     * @throws NullPointerException if any argument is {@code null}
     * @since 1.0.0
     */
    public static boolean hasSameStructure(@NotNull final Type<?> first, @NotNull final Type<?> second) {
        Preconditions.checkNotNull(first, "first must not be null");
        Preconditions.checkNotNull(second, "second must not be null");

        return structureOf(first, new IdentityHashMap<>(), 0)
                .equals(structureOf(second, new IdentityHashMap<>(), 0));
    }

    /**
     * Determines the kind of a type.
     *
     * <p>For a type registered with a schema, this is the kind of its
     * {@linkplain Type#declaredType() declared type}. An alias is of the kind {@link TypeKind#NAMED}.</p>
     *
     * <p>The kind is that of the outermost type only. What stands inside does not change it: a sum with a product
     * inside is a {@link TypeKind#SUM}, a list of sums a {@link TypeKind#LIST}, and a field whose value is a product a
     * {@link TypeKind#FIELD}.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Type<?> type = Type.sum(Type.product(Type.field("a", Type.INT), Type.field("b", Type.INT)), Type.BOOL);
     *
     * TypeIntrospector.determineKind(type);              // SUM
     * TypeIntrospector.determineKind(Type.list(type));   // LIST
     * }</pre>
     *
     * @param type the type to analyze, must not be {@code null}
     * @return the type kind, never {@code null}
     * @throws NullPointerException if {@code type} is {@code null}
     */
    @NotNull
    public static TypeKind determineKind(@NotNull final Type<?> type) {
        Preconditions.checkNotNull(type, "type must not be null");
        final Type<?> declared = type.declaredType();

        // An alias describes itself as "name=target"
        if (declared != type && type.describe().startsWith(type.reference().getId() + "=")) {
            return TypeKind.NAMED;
        }

        // Check for specific type classes
        if (declared instanceof Type.FieldType<?> || declared instanceof Type.OptionalFieldType<?>) {
            return TypeKind.FIELD;
        }
        if (declared instanceof Type.TaggedChoiceType) {
            return TypeKind.TAGGED_CHOICE;
        }

        // Check reference ID for other types
        final String refId = declared.reference().getId();
        final String description = declared.describe();

        // Primitive types
        if (PRIMITIVE_TYPE_IDS.contains(refId)) {
            return TypeKind.PRIMITIVE;
        }

        // Passthrough
        if ("passthrough".equals(refId) || "...".equals(description)) {
            return TypeKind.PASSTHROUGH;
        }

        // Lists, optionals, products and sums by their outermost part: the description of each is built from the
        // descriptions of its children, so a product or sum inside another type never decides the kind
        final TypeKind compound = compoundKind(declared, description);
        if (compound != null) {
            return compound;
        }

        // Named type (has "=" in description)
        if (description.contains("=")) {
            return TypeKind.NAMED;
        }

        // Optional field type (reference ID starts with "?")
        if (refId.startsWith("?")) {
            return TypeKind.FIELD;
        }

        // Field type (reference ID contains ":")
        if (refId.contains(":")) {
            return TypeKind.FIELD;
        }

        return TypeKind.UNKNOWN;
    }

    /**
     * Determines the kind of a list, an optional, a product, or a sum from the outermost part of a type.
     *
     * <p>The types of {@link Type#list(Type)}, {@link Type#optional(Type)}, {@link Type#product(Type, Type)}, and
     * {@link Type#sum(Type, Type)} describe themselves as {@code List<e>}, {@code Optional<e>}, {@code (a × b)}, and
     * {@code (a + b)}, with the descriptions of their children in place of {@code e}, {@code a}, and {@code b}. Only
     * a type whose whole description has one of these forms around its own children is of that kind, so a sum with a
     * product inside stays a sum. The description, unlike the reference, stays the same when a recursive type that
     * refers to itself is complete.</p>
     *
     * @param declared    the declared type, must not be {@code null}
     * @param description the description of the declared type, must not be {@code null}
     * @return the kind, or {@code null} if the type is none of these four
     */
    @Nullable
    private static TypeKind compoundKind(@NotNull final Type<?> declared, @NotNull final String description) {
        final List<Type<?>> children = declared.children();
        if (children.size() == 1) {
            final String element = children.get(0).describe();
            if (description.equals("List<" + element + ">")) {
                return TypeKind.LIST;
            }
            if (description.equals("Optional<" + element + ">")) {
                return TypeKind.OPTIONAL;
            }
        } else if (children.size() == 2) {
            final String first = children.get(0).describe();
            final String second = children.get(1).describe();
            if (description.equals("(" + first + " × " + second + ")")) {
                return TypeKind.PRODUCT;
            }
            if (description.equals("(" + first + " + " + second + ")")) {
                return TypeKind.SUM;
            }
        }
        return null;
    }

    /**
     * Internal introspection method with hierarchical path tracking.
     *
     * <p>This method performs the actual type introspection, maintaining a path prefix
     * to track the location within nested type structures. The path is used for
     * generating accurate field paths in {@link FieldInfo} instances.</p>
     *
     * @param type       the type to introspect, must not be {@code null}
     * @param pathPrefix the current path prefix (e.g., "player.position"),
     *                   empty string for root level
     * @param entered    the types that contain this one, compared by identity
     * @return the structural representation of the type, never {@code null}
     */
    @NotNull
    private static TypeStructure introspectInternal(@NotNull final Type<?> type,
                                                    @NotNull final String pathPrefix,
                                                    @NotNull final Set<Type<?>> entered) {
        final Type<?> declared = type.declaredType();
        final TypeKind kind = determineKind(type);
        final List<FieldInfo> fields = extractFieldsInternal(declared, pathPrefix, newTypeSet());

        // Recursively introspect children
        final List<TypeStructure> children = new ArrayList<>();
        if (!leadsBack(declared, entered)) {
            entered.add(declared);
            for (final Child child : childrenOf(declared, pathPrefix)) {
                children.add(introspectInternal(child.type(), child.path(), entered));
            }
            entered.remove(declared);
        }

        return TypeStructure.builder(type.reference())
                .description(kind == TypeKind.NAMED ? type.describe() : declared.describe())
                .kind(kind)
                .fields(fields)
                .children(children)
                .build();
    }

    /**
     * Internal field extraction with hierarchical path tracking.
     *
     * <p>This method recursively extracts field information from a type, handling:</p>
     * <ul>
     *   <li>{@link Type.FieldType} and {@link Type.OptionalFieldType}: Creates a {@link FieldInfo} and recursively
     *       extracts from the field's inner type</li>
     *   <li>{@link Type.TaggedChoiceType}: Creates a {@link FieldInfo} for the tag field and extracts the fields from
     *       all choice variants, ordered by tag value</li>
     *   <li>Other types: Recursively extracts from child types</li>
     * </ul>
     *
     * @param type       the type to extract fields from, must not be {@code null}
     * @param pathPrefix the current path prefix for generating field paths,
     *                   empty string for root level
     * @param entered    the types that contain this one, compared by identity
     * @return a mutable list of extracted fields, never {@code null}
     */
    @NotNull
    private static List<FieldInfo> extractFieldsInternal(@NotNull final Type<?> type,
                                                         @NotNull final String pathPrefix,
                                                         @NotNull final Set<Type<?>> entered) {
        final Type<?> declared = type.declaredType();
        final List<FieldInfo> result = new ArrayList<>();
        if (entered.contains(declared)) {
            return result;
        }

        if (declared instanceof Type.FieldType<?> field) {
            result.add(FieldInfo.of(field, pathPrefix));
        } else if (declared instanceof Type.OptionalFieldType<?> field) {
            result.add(FieldInfo.of(field, pathPrefix));
        } else if (declared instanceof Type.TaggedChoiceType choice) {
            result.add(FieldInfo.create(choice.tagField(), false, new TagType(choice.choices().keySet()),
                    joinPath(pathPrefix, choice.tagField())));
        }

        // A field that holds a containing type is listed, but not entered
        if (leadsBack(declared, entered)) {
            return result;
        }

        entered.add(declared);
        for (final Child child : childrenOf(declared, pathPrefix)) {
            result.addAll(extractFieldsInternal(child.type(), child.path(), entered));
        }
        entered.remove(declared);

        return result;
    }

    /**
     * Creates an empty set that compares types by identity.
     *
     * @return a new mutable set, never {@code null}
     */
    @NotNull
    private static Set<Type<?>> newTypeSet() {
        return Collections.newSetFromMap(new IdentityHashMap<>());
    }

    /**
     * Checks if a type refers back to one of the types that contain it.
     *
     * <p>This is the case for the self reference of a recursive type: either the reference or one of its children has
     * been entered already.</p>
     *
     * @param type    the type to check, must not be {@code null}
     * @param entered the types that contain it, compared by identity
     * @return {@code true} if following the children of the type would not end
     */
    private static boolean leadsBack(@NotNull final Type<?> type,
                                     @NotNull final Set<Type<?>> entered) {
        return entered.contains(type)
                || type.children().stream().anyMatch(child -> entered.contains(child.declaredType()));
    }

    /**
     * Returns the types inside a type together with their hierarchical paths.
     *
     * <p>If the type is a required or optional field, the field name is appended to the path. If it is a tagged choice,
     * the path of every choice ends with its tag in brackets, and the choices are ordered by tag value. Otherwise, the
     * path is the same as that of the type.</p>
     *
     * @param parent     the type that contains the others, must not be {@code null}
     * @param parentPath the path of that type, empty string for root level
     * @return the types and their paths, never {@code null}
     */
    @NotNull
    private static List<Child> childrenOf(@NotNull final Type<?> parent, @NotNull final String parentPath) {
        if (parent instanceof Type.TaggedChoiceType choice) {
            return new TreeMap<>(choice.choices()).entrySet().stream()
                    .map(entry -> new Child(entry.getValue(), parentPath + "[" + entry.getKey() + "]"))
                    .toList();
        }

        final String path;
        if (parent instanceof Type.FieldType<?> field) {
            path = joinPath(parentPath, field.name());
        } else if (parent instanceof Type.OptionalFieldType<?> field) {
            path = joinPath(parentPath, field.name());
        } else {
            path = parentPath;
        }
        return parent.children().stream().map(child -> new Child(child, path)).toList();
    }

    /**
     * Appends a field name to a path.
     *
     * @param path      the path, empty string for root level
     * @param fieldName the name of the field
     * @return the path of the field, never {@code null}
     */
    @NotNull
    private static String joinPath(@NotNull final String path, @NotNull final String fieldName) {
        return path.isEmpty() ? fieldName : path + "." + fieldName;
    }

    /**
     * Writes down the structure of a type in a form that is the same for all types that describe the same data.
     *
     * <p>Fields that stand next to each other are sorted. Everything else keeps its order, because it decides how the
     * data is read. A type that contains itself is replaced with the depth at which it was entered.</p>
     *
     * @param type    the type, must not be {@code null}
     * @param entered the types that contain it and their depths, compared by identity
     * @param depth   the number of types around it
     * @return the text to compare, never {@code null}
     */
    @NotNull
    private static String structureOf(@NotNull final Type<?> type,
                                      @NotNull final Map<Type<?>, Integer> entered,
                                      final int depth) {
        final Type<?> declared = type.declaredType();
        final Integer enteredAt = entered.get(declared);
        if (enteredAt != null) {
            return "^" + enteredAt;
        }

        final Map<Type<?>, Integer> inside = new IdentityHashMap<>(entered);
        inside.put(declared, depth);
        if (declared instanceof Type.FieldType<?> field) {
            return fieldStructure(field.name(), field.isOptional(), structureOf(field.fieldType(), inside, depth + 1));
        }
        if (declared instanceof Type.OptionalFieldType<?> field) {
            return fieldStructure(field.name(), true, structureOf(field.fieldType(), inside, depth + 1));
        }
        if (declared instanceof Type.TaggedChoiceType choice) {
            return new TreeMap<>(choice.choices()).entrySet().stream()
                    .map(entry -> quote(entry.getKey()) + "->" + structureOf(entry.getValue(), inside, depth + 1))
                    .collect(Collectors.joining(",", "choice " + quote(choice.tagField()) + "{", "}"));
        }
        if (isCombination(declared, " × ")) {
            final List<String> fields = new ArrayList<>();
            final List<String> others = new ArrayList<>();
            for (final Type<?> part : partsOf(declared, inside, depth)) {
                (isField(part) ? fields : others).add(structureOf(part, inside, depth + 1));
            }
            Collections.sort(fields);
            fields.addAll(others);
            return "(" + String.join("&", fields) + ")";
        }

        // The reference of a list, an optional, or a sum contains the references of its children, and these depend on
        // the order of their fields
        final TypeKind kind = determineKind(declared);
        final String name;
        if (kind == TypeKind.LIST) {
            name = "list";
        } else if (kind == TypeKind.OPTIONAL) {
            name = "optional";
        } else if (isCombination(declared, " + ")) {
            name = "either";
        } else {
            name = quote(declared.reference().getId());
        }
        return declared.children().stream()
                .map(child -> structureOf(child, inside, depth + 1))
                .collect(Collectors.joining(",", name + "(", ")"));
    }

    /**
     * Returns the parts of a product. A part that is a product itself is replaced with its own parts.
     *
     * @param product the product, must not be {@code null}
     * @param inside  receives the inner products, compared by identity
     * @param depth   the depth of the product, which counts for the inner products as well
     * @return the parts in the order of their declaration, never {@code null}
     */
    @NotNull
    private static List<Type<?>> partsOf(@NotNull final Type<?> product,
                                         @NotNull final Map<Type<?>, Integer> inside,
                                         final int depth) {
        final List<Type<?>> parts = new ArrayList<>();
        for (final Type<?> child : product.children()) {
            final Type<?> declared = child.declaredType();
            if (!inside.containsKey(declared) && isCombination(declared, " × ")) {
                inside.put(declared, depth);
                parts.addAll(partsOf(declared, inside, depth));
            } else {
                parts.add(declared);
            }
        }
        return parts;
    }

    /**
     * Checks if a type combines two others with an operator, which is a product or a sum.
     *
     * @param type     the declared type, must not be {@code null}
     * @param operator the operator between the two references
     * @return {@code true} if the reference of the type consists of its two children and the operator
     */
    private static boolean isCombination(@NotNull final Type<?> type, @NotNull final String operator) {
        final List<Type<?>> children = type.children();
        return children.size() == 2 && type.reference().getId().equals("(" + children.get(0).reference().getId()
                + operator + children.get(1).reference().getId() + ")");
    }

    /**
     * Checks if a type is a required or an optional field.
     *
     * @param declared the declared type, must not be {@code null}
     * @return {@code true} if it is a field
     */
    private static boolean isField(@NotNull final Type<?> declared) {
        return declared instanceof Type.FieldType<?> || declared instanceof Type.OptionalFieldType<?>;
    }

    /**
     * Writes down the structure of a field.
     *
     * @param name     the name of the field
     * @param optional whether the field is optional
     * @param content  the structure of its content
     * @return the text to compare, never {@code null}
     */
    @NotNull
    private static String fieldStructure(@NotNull final String name,
                                         final boolean optional,
                                         @NotNull final String content) {
        return (optional ? "?" : "") + quote(name) + ":" + content;
    }

    /**
     * Puts a name in quotes, so that its characters cannot be taken for a part of the structure.
     *
     * @param name the name, must not be {@code null}
     * @return the name in quotes, never {@code null}
     */
    @NotNull
    private static String quote(@NotNull final String name) {
        return '"' + name.replace("\\", "\\\\").replace("\"", "\\\"") + '"';
    }

    /**
     * A type inside another one.
     *
     * @param type the type
     * @param path the path under which its fields are found
     */
    private record Child(@NotNull Type<?> type, @NotNull String path) {
    }
}
