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

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.TreeMap;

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
     *   <li>TaggedChoiceType: Extracts the fields of every choice, ordered by tag value</li>
     *   <li>Primitive: Returns an empty list</li>
     * </ul>
     *
     * <p><b>Recursive behavior:</b> Fields are extracted recursively from nested types.
     * The result includes both parent fields and their nested children using dot-notation
     * paths. For example, a type with field "player" containing nested field "position"
     * with sub-field "x" produces entries: {@code ["player", "player.position",
     * "player.position.x"]}.</p>
     *
     * <p><b>Recursive types:</b> A type that contains itself is entered once. Its fields are listed, but not again
     * for each level of nesting.</p>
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
     * a field with the given name. It checks required and optional fields as well as
     * TaggedChoiceType variants.</p>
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
     * Determines the kind of a type.
     *
     * <p>For a type registered with a schema, this is the kind of its
     * {@linkplain Type#declaredType() declared type}. An alias is of the kind {@link TypeKind#NAMED}.</p>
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

        // List type (reference ID starts with "list[")
        if (refId.startsWith("list[")) {
            return TypeKind.LIST;
        }

        // Optional type (reference ID starts with "optional[")
        if (refId.startsWith("optional[")) {
            return TypeKind.OPTIONAL;
        }

        // Product type (reference ID contains " × ")
        if (refId.contains(" × ")) {
            return TypeKind.PRODUCT;
        }

        // Sum type (reference ID contains " + ")
        if (refId.contains(" + ")) {
            return TypeKind.SUM;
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
            for (final Type<?> child : declared.children()) {
                children.add(introspectInternal(child, computeChildPath(declared, pathPrefix), entered));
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
     *   <li>{@link Type.TaggedChoiceType}: Extracts fields from all choice variants, ordered by tag value</li>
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
        if (leadsBack(declared, entered)) {
            return result;
        }

        if (declared instanceof Type.FieldType<?> field) {
            result.add(FieldInfo.of(field, pathPrefix));
        } else if (declared instanceof Type.OptionalFieldType<?> field) {
            result.add(FieldInfo.of(field, pathPrefix));
        }

        // The choices are held in a map without a defined order
        final Collection<? extends Type<?>> children = declared instanceof Type.TaggedChoiceType choice
                ? new TreeMap<>(choice.choices()).values()
                : declared.children();

        final String childPath = computeChildPath(declared, pathPrefix);
        entered.add(declared);
        for (final Type<?> child : children) {
            result.addAll(extractFieldsInternal(child, childPath, entered));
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
     * Computes the hierarchical path of the types inside a type.
     *
     * <p>If the type is a required or optional field, the field name is appended
     * to the path. Otherwise, the path is returned unchanged.</p>
     *
     * @param parent     the type that contains the others, must not be {@code null}
     * @param parentPath the path of that type, empty string for root level
     * @return the computed path, never {@code null}
     */
    @NotNull
    private static String computeChildPath(@NotNull final Type<?> parent,
                                           @NotNull final String parentPath) {
        final String fieldName;
        if (parent instanceof Type.FieldType<?> field) {
            fieldName = field.name();
        } else if (parent instanceof Type.OptionalFieldType<?> field) {
            fieldName = field.name();
        } else {
            return parentPath;
        }
        return parentPath.isEmpty() ? fieldName : parentPath + "." + fieldName;
    }
}
