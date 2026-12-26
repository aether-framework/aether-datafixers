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

package de.splatgames.aether.datafixers.api.fix;

import com.google.common.base.Preconditions;
import de.splatgames.aether.datafixers.api.diagnostic.FieldOperation;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.api.result.DataResult;
import de.splatgames.aether.datafixers.api.rewrite.FieldAwareRule;
import de.splatgames.aether.datafixers.api.rewrite.Rules;
import de.splatgames.aether.datafixers.api.rewrite.TypeRewriteRule;
import de.splatgames.aether.datafixers.api.type.Type;
import de.splatgames.aether.datafixers.api.type.Typed;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Factory class for common data fix patterns scoped to a specific
 * {@link Type container type}.
 *
 * <p>{@code Fixes} provides high-level {@link TypeRewriteRule} factories that
 * handle common data migration patterns. They are thin wrappers over
 * {@link Rules}: each method delegates to the corresponding {@code Rules}
 * combinator and then filters the result with {@link TypeRewriteRule#ifType(Type)}
 * so the rule only applies to values of the given container type.</p>
 *
 * <p>Prefer the type-filtered helpers here when you are writing rules against
 * a {@link de.splatgames.aether.datafixers.api.type.Type}-aware
 * {@code SchemaDataFix} and want automatic type gating. For plain
 * {@link de.splatgames.aether.datafixers.api.dynamic.Dynamic}-only work, use
 * {@link Rules} directly.</p>
 *
 * <h2>Categories</h2>
 * <ul>
 *   <li><b>Typed fixes:</b> {@link #fixTypeEverywhereTyped} and
 *       {@link #fixTypeEverywhere} transform the value that the rule is applied
 *       to if it has the given type. They do not visit its children.</li>
 *   <li><b>Field operations:</b> {@link #renameField}, {@link #removeField},
 *       {@link #addField}, {@link #transformField} for field-level changes
 *       gated on the container type.</li>
 *   <li><b>Tagged choice:</b> {@link #fixChoice} and {@link #renameChoice}
 *       for discriminated-union migrations.</li>
 *   <li><b>Recursive:</b> {@link #walkRecursive(String, DynamicOps, Type, Function) walkRecursive} for a value and
 *       everything below it.</li>
 *   <li><b>Utility:</b> {@link #composite} and {@link #conditional} for
 *       combining rules.</li>
 * </ul>
 *
 * <h2>Usage Example</h2>
 * <pre>{@code
 * // Rename a field only on values of the player container type
 * TypeRewriteRule renameRule = Fixes.renameField(
 *     GsonOps.INSTANCE, "playerName", "name", playerType);
 *
 * // Add a new field with a default value; fieldType must be a concrete Type<A>
 * TypeRewriteRule addHealthRule = Fixes.addField(
 *     GsonOps.INSTANCE, "maxHealth", Type.INT, () -> 20, playerType);
 *
 * // Combine multiple fixes into a named composite
 * TypeRewriteRule composite = Fixes.composite("PlayerV1ToV2",
 *     renameRule, addHealthRule);
 *
 * // Apply to a typed value
 * Typed<?> updated = composite.apply(typed);
 * }</pre>
 *
 * <h2>Thread Safety</h2>
 * <p>All methods in this class are thread-safe and return immutable rules.</p>
 *
 * @author Erik Pförtner
 * @see TypeRewriteRule
 * @see Rules
 * @see DataFix
 * @since 0.1.0
 */
public final class Fixes {

    private Fixes() {
        // private constructor to prevent instantiation
    }

    /**
     * Creates a rule that transforms typed values of a specific type.
     *
     * <p>This method creates a {@link TypeRewriteRule} that matches values of the specified
     * input type and transforms them using the provided rewrite function. The rule only matches types with the same
     * {@link de.splatgames.aether.datafixers.api.TypeReference} as the input type.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * TypeRewriteRule rule = Fixes.fixTypeEverywhereTyped(
     *     "upgradePlayerStats",
     *     playerTypeV1,
     *     playerTypeV2,
     *     typed -> {
     *         PlayerV1 old = (PlayerV1) typed.value();
     *         return new Typed<>(playerTypeV2, new PlayerV2(old.name(), old.health(), old.health()));
     *     }
     * );
     * }</pre>
     *
     * <p>The rule looks only at the value that it is applied to. Wrap it in
     * {@link Rules#everywhere(DynamicOps, TypeRewriteRule)} to reach the children as well.</p>
     *
     * <p>In a {@code SchemaDataFix} the value is the raw data as a {@link Dynamic}, whatever type the schema declares.
     * Return it with {@link Typed#withValue(Object)} there, so that the next rule can go on with it.</p>
     *
     * @param name       the descriptive name of this fix for logging and debugging; must not be {@code null}
     * @param inputType  the type that this rule matches against; must not be {@code null}
     * @param outputType the expected output type after transformation; must not be {@code null}
     * @param rewrite    the function that transforms the typed value; must not be {@code null}
     * @return a type rewrite rule that applies the transformation to matching types; never {@code null}
     * @throws NullPointerException if any parameter is {@code null}
     * @see #fixTypeEverywhere(String, DynamicOps, Type, Function)
     */
    @NotNull
    public static TypeRewriteRule fixTypeEverywhereTyped(@NotNull final String name,
                                                         @NotNull final Type<?> inputType,
                                                         @NotNull final Type<?> outputType,
                                                         @NotNull final Function<Typed<?>, Typed<?>> rewrite) {
        Preconditions.checkNotNull(name, "name must not be null");
        Preconditions.checkNotNull(inputType, "inputType must not be null");
        Preconditions.checkNotNull(outputType, "outputType must not be null");
        Preconditions.checkNotNull(rewrite, "rewrite must not be null");

        return new TypeRewriteRule() {
            /**
             * {@inheritDoc}
             *
             * @param type {@inheritDoc}
             * @param input {@inheritDoc}
             * @return {@inheritDoc}
             */
            @NotNull
            @Override
            public Optional<Typed<?>> rewrite(@NotNull final Type<?> type,
                                              @NotNull final Typed<?> input) {
                Preconditions.checkNotNull(type, "type must not be null");
                Preconditions.checkNotNull(input, "input must not be null");
                if (!type.reference().equals(inputType.reference())) {
                    return Optional.empty();
                }
                return Optional.of(rewrite.apply(input));
            }

            /**
             * {@inheritDoc}
             *
             * @return {@inheritDoc}
             */
            @Override
            @NotNull
            public String toString() {
                return name;
            }
        };
    }

    /**
     * Creates a rule that transforms the dynamic representation of a type.
     *
     * <p>This method creates a {@link TypeRewriteRule} that matches values of the specified
     * type and transforms them by encoding to {@link Dynamic}, applying the rewrite function, and decoding back with the
     * type of the input. The rule only matches types with the same
     * {@link de.splatgames.aether.datafixers.api.TypeReference} as the target type.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * TypeRewriteRule rule = Fixes.fixTypeEverywhere(
     *     "resetTimestamp",
     *     GsonOps.INSTANCE,
     *     playerType,
     *     dynamic -> dynamic.update("timestamp", old -> old.createLong(0L))
     * );
     * }</pre>
     *
     * <p>The rule looks only at the value that it is applied to. Wrap it in
     * {@link Rules#everywhere(DynamicOps, TypeRewriteRule)} to reach the children as well.</p>
     *
     * @param <T>     the dynamic type
     * @param name    the fix name; must not be {@code null}
     * @param ops     the dynamic ops for encoding/decoding; must not be {@code null}
     * @param type    the type to transform; must not be {@code null}
     * @param rewrite the dynamic transformation function; must not be {@code null}
     * @return a type rewrite rule; never {@code null}
     * @throws NullPointerException if any parameter is {@code null}
     * @see #fixTypeEverywhereTyped(String, Type, Type, Function)
     */
    @NotNull
    public static <T> TypeRewriteRule fixTypeEverywhere(@NotNull final String name,
                                                        @NotNull final DynamicOps<T> ops,
                                                        @NotNull final Type<?> type,
                                                        @NotNull final Function<Dynamic<?>, Dynamic<?>> rewrite) {
        Preconditions.checkNotNull(name, "name must not be null");
        Preconditions.checkNotNull(ops, "ops must not be null");
        Preconditions.checkNotNull(type, "type must not be null");
        Preconditions.checkNotNull(rewrite, "rewrite must not be null");

        return new TypeRewriteRule() {
            /**
             * {@inheritDoc}
             *
             * @param inputType {@inheritDoc}
             * @param input {@inheritDoc}
             * @return {@inheritDoc}
             */
            @NotNull
            @Override
            public Optional<Typed<?>> rewrite(@NotNull final Type<?> inputType,
                                              @NotNull final Typed<?> input) {
                Preconditions.checkNotNull(inputType, "inputType must not be null");
                Preconditions.checkNotNull(input, "input must not be null");
                if (!inputType.reference().equals(type.reference())) {
                    return Optional.empty();
                }

                return rewriteDynamic(input, ops, dynamic -> DataResult.success(rewrite.apply(dynamic)));
            }

            /**
             * {@inheritDoc}
             *
             * @return {@inheritDoc}
             */
            @Override
            @NotNull
            public String toString() {
                return name;
            }
        };
    }

    /**
     * Creates a rule that renames a field in the data.
     *
     * @param <T>           the dynamic type
     * @param ops           the dynamic ops
     * @param oldName       the old field name
     * @param newName       the new field name
     * @param containerType the container type
     * @return a renaming rule
     */
    @NotNull
    public static <T> TypeRewriteRule renameField(@NotNull final DynamicOps<T> ops,
                                                  @NotNull final String oldName,
                                                  @NotNull final String newName,
                                                  @NotNull final Type<?> containerType) {
        Preconditions.checkNotNull(ops, "ops must not be null");
        Preconditions.checkNotNull(oldName, "oldName must not be null");
        Preconditions.checkNotNull(newName, "newName must not be null");
        Preconditions.checkNotNull(containerType, "containerType must not be null");
        return Rules.renameField(ops, oldName, newName).ifType(containerType);
    }

    /**
     * Creates a rule that removes a field from the data.
     *
     * @param <T>           the dynamic type
     * @param ops           the dynamic ops
     * @param fieldName     the field to remove
     * @param containerType the container type
     * @return a removal rule
     */
    @NotNull
    public static <T> TypeRewriteRule removeField(@NotNull final DynamicOps<T> ops,
                                                  @NotNull final String fieldName,
                                                  @NotNull final Type<?> containerType) {
        Preconditions.checkNotNull(ops, "ops must not be null");
        Preconditions.checkNotNull(fieldName, "fieldName must not be null");
        Preconditions.checkNotNull(containerType, "containerType must not be null");
        return Rules.removeField(ops, fieldName).ifType(containerType);
    }

    /**
     * Creates a rule that adds a field with a default value if it does not exist.
     *
     * <p>Data that is neither an object nor {@code null} stays unchanged, and a
     * {@linkplain de.splatgames.aether.datafixers.api.rewrite.RuleWarnings warning} says so.</p>
     *
     * @param <T>           the dynamic type
     * @param <A>           the field value type
     * @param ops           the dynamic ops
     * @param fieldName     the field name to add
     * @param fieldType     the field type
     * @param defaultValue  supplier for the default value
     * @param containerType the container type
     * @return an addition rule
     */
    @NotNull
    public static <T, A> TypeRewriteRule addField(@NotNull final DynamicOps<T> ops,
                                                  @NotNull final String fieldName,
                                                  @NotNull final Type<A> fieldType,
                                                  @NotNull final Supplier<A> defaultValue,
                                                  @NotNull final Type<?> containerType) {
        Preconditions.checkNotNull(ops, "ops must not be null");
        Preconditions.checkNotNull(fieldName, "fieldName must not be null");
        Preconditions.checkNotNull(fieldType, "fieldType must not be null");
        Preconditions.checkNotNull(defaultValue, "defaultValue must not be null");
        Preconditions.checkNotNull(containerType, "containerType must not be null");
        final TypeRewriteRule base = new TypeRewriteRule() {
            /**
             * {@inheritDoc}
             *
             * @param type {@inheritDoc}
             * @param input {@inheritDoc}
             * @return {@inheritDoc}
             */
            @Override
            public @NotNull Optional<Typed<?>> rewrite(@NotNull final Type<?> type,
                                                       @NotNull final Typed<?> input) {
                Preconditions.checkNotNull(type, "type must not be null");
                Preconditions.checkNotNull(input, "input must not be null");
                if (!type.reference().equals(containerType.reference())) {
                    return Optional.empty();
                }

                return rewriteDynamic(input, ops, dynamic -> {
                    // Only add if field doesn't exist
                    if (dynamic.get(fieldName) != null) {
                        return DataResult.success(dynamic);
                    }
                    // Encode the default value
                    return fieldType.codec().encodeStart(ops, defaultValue.get())
                            .map(encoded -> {
                                // Rules.addField leaves data alone that is no object
                                final TypeRewriteRule add = Rules.addField(ops, fieldName, new Dynamic<>(ops, encoded));
                                return (Dynamic<?>) add.apply(new Typed<>(Type.PASSTHROUGH, dynamic)).value();
                            });
                });
            }

            /**
             * {@inheritDoc}
             *
             * @return {@inheritDoc}
             */
            @Override
            @NotNull
            public String toString() {
                return "addField(" + fieldName + ")";
            }
        };
        return new OperationsRule(base, List.of(FieldOperation.add(fieldName)));
    }

    /**
     * Creates a rule that transforms a specific field.
     *
     * @param <T>           the dynamic type
     * @param ops           the dynamic ops
     * @param fieldName     the field to transform
     * @param transform     the transformation function
     * @param containerType the container type
     * @return a transformation rule
     */
    @NotNull
    public static <T> TypeRewriteRule transformField(@NotNull final DynamicOps<T> ops,
                                                     @NotNull final String fieldName,
                                                     @NotNull final Function<Dynamic<?>, Dynamic<?>> transform,
                                                     @NotNull final Type<?> containerType) {
        Preconditions.checkNotNull(ops, "ops must not be null");
        Preconditions.checkNotNull(fieldName, "fieldName must not be null");
        Preconditions.checkNotNull(transform, "transform must not be null");
        Preconditions.checkNotNull(containerType, "containerType must not be null");
        return Rules.transformField(ops, fieldName, transform).ifType(containerType);
    }

    /**
     * Creates a rule that applies different fixes based on a tag value.
     *
     * @param <T>      the dynamic type
     * @param ops      the dynamic ops
     * @param tagField the discriminator field name
     * @param type     the tagged choice type
     * @param fixByTag a map of tag values to fix functions
     * @return a tagged choice fix rule
     */
    @NotNull
    public static <T> TypeRewriteRule fixChoice(@NotNull final DynamicOps<T> ops,
                                                @NotNull final String tagField,
                                                @NotNull final Type<?> type,
                                                @NotNull final Map<String, Function<Dynamic<?>, Dynamic<?>>> fixByTag) {
        Preconditions.checkNotNull(ops, "ops must not be null");
        Preconditions.checkNotNull(tagField, "tagField must not be null");
        Preconditions.checkNotNull(type, "type must not be null");
        Preconditions.checkNotNull(fixByTag, "fixByTag must not be null");
        return new TypeRewriteRule() {
            /**
             * {@inheritDoc}
             *
             * @param inputType {@inheritDoc}
             * @param input {@inheritDoc}
             * @return {@inheritDoc}
             */
            @Override
            public @NotNull Optional<Typed<?>> rewrite(@NotNull final Type<?> inputType,
                                                       @NotNull final Typed<?> input) {
                Preconditions.checkNotNull(inputType, "inputType must not be null");
                Preconditions.checkNotNull(input, "input must not be null");
                if (!inputType.reference().equals(type.reference())) {
                    return Optional.empty();
                }

                return rewriteDynamic(input, ops, dynamic -> {
                    // Get the tag value
                    final Dynamic<?> tagValue = dynamic.get(tagField);
                    if (tagValue == null) {
                        return DataResult.success(dynamic);
                    }

                    return tagValue.asString().map(tag -> {
                        final Function<Dynamic<?>, Dynamic<?>> fix = fixByTag.get(tag);
                        // No fix for this tag, return unchanged
                        return fix == null ? dynamic : fix.apply(dynamic);
                    });
                });
            }

            /**
             * {@inheritDoc}
             *
             * @return {@inheritDoc}
             */
            @Override
            @NotNull
            public String toString() {
                return "fixChoice(" + tagField + ", " + fixByTag.keySet() + ")";
            }
        };
    }

    /**
     * Creates a rule that renames a tag value in a tagged choice.
     *
     * @param <T>      the dynamic type
     * @param ops      the dynamic ops
     * @param tagField the discriminator field name
     * @param oldTag   the old tag value
     * @param newTag   the new tag value
     * @param type     the tagged choice type
     * @return a tag renaming rule
     */
    @NotNull
    public static <T> TypeRewriteRule renameChoice(@NotNull final DynamicOps<T> ops,
                                                   @NotNull final String tagField,
                                                   @NotNull final String oldTag,
                                                   @NotNull final String newTag,
                                                   @NotNull final Type<?> type) {
        Preconditions.checkNotNull(ops, "ops must not be null");
        Preconditions.checkNotNull(tagField, "tagField must not be null");
        Preconditions.checkNotNull(oldTag, "oldTag must not be null");
        Preconditions.checkNotNull(newTag, "newTag must not be null");
        Preconditions.checkNotNull(type, "type must not be null");
        return new TypeRewriteRule() {
            /**
             * {@inheritDoc}
             *
             * @param inputType {@inheritDoc}
             * @param input {@inheritDoc}
             * @return {@inheritDoc}
             */
            @Override
            public @NotNull Optional<Typed<?>> rewrite(@NotNull final Type<?> inputType,
                                                       @NotNull final Typed<?> input) {
                Preconditions.checkNotNull(inputType, "inputType must not be null");
                Preconditions.checkNotNull(input, "input must not be null");
                if (!inputType.reference().equals(type.reference())) {
                    return Optional.empty();
                }

                return rewriteDynamic(input, ops, dynamic -> {
                    final Dynamic<?> tagValue = dynamic.get(tagField);
                    if (tagValue == null) {
                        return DataResult.success(dynamic);
                    }

                    return tagValue.asString().map(tag ->
                            tag.equals(oldTag) ? dynamic.set(tagField, dynamic.createString(newTag)) : dynamic);
                });
            }

            /**
             * {@inheritDoc}
             *
             * @return {@inheritDoc}
             */
            @Override
            @NotNull
            public String toString() {
                return "renameChoice(" + tagField + ": " + oldTag + " -> " + newTag + ")";
            }
        };
    }

    /**
     * Creates a rule that visits a value and everything below it, and applies a transformation to every value of the
     * given type.
     *
     * <p>The walk follows the declared types, such as the elements of a list type or the parts of a product type. A
     * value is visited before its children.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * // Double every number in a list of lists
     * TypeRewriteRule rule = Fixes.walkRecursive("double", GsonOps.INSTANCE, Type.INT,
     *     typed -> new Typed<>(Type.INT, (Integer) typed.value() * 2));
     *
     * // Input:  [[1, 2]]
     * // Output: [[2, 4]]
     * }</pre>
     *
     * @param <T>    the dynamic type
     * @param name   the fix name, must not be {@code null}
     * @param ops    the dynamic ops, must not be {@code null}
     * @param type   the type of the values to transform, must not be {@code null}
     * @param walker the transformation, which must return a value of the same type; must not be {@code null}
     * @return a recursive walking rule, never {@code null}
     * @throws NullPointerException if any argument is {@code null}
     * @see Rules#everywhere(DynamicOps, TypeRewriteRule)
     * @since 1.0.0
     */
    @NotNull
    public static <T> TypeRewriteRule walkRecursive(@NotNull final String name,
                                                    @NotNull final DynamicOps<T> ops,
                                                    @NotNull final Type<?> type,
                                                    @NotNull final Function<Typed<?>, Typed<?>> walker) {
        Preconditions.checkNotNull(name, "name must not be null");
        Preconditions.checkNotNull(ops, "ops must not be null");
        Preconditions.checkNotNull(type, "type must not be null");
        Preconditions.checkNotNull(walker, "walker must not be null");
        return Rules.everywhere(ops, walkerRule(name, type, walker));
    }

    /**
     * Creates a rule that applies a transformation to a value of the given type, without visiting its children.
     *
     * <p>Without {@link DynamicOps}, the rule cannot reach any child. It only handles the value that it is applied
     * to.</p>
     *
     * @param name   the fix name, must not be {@code null}
     * @param type   the type of the value to transform, must not be {@code null}
     * @param walker the transformation, must not be {@code null}
     * @return a rule that only handles the root, never {@code null}
     * @throws NullPointerException if any argument is {@code null}
     * @deprecated Use {@link #walkRecursive(String, DynamicOps, Type, Function)}, which visits the children
     */
    @Deprecated
    @NotNull
    public static TypeRewriteRule walkRecursive(@NotNull final String name,
                                                @NotNull final Type<?> type,
                                                @NotNull final Function<Typed<?>, Typed<?>> walker) {
        Preconditions.checkNotNull(name, "name must not be null");
        Preconditions.checkNotNull(type, "type must not be null");
        Preconditions.checkNotNull(walker, "walker must not be null");
        return Rules.everywhere(walkerRule(name, type, walker));
    }

    /**
     * Creates the rule that {@code walkRecursive} applies to each value.
     *
     * @param name   the fix name, must not be {@code null}
     * @param type   the type of the values to transform, must not be {@code null}
     * @param walker the transformation, must not be {@code null}
     * @return a rule for one value, never {@code null}
     */
    @NotNull
    private static TypeRewriteRule walkerRule(@NotNull final String name,
                                              @NotNull final Type<?> type,
                                              @NotNull final Function<Typed<?>, Typed<?>> walker) {
        return new TypeRewriteRule() {
            /**
             * {@inheritDoc}
             *
             * @param inputType {@inheritDoc}
             * @param input {@inheritDoc}
             * @return {@inheritDoc}
             */
            @NotNull
            @Override
            @SuppressWarnings({"unchecked", "rawtypes"})
            public Optional<Typed<?>> rewrite(@NotNull final Type<?> inputType,
                                              @NotNull final Typed<?> input) {
                Preconditions.checkNotNull(inputType, "inputType must not be null");
                Preconditions.checkNotNull(input, "input must not be null");
                if (!inputType.reference().equals(type.reference())) {
                    return Optional.empty();
                }
                return Optional.of(((Typed) input).withValue(walker.apply(input).value()));
            }

            /**
             * {@inheritDoc}
             *
             * @return {@inheritDoc}
             */
            @Override
            @NotNull
            public String toString() {
                return name + "[" + type.describe() + "]";
            }
        };
    }

    /**
     * Changes the dynamic representation of a value and reads it back with the type of the value.
     *
     * <p>The type of the input decides, not the type that a rule was created for. Both have the same reference, but the
     * input can hold the raw data of a migration, which does not have to fit the declared type.</p>
     *
     * @param input  the value to change, must not be {@code null}
     * @param ops    the dynamic ops, must not be {@code null}
     * @param change returns the changed data or an error, must not be {@code null}
     * @param <T>    the dynamic type
     * @return the changed value, or empty if it cannot be written, changed, or read back; never {@code null}
     */
    @NotNull
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static <T> Optional<Typed<?>> rewriteDynamic(
            @NotNull final Typed<?> input,
            @NotNull final DynamicOps<T> ops,
            @NotNull final Function<Dynamic<T>, DataResult<? extends Dynamic<?>>> change) {
        final Type type = input.type();
        final DataResult<Dynamic<T>> encoded = input.encode(ops);
        return encoded.flatMap(dynamic -> change.apply(dynamic).flatMap(changed -> (DataResult<Object>) type.read(changed)))
                .<Typed<?>>map(value -> new Typed<>(type, value))
                .result();
    }

    /**
     * Creates a composite fix from multiple rules.
     *
     * @param name  the fix name
     * @param rules the rules to compose
     * @return a composite rule
     */
    @NotNull
    public static TypeRewriteRule composite(@NotNull final String name,
                                            @NotNull final TypeRewriteRule... rules) {
        Preconditions.checkNotNull(name, "name must not be null");
        Preconditions.checkNotNull(rules, "rules must not be null");
        return Rules.seqAll(rules).named(name);
    }

    /**
     * Creates a conditional fix that only applies if a condition is met.
     *
     * @param name      the fix name
     * @param condition the condition predicate
     * @param rule      the rule to apply if condition is true
     * @return a conditional rule
     */
    @NotNull
    public static TypeRewriteRule conditional(@NotNull final String name,
                                              @NotNull final java.util.function.Predicate<Typed<?>> condition,
                                              @NotNull final TypeRewriteRule rule) {
        Preconditions.checkNotNull(name, "name must not be null");
        Preconditions.checkNotNull(condition, "condition must not be null");
        Preconditions.checkNotNull(rule, "rule must not be null");
        final TypeRewriteRule base = new TypeRewriteRule() {
            /**
             * {@inheritDoc}
             *
             * @param type {@inheritDoc}
             * @param input {@inheritDoc}
             * @return {@inheritDoc}
             */
            @NotNull
            @Override
            public Optional<Typed<?>> rewrite(@NotNull final Type<?> type,
                                              @NotNull final Typed<?> input) {
                Preconditions.checkNotNull(type, "type must not be null");
                Preconditions.checkNotNull(input, "input must not be null");
                if (!condition.test(input)) {
                    return Optional.empty();
                }
                return rule.rewrite(type, input);
            }

            /**
             * {@inheritDoc}
             *
             * @return {@inheritDoc}
             */
            @Override
            @NotNull
            public String toString() {
                return name;
            }
        };
        return rule instanceof FieldAwareRule fieldAware
                ? new OperationsRule(base, fieldAware.fieldOperations()) : base;
    }

    /**
     * A rule with the field operations that it performs, for the diagnostics of a migration.
     *
     * @param delegate        the rule that changes the data, must not be {@code null}
     * @param fieldOperations the field operations of the rule, must not be {@code null}
     */
    private record OperationsRule(@NotNull TypeRewriteRule delegate,
                                  @NotNull List<FieldOperation> fieldOperations)
            implements TypeRewriteRule, FieldAwareRule {

        /**
         * Creates the rule.
         *
         * @param delegate        the rule that changes the data, must not be {@code null}
         * @param fieldOperations the field operations of the rule, must not be {@code null}
         * @throws NullPointerException if any argument is {@code null}
         */
        private OperationsRule {
            Preconditions.checkNotNull(delegate, "delegate must not be null");
            Preconditions.checkNotNull(fieldOperations, "fieldOperations must not be null");
            fieldOperations = List.copyOf(fieldOperations);
        }

        /**
         * {@inheritDoc}
         *
         * @param type {@inheritDoc}
         * @param input {@inheritDoc}
         * @return {@inheritDoc}
         */
        @NotNull
        @Override
        public Optional<Typed<?>> rewrite(@NotNull final Type<?> type,
                                          @NotNull final Typed<?> input) {
            return this.delegate.rewrite(type, input);
        }

        /**
         * Returns the name of the rule.
         *
         * @return the name, never {@code null}
         */
        @Override
        @NotNull
        public String toString() {
            return this.delegate.toString();
        }
    }
}
