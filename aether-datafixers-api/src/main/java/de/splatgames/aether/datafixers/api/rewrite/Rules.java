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

package de.splatgames.aether.datafixers.api.rewrite;

import com.google.common.base.Preconditions;
import de.splatgames.aether.datafixers.api.diagnostic.DiagnosticContext;
import de.splatgames.aether.datafixers.api.diagnostic.FieldOperation;
import de.splatgames.aether.datafixers.api.diagnostic.FieldOperationType;
import de.splatgames.aether.datafixers.api.diagnostic.MigrationReport;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.api.optic.Finder;
import de.splatgames.aether.datafixers.api.result.DataResult;
import de.splatgames.aether.datafixers.api.type.Type;
import de.splatgames.aether.datafixers.api.type.Typed;
import de.splatgames.aether.datafixers.api.util.Pair;
import org.jetbrains.annotations.NotNull;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Factory class providing combinators and field-level operations for building
 * {@link TypeRewriteRule} instances.
 *
 * <p>{@code Rules} is the canonical entry point for constructing data migration
 * logic in Aether Datafixers. It exposes a rich, type-safe DSL of small,
 * composable primitives that can be combined into arbitrarily complex
 * transformations. Every factory method here returns a stateless, thread-safe
 * {@link TypeRewriteRule} that can be reused across migrations.</p>
 *
 * <p>Every field-operation method (rename, remove, add, transform, batch
 * variants, path-based variants, and conditionals) returns a rule that
 * implements {@link FieldAwareRule} and carries structured
 * {@link FieldOperation} metadata. When such a rule runs inside a
 * {@link DiagnosticContext}, the
 * resulting {@link MigrationReport
 * MigrationReport} captures exactly which fields were touched and how — not
 * merely <i>that</i> a rule ran. The composition combinators
 * ({@link #seq}, {@link #seqAll}, {@link #choice}, {@link #batch})
 * transparently aggregate this metadata from their children, and every wrapper
 * around one rule ({@link #tryOnce}, {@link #log}, {@code named}, ...) passes it on, so a single
 * composed rule surfaces all of its sub-operations as a unified group.</p>
 *
 * <h2>Combinator Categories</h2>
 *
 * <h3>1. Basic Composition (sequence and choice)</h3>
 * <p>These combinators stitch other rules together. They preserve and aggregate
 * field operation metadata from their children, so a {@code seq} of three
 * field-aware rules surfaces as a single rule whose
 * {@link FieldAwareRule#fieldOperations()} contains all three operations
 * flattened in order.</p>
 * <ul>
 *   <li>{@link #seq(TypeRewriteRule...) seq} — Apply rules in order; all must
 *       succeed. The result of each rule feeds the next (AND semantics).</li>
 *   <li>{@link #seqAll(TypeRewriteRule...) seqAll} — Like {@code seq}, but
 *       failures are tolerated and the next rule receives the previous output
 *       unchanged (forgiving AND).</li>
 *   <li>{@link #choice(TypeRewriteRule...) choice} — First successful rule wins
 *       (OR semantics). Field operations from <i>all</i> alternatives are
 *       aggregated into the metadata, since any of them might match at runtime.</li>
 *   <li>{@link #checkOnce(TypeRewriteRule) checkOnce} — Apply the inner rule a
 *       single time without recursing into the result.</li>
 *   <li>{@link #tryOnce(TypeRewriteRule) tryOnce} — Like {@code checkOnce}, but
 *       silently swallows failures (returns the input unchanged).</li>
 * </ul>
 *
 * <h3>2. Traversal Combinators</h3>
 * <p>These follow the declared {@link Type} of a value and apply a rule to it and
 * to its children, such as the elements of a list type. They do not visit the
 * nested fields of data without a declared structure: in a {@code SchemaDataFix},
 * {@code everywhere(ops, renameField(ops, "a", "b"))} leaves <code>{"c":{"a":2}}</code>
 * unchanged. Use the path-based operations for nested fields. The overloads
 * without {@link DynamicOps} are deprecated, because they cannot visit any child.</p>
 * <ul>
 *   <li>{@link #all(DynamicOps, TypeRewriteRule) all} — Apply the rule to every immediate
 *       child of the current node. All children must succeed.</li>
 *   <li>{@link #one(DynamicOps, TypeRewriteRule) one} — Apply the rule to exactly one
 *       child; succeed as soon as one match is found.</li>
 *   <li>{@link #everywhere(DynamicOps, TypeRewriteRule) everywhere} — Apply the rule at the
 *       current node and recursively at every descendant.</li>
 *   <li>{@link #bottomUp(DynamicOps, TypeRewriteRule) bottomUp} — Recurse first, then apply
 *       the rule on the way back up (leaves before parents).</li>
 *   <li>{@link #topDown(DynamicOps, TypeRewriteRule) topDown} — Apply the rule to the
 *       current node first, then recurse into the result (parents before leaves).</li>
 * </ul>
 *
 * <h3>3. Type Filters and Type-Aware Updates</h3>
 * <ul>
 *   <li>{@link #ifType(Type, TypeRewriteRule) ifType} — Apply the inner rule
 *       only if the current value has the given {@link Type}. For any other type
 *       the rule does not match, which also stops a surrounding {@code seq}.</li>
 *   <li>{@link #transformType(String, Type, Function) transformType} — Apply a
 *       value-level {@code A -> A} transformation to the current value if it has
 *       the given {@link Type}, named for diagnostics. Combine it with
 *       {@code everywhere} to reach the children too.</li>
 *   <li>{@link #updateAt(String, DynamicOps, Finder, Function) updateAt} —
 *       Update the {@link Dynamic} at a position located by a {@link Finder},
 *       leaving everything else intact.</li>
 * </ul>
 *
 * <h3>4. Top-Level Field Operations</h3>
 * <p>These are the most common building blocks. Each operates on a single,
 * top-level field of a {@link Dynamic} map and returns a
 * {@link FieldAwareRule} carrying the corresponding {@link FieldOperation}.</p>
 * <ul>
 *   <li>{@link #renameField(DynamicOps, String, String) renameField} — Rename
 *       a field, preserving its value.</li>
 *   <li>{@link #removeField(DynamicOps, String) removeField} — Drop a field
 *       entirely.</li>
 *   <li>{@link #addField(DynamicOps, String, Dynamic) addField} — Add a field
 *       with a default value, only if it does not already exist.</li>
 *   <li>{@link #transformField(DynamicOps, String, Function) transformField} —
 *       Apply a {@code Dynamic -> Dynamic} function to an existing field.</li>
 *   <li>{@link #setField(DynamicOps, String, Dynamic) setField} — Unconditionally
 *       set a field's value, overwriting any existing value.</li>
 * </ul>
 *
 * <h3>5. Batch Field Operations</h3>
 * <p>Equivalents that operate on many fields at once for performance — useful
 * when migrating dozens of fields in the same step. They return a single rule
 * whose field-operation metadata contains one entry per affected field.</p>
 * <ul>
 *   <li>{@link #renameFields(DynamicOps, Map) renameFields} — Rename many
 *       fields in a single pass, given an old-name → new-name map.</li>
 *   <li>{@link #removeFields(DynamicOps, String...) removeFields} — Remove
 *       multiple fields in a single pass.</li>
 *   <li>{@link #groupFields(DynamicOps, String, String...) groupFields} —
 *       Collapse a set of flat fields into a nested object.</li>
 *   <li>{@link #flattenField(DynamicOps, String) flattenField} — The inverse:
 *       lift the entries of a nested object into the parent.</li>
 *   <li>{@link #moveField(DynamicOps, String, String) moveField} — Relocate a
 *       field (possibly across nesting levels), removing the source.</li>
 *   <li>{@link #copyField(DynamicOps, String, String) copyField} — Like
 *       {@code moveField} but keeps the source intact.</li>
 *   <li>{@link #batch(DynamicOps, Consumer) batch} — Imperative builder for
 *       composing many of the above operations into a single rule with shared
 *       metadata; useful for very large per-step migrations.</li>
 * </ul>
 *
 * <h3>6. Path-Based (Nested) Field Operations</h3>
 * <p>Variants of the top-level operations that accept a dot-notation path
 * (e.g. {@code "position.x"}) for navigating into nested objects. The resulting
 * rule carries a {@link FieldOperation} whose {@code fieldPath} reflects the
 * nested structure. The same rules apply to the paths of {@code moveField} and
 * {@code copyField}:</p>
 * <ul>
 *   <li>A segment of digits is an index if the data has a list there, and a field
 *       name if it has an object. {@code "items.0.id"} means the first item.</li>
 *   <li>Missing parents are created as objects, and so is a parent that is
 *       {@code null}.</li>
 *   <li>A path with an empty segment, such as {@code "a..b"} or {@code "a."}, is an
 *       {@link IllegalArgumentException} when the rule is created.</li>
 * </ul>
 * <p>The operations are:</p>
 * <ul>
 *   <li>{@link #transformFieldAt(DynamicOps, String, Function) transformFieldAt}</li>
 *   <li>{@link #renameFieldAt(DynamicOps, String, String) renameFieldAt}</li>
 *   <li>{@link #removeFieldAt(DynamicOps, String) removeFieldAt}</li>
 *   <li>{@link #addFieldAt(DynamicOps, String, Dynamic) addFieldAt}</li>
 * </ul>
 *
 * <h3>7. Conditional Field Operations</h3>
 * <p>Apply an inner rule only when a field-level condition is satisfied. These
 * are typically composed with the field combinators above to express "migrate
 * X only when Y looks like Z" patterns. The diagnostic metadata records the
 * condition itself as a {@link FieldOperation} of type
 * {@link FieldOperationType#CONDITIONAL}, followed by the operations of the inner
 * rule. The overloads with a function record only the condition.</p>
 * <ul>
 *   <li>{@link #ifFieldExists(DynamicOps, String, TypeRewriteRule) ifFieldExists} —
 *       Apply the inner rule only when a named field is present.</li>
 *   <li>{@link #ifFieldMissing(DynamicOps, String, TypeRewriteRule) ifFieldMissing} —
 *       Apply the inner rule only when a named field is absent.</li>
 *   <li>{@link #ifFieldEquals(DynamicOps, String, Object, TypeRewriteRule) ifFieldEquals} —
 *       Apply the inner rule only when a field equals a given value.</li>
 *   <li>{@link #conditionalTransform(DynamicOps, Predicate, Function) conditionalTransform} —
 *       General-purpose predicate-based transformation for cases the
 *       specialised helpers do not cover.</li>
 * </ul>
 *
 * <h3>8. Escape Hatches and Utilities</h3>
 * <ul>
 *   <li>{@link #dynamicTransform(String, DynamicOps, Function) dynamicTransform} —
 *       Wrap an arbitrary {@code Dynamic -> Dynamic} function as a rule. Use
 *       this when none of the higher-level combinators fits; the resulting
 *       rule does <i>not</i> carry field-operation metadata, so the diagnostic
 *       system reports it as opaque.</li>
 *   <li>{@link #noop() noop} — A rule that returns its input unchanged. Useful
 *       as a placeholder or as the {@code else}-branch of a choice.</li>
 *   <li>{@link #log(String, TypeRewriteRule) log} — Print a message to the
 *       standard output before a rule runs.
 *       {@link #log(String, TypeRewriteRule, Consumer) log} with a consumer sends
 *       the message to the logger of your choice.</li>
 * </ul>
 *
 * <h2>Putting It Together — A Realistic Migration</h2>
 * <pre>{@code
 * // Migrate a player save from v1 to v2:
 * //   - rename "playerName" to "name"
 * //   - drop the legacy "lastSeen" field
 * //   - regroup x/y/z coordinates into a nested "position" object
 * //   - add a default "health" field
 * //   - bump "level" by one — but only if it currently exists
 * //   - all bundled into a single sequence so the diagnostics report
 * //     attributes every change to the migration step.
 * TypeRewriteRule playerV1ToV2 = Rules.seq(
 *     Rules.renameField(GsonOps.INSTANCE, "playerName", "name"),
 *     Rules.removeField(GsonOps.INSTANCE, "lastSeen"),
 *     Rules.groupFields(GsonOps.INSTANCE, "position", "x", "y", "z"),
 *     Rules.addField(GsonOps.INSTANCE, "health",
 *         new Dynamic<>(GsonOps.INSTANCE, GsonOps.INSTANCE.createInt(100))),
 *     Rules.ifFieldExists(GsonOps.INSTANCE, "level",
 *         Rules.transformField(GsonOps.INSTANCE, "level",
 *             d -> d.createInt(d.asInt().result().orElse(0) + 1)))
 * );
 *
 * // When run with a DiagnosticContext, the resulting MigrationReport contains
 * // these FieldOperations in order: RENAME, REMOVE, GROUP, ADD, CONDITIONAL,
 * // and the TRANSFORM inside of the condition.
 * }</pre>
 *
 * <h2>Values That Must Not Get Lost</h2>
 * <p>{@code setField}, {@code set} in a batch, and the functions that you pass to a rule
 * replace a value because you ask for it. Everything else that cannot keep a value, or
 * cannot write one, gives a warning to the context of the migration, see
 * {@link RuleWarnings}.</p>
 * <ul>
 *   <li>A rule that writes a field never replaces a list, a text, a number, or a
 *       boolean by an object, neither at the top level nor in the middle of a
 *       path. The data stays unchanged, {@code moveField} also keeps its source,
 *       and the rule still matches. The value {@code null} counts as empty and
 *       gives way to an object.</li>
 *   <li>If the target of a rename, a group, a move, a copy, or a flattened field
 *       already holds another value, the arriving value takes its place. Only one
 *       of the two can stay, so choose a target name that no old file uses.</li>
 * </ul>
 *
 * <h2>Sequencing vs Choice — Quick Reference</h2>
 * <ul>
 *   <li>{@link #seq} — All rules must succeed (AND-like). The output of each
 *       rule feeds the next.</li>
 *   <li>{@link #seqAll} — Apply all rules, but tolerate individual failures
 *       (forgiving AND). The next rule always sees the previous output.</li>
 *   <li>{@link #choice} — First successful rule wins (OR-like). Subsequent
 *       alternatives are not evaluated.</li>
 * </ul>
 *
 * <h2>Traversal Strategies — Quick Reference</h2>
 * <p>For recursive structures (lists, nested maps, sums of types):</p>
 * <ul>
 *   <li>{@link #topDown} — Apply the rule at the parent first, then recurse
 *       into the result. Use when the migration changes the shape of children
 *       and the parent rule must see the original structure.</li>
 *   <li>{@link #bottomUp} — Recurse into children first, then apply the rule
 *       at the parent. Use when the parent rule needs the already-migrated
 *       children to make a decision.</li>
 *   <li>{@link #everywhere} — Apply at every node, parents and children, in a
 *       single combined pass.</li>
 * </ul>
 *
 * <h2>Custom Rules and the Field-Aware Marker</h2>
 * <p>Rules created via {@link #dynamicTransform} or by hand-implementing
 * {@link TypeRewriteRule} are <i>not</i> field-aware by default — the
 * diagnostic system records them but cannot break them down by field. If you
 * write a custom rule and want diagnostic visibility, also implement
 * {@link FieldAwareRule} and return the operations your rule performs from
 * {@link FieldAwareRule#fieldOperations()}.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>All factory methods return stateless, thread-safe rules. A rule built
 * once at application start can be reused concurrently for any number of
 * migrations. The internal cache of parsed paths is also thread-safe.</p>
 *
 * <h2>Performance Notes</h2>
 * <ul>
 *   <li>Path parsing for {@code *FieldAt} methods is cached, so repeating the
 *       same path across many rules has no per-call cost after the first.</li>
 *   <li>Composition combinators construct flat metadata lists eagerly when the
 *       rule is built, not at apply time, so diagnostic capture imposes
 *       essentially zero overhead per migration.</li>
 *   <li>Prefer the batch variants ({@link #renameFields}, {@link #removeFields},
 *       {@link #batch}) over many individual calls when migrating many fields
 *       in the same step — they avoid repeated map traversals.</li>
 * </ul>
 *
 * @author Erik Pförtner
 * @see TypeRewriteRule
 * @see FieldAwareRule
 * @see FieldOperation
 * @see Finder
 * @see MigrationReport
 * @see DiagnosticContext
 * @since 0.1.0
 */
public final class Rules {

    /**
     * The most values that a rule compares when it writes a field that already holds a value: {@value}.
     *
     * <p>A rule that writes over a field, such as {@code renameField} to a name that is already taken, warns if the
     * old value differs from the new one. It compares the two without recursion and stops after this many values;
     * larger values count as different, and the rule warns.</p>
     *
     * @since 1.0.0
     */
    public static final int MAX_COMPARED_VALUES = 10_000;

    /**
     * Private constructor to prevent instantiation. This class is a static factory and should not be instantiated.
     */
    private Rules() {
        throw new UnsupportedOperationException("Rules is a static factory class and cannot be instantiated");
    }

    /**
     * Creates a sequence of rules that are applied in order (strict AND composition).
     *
     * <p>All rules in the sequence must match for the combined rule to succeed.
     * If any rule returns empty, the entire sequence fails immediately. This is useful when you have a pipeline of
     * transformations that must all complete.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * TypeRewriteRule migration = Rules.seq(
     *     Rules.renameField(ops, "playerName", "name"),
     *     Rules.addField(ops, "version", defaultVersion),
     *     Rules.transformField(ops, "health", d -> d.createInt(d.asInt().orElse(100)))
     * );
     *
     * // All three rules must succeed
     * Typed<?> result = migration.apply(playerData);
     * }</pre>
     *
     * <h4>Field-Level Diagnostics</h4>
     * <p>If any child rules implement {@link FieldAwareRule}, the composed rule
     * aggregates their {@link FieldOperation} metadata. This allows the diagnostic system to report which fields are
     * affected even through compositions.</p>
     *
     * @param rules the rules to apply in sequence; if empty, returns identity rule
     * @return a composed rule requiring all rules to match, never {@code null}
     * @throws NullPointerException if {@code rules} or any element is {@code null}
     */
    @NotNull
    public static TypeRewriteRule seq(@NotNull final TypeRewriteRule... rules) {
        Preconditions.checkNotNull(rules, "rules must not be null");
        checkElements(rules);
        if (rules.length == 0) {
            return TypeRewriteRule.identity();
        }
        if (rules.length == 1) {
            return rules[0];
        }
        final String ruleName = "seq(" + Arrays.toString(rules) + ")";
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
                Typed<?> current = input;
                for (final TypeRewriteRule rule : rules) {
                    final Optional<Typed<?>> result = rule.rewrite(current.type(), current);
                    if (result.isEmpty()) {
                        return Optional.empty();
                    }
                    current = result.get();
                }
                return Optional.of(current);
            }

            /**
             * {@inheritDoc}
             *
             * @return {@inheritDoc}
             */
            @Override
            @NotNull
            public String toString() {
                return ruleName;
            }
        };
        final List<FieldOperation> aggregated = collectFieldOperations(rules);
        if (!aggregated.isEmpty()) {
            return withFieldOps(base, aggregated, ruleName);
        }
        return base;
    }

    /**
     * Creates a sequence of rules that applies all rules, ignoring non-matching ones.
     *
     * <p>Unlike {@link #seq}, this combinator continues even when rules don't match.
     * Each rule is tried against the current result, and non-matching rules are simply skipped. The final result is
     * always returned (never empty).</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * // Apply multiple optional fixes
     * TypeRewriteRule migration = Rules.seqAll(
     *     Rules.renameField(ops, "oldName", "newName"),    // May not match
     *     Rules.removeField(ops, "deprecated"),            // May not match
     *     Rules.transformField(ops, "version", v -> v.createInt(2))
     * );
     *
     * // Always succeeds, applies whatever rules match
     * Typed<?> result = migration.apply(data);
     * }</pre>
     *
     * <h4>Field-Level Diagnostics</h4>
     * <p>If any child rules implement {@link FieldAwareRule}, the composed rule
     * aggregates their {@link FieldOperation} metadata for diagnostic reporting.</p>
     *
     * @param rules the rules to try in sequence; non-matching rules are skipped
     * @return a composed rule that always succeeds, never {@code null}
     * @throws NullPointerException if {@code rules} or any element is {@code null}
     */
    @NotNull
    public static TypeRewriteRule seqAll(@NotNull final TypeRewriteRule... rules) {
        Preconditions.checkNotNull(rules, "rules must not be null");
        checkElements(rules);
        final String ruleName = "seqAll(" + Arrays.toString(rules) + ")";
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
                Typed<?> current = input;
                for (final TypeRewriteRule rule : rules) {
                    current = rule.rewrite(current.type(), current).orElse(current);
                }
                return Optional.of(current);
            }

            /**
             * {@inheritDoc}
             *
             * @return {@inheritDoc}
             */
            @Override
            @NotNull
            public String toString() {
                return ruleName;
            }
        };
        final List<FieldOperation> aggregated = collectFieldOperations(rules);
        if (!aggregated.isEmpty()) {
            return withFieldOps(base, aggregated, ruleName);
        }
        return base;
    }

    /**
     * Creates a rule that tries each rule in order until one succeeds (OR composition).
     *
     * <p>The choice combinator implements "first match wins" semantics. Rules are
     * tried in order, and the first rule that returns a non-empty result is used. If no rule matches, the combined rule
     * returns empty.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * // Handle different data versions
     * TypeRewriteRule versionFix = Rules.choice(
     *     TypeRewriteRule.forType("v1_fix", v1Type, this::migrateV1),
     *     TypeRewriteRule.forType("v2_fix", v2Type, this::migrateV2),
     *     TypeRewriteRule.forType("v3_fix", v3Type, this::migrateV3)
     * );
     *
     * // Tries v1, then v2, then v3 - uses first match
     * Typed<?> result = versionFix.apply(data);
     * }</pre>
     *
     * <h4>Field-Level Diagnostics</h4>
     * <p>If any child rules implement {@link FieldAwareRule}, the composed rule
     * aggregates their {@link FieldOperation} metadata from all alternatives, since any one of them may match at
     * runtime.</p>
     *
     * @param rules the rules to try in order; first match wins
     * @return a composed rule that uses the first matching rule, never {@code null}
     * @throws NullPointerException if {@code rules} or any element is {@code null}
     */
    @NotNull
    public static TypeRewriteRule choice(@NotNull final TypeRewriteRule... rules) {
        Preconditions.checkNotNull(rules, "rules must not be null");
        checkElements(rules);
        final String ruleName = "choice(" + Arrays.toString(rules) + ")";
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
                for (final TypeRewriteRule rule : rules) {
                    final Optional<Typed<?>> result = rule.rewrite(type, input);
                    if (result.isPresent()) {
                        return result;
                    }
                }
                return Optional.empty();
            }

            /**
             * {@inheritDoc}
             *
             * @return {@inheritDoc}
             */
            @Override
            @NotNull
            public String toString() {
                return ruleName;
            }
        };
        final List<FieldOperation> aggregated = collectFieldOperations(rules);
        if (!aggregated.isEmpty()) {
            return withFieldOps(base, aggregated, ruleName);
        }
        return base;
    }

    /**
     * Creates a rule that requires the wrapped rule to match exactly once.
     *
     * <p>This is a strict wrapper that passes through the rule's result unchanged.
     * It serves as documentation and a point for adding validation in the future. The rule fails (returns empty) if the
     * wrapped rule doesn't match.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * TypeRewriteRule criticalFix = Rules.checkOnce(
     *     TypeRewriteRule.forType("fix", playerType, this::migratePlayer)
     * );
     *
     * // Fails if the rule doesn't match - no silent pass-through
     * Optional<Typed<?>> result = criticalFix.rewrite(type, data);
     * }</pre>
     *
     * @param rule the rule that must succeed, must not be {@code null}
     * @return a rule requiring the wrapped rule to match, never {@code null}
     * @throws NullPointerException if {@code rule} is {@code null}
     */
    @NotNull
    public static TypeRewriteRule checkOnce(@NotNull final TypeRewriteRule rule) {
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
                return "checkOnce(" + rule + ")";
            }
        };
        return withOperationsOf(base, base.toString(), rule);
    }

    /**
     * Creates a rule that tries to apply another rule, returning the input unchanged on failure.
     *
     * <p>This is a convenience wrapper equivalent to {@code rule.orKeep()}. It makes
     * any rule "optional" - if it matches, its result is used; if not, the input passes through unchanged. The
     * resulting rule always succeeds.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * TypeRewriteRule optionalFix = Rules.tryOnce(
     *     TypeRewriteRule.forType("fix", oldType, this::migrate)
     * );
     *
     * // Always succeeds - applies fix if type matches, otherwise no-op
     * Typed<?> result = optionalFix.apply(anyData);
     * }</pre>
     *
     * @param rule the rule to try, must not be {@code null}
     * @return a rule that always succeeds, never {@code null}
     * @throws NullPointerException if {@code rule} is {@code null}
     */
    @NotNull
    public static TypeRewriteRule tryOnce(@NotNull final TypeRewriteRule rule) {
        Preconditions.checkNotNull(rule, "rule must not be null");
        return rule.orKeep();
    }

    /**
     * Creates a rule that applies a rule to all immediate children.
     *
     * <p>This combinator iterates over all child values of a typed value and
     * applies the given rule to each. If all children are successfully transformed, the result is reconstructed with
     * the new children. If any child transformation fails, the entire operation fails.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * // Double all integer values in a list
     * Type<List<Integer>> listType = Type.list(Type.INT);
     * Typed<List<Integer>> typedList = new Typed<>(listType, List.of(1, 2, 3));
     *
     * TypeRewriteRule doubleRule = Rules.transformType("double", Type.INT, n -> n * 2);
     * TypeRewriteRule allDouble = Rules.all(GsonOps.INSTANCE, doubleRule);
     *
     * Optional<Typed<?>> result = allDouble.rewrite(listType, typedList);
     * // result contains [2, 4, 6]
     * }</pre>
     *
     * @param ops  the dynamic operations for encoding/decoding children
     * @param rule the rule to apply to each child
     * @param <T>  the dynamic type
     * @return a rule that applies the given rule to all children, never {@code null}
     * @throws NullPointerException if any argument is {@code null}
     */
    @NotNull
    public static <T> TypeRewriteRule all(@NotNull final DynamicOps<T> ops,
                                          @NotNull final TypeRewriteRule rule) {
        Preconditions.checkNotNull(ops, "ops must not be null");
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
            @SuppressWarnings({"unchecked", "rawtypes"})
            public Optional<Typed<?>> rewrite(@NotNull final Type<?> type,
                                              @NotNull final Typed<?> input) {
                Preconditions.checkNotNull(type, "type must not be null");
                Preconditions.checkNotNull(input, "input must not be null");
                final DataResult<List<Typed<?>>> childrenResult = input.children(ops);
                if (childrenResult.isError()) {
                    return Optional.empty();
                }

                final List<Typed<?>> children = childrenResult.result().orElse(List.of());
                if (children.isEmpty()) {
                    // No children - return input unchanged
                    return Optional.of(input);
                }

                // Apply rule to all children
                final List<Typed<?>> newChildren = new java.util.ArrayList<>();
                for (final Typed<?> child : children) {
                    final Optional<Typed<?>> transformed = rule.rewrite(child.type(), child);
                    if (transformed.isEmpty()) {
                        return Optional.empty(); // All must succeed
                    }
                    newChildren.add(transformed.get());
                }

                // Reconstruct with new children
                final DataResult<Typed<?>> reconstructed = (DataResult<Typed<?>>) (DataResult)
                        input.withChildren(ops, newChildren);
                return reconstructed.result();
            }

            /**
             * {@inheritDoc}
             *
             * @return {@inheritDoc}
             */
            @Override
            @NotNull
            public String toString() {
                return "all(" + rule + ")";
            }
        };
        return withOperationsOf(base, base.toString(), rule);
    }

    /**
     * Creates a rule that applies a rule to all immediate children (without DynamicOps).
     *
     * <p>This is a convenience overload that returns a no-op rule, as child traversal
     * requires DynamicOps for encoding/decoding. Use {@link #all(DynamicOps, TypeRewriteRule)} for actual child
     * traversal.</p>
     *
     * @param rule the rule to apply to children
     * @return a rule that does nothing (no children without DynamicOps), never {@code null}
     * @deprecated Use {@link #all(DynamicOps, TypeRewriteRule)} for actual child traversal
     */
    @Deprecated
    @NotNull
    public static TypeRewriteRule all(@NotNull final TypeRewriteRule rule) {
        Preconditions.checkNotNull(rule, "rule must not be null");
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
                // Without DynamicOps, we cannot traverse children
                return Optional.of(input);
            }

            /**
             * {@inheritDoc}
             *
             * @return {@inheritDoc}
             */
            @Override
            @NotNull
            public String toString() {
                return "all(" + rule + ")";
            }
        };
    }

    /**
     * Creates a rule that applies a rule to the first matching child.
     *
     * <p>This combinator iterates over child values and applies the rule to each
     * until one succeeds. The successful transformation is used and remaining children keep their original values. If
     * no child matches, the operation fails.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * // Transform the first string child found
     * TypeRewriteRule upperRule = Rules.transformType("upper", Type.STRING, String::toUpperCase);
     * TypeRewriteRule oneUpper = Rules.one(GsonOps.INSTANCE, upperRule);
     *
     * // Only the first matching child is transformed
     * }</pre>
     *
     * @param ops  the dynamic operations for encoding/decoding children
     * @param rule the rule to apply
     * @param <T>  the dynamic type
     * @return a rule that applies to the first matching child, never {@code null}
     * @throws NullPointerException if any argument is {@code null}
     */
    @NotNull
    public static <T> TypeRewriteRule one(@NotNull final DynamicOps<T> ops,
                                          @NotNull final TypeRewriteRule rule) {
        Preconditions.checkNotNull(ops, "ops must not be null");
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
            @SuppressWarnings({"unchecked", "rawtypes"})
            public Optional<Typed<?>> rewrite(@NotNull final Type<?> type,
                                              @NotNull final Typed<?> input) {
                Preconditions.checkNotNull(type, "type must not be null");
                Preconditions.checkNotNull(input, "input must not be null");
                final DataResult<List<Typed<?>>> childrenResult = input.children(ops);
                if (childrenResult.isError()) {
                    return Optional.empty();
                }

                final List<Typed<?>> children = childrenResult.result().orElse(List.of());
                if (children.isEmpty()) {
                    return Optional.empty(); // No children to match
                }

                // Try to apply rule to each child, stop at first success
                final List<Typed<?>> newChildren = new java.util.ArrayList<>(children);
                boolean matched = false;
                for (int i = 0; i < children.size(); i++) {
                    final Typed<?> child = children.get(i);
                    final Optional<Typed<?>> transformed = rule.rewrite(child.type(), child);
                    if (transformed.isPresent()) {
                        newChildren.set(i, transformed.get());
                        matched = true;
                        break; // Stop at first match
                    }
                }

                if (!matched) {
                    return Optional.empty();
                }

                // Reconstruct with new children
                final DataResult<Typed<?>> reconstructed = (DataResult<Typed<?>>) (DataResult)
                        input.withChildren(ops, newChildren);
                return reconstructed.result();
            }

            /**
             * {@inheritDoc}
             *
             * @return {@inheritDoc}
             */
            @Override
            @NotNull
            public String toString() {
                return "one(" + rule + ")";
            }
        };
        return withOperationsOf(base, base.toString(), rule);
    }

    /**
     * Creates a rule that applies a rule to the first matching child (without DynamicOps).
     *
     * @param rule the rule to apply
     * @return a rule that always fails (no children without DynamicOps), never {@code null}
     * @deprecated Use {@link #one(DynamicOps, TypeRewriteRule)} for actual child traversal
     */
    @Deprecated
    @NotNull
    public static TypeRewriteRule one(@NotNull final TypeRewriteRule rule) {
        Preconditions.checkNotNull(rule, "rule must not be null");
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
                // Without DynamicOps, we cannot traverse children
                return Optional.empty();
            }

            /**
             * {@inheritDoc}
             *
             * @return {@inheritDoc}
             */
            @Override
            @NotNull
            public String toString() {
                return "one(" + rule + ")";
            }
        };
    }

    /**
     * Creates a rule that recursively applies a rule everywhere in a structure.
     *
     * <p>This combinator applies the rule to the current node, then recursively
     * applies {@code everywhere(rule)} to each child. The rule is applied at every level of the structure. If the rule
     * doesn't match at a particular node, traversal continues to children.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * // Uppercase all strings in a nested structure
     * TypeRewriteRule upperRule = Rules.transformType("upper", Type.STRING, String::toUpperCase);
     * TypeRewriteRule everywhereUpper = Rules.everywhere(GsonOps.INSTANCE, upperRule);
     *
     * // All strings at all levels will be uppercased
     * }</pre>
     *
     * @param ops  the dynamic operations for encoding/decoding
     * @param rule the rule to apply recursively
     * @param <T>  the dynamic type
     * @return a recursive rule, never {@code null}
     * @throws NullPointerException if any argument is {@code null}
     */
    @NotNull
    public static <T> TypeRewriteRule everywhere(@NotNull final DynamicOps<T> ops,
                                                 @NotNull final TypeRewriteRule rule) {
        Preconditions.checkNotNull(ops, "ops must not be null");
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
            @SuppressWarnings({"unchecked", "rawtypes"})
            public Optional<Typed<?>> rewrite(@NotNull final Type<?> type,
                                              @NotNull final Typed<?> input) {
                Preconditions.checkNotNull(type, "type must not be null");
                Preconditions.checkNotNull(input, "input must not be null");
                // Apply rule to self (continue even if it doesn't match)
                Typed<?> current = rule.rewrite(type, input).orElse(input);

                // Get children
                final DataResult<List<Typed<?>>> childrenResult = current.children(ops);
                if (childrenResult.isError()) {
                    return Optional.of(current);
                }

                final List<Typed<?>> children = childrenResult.result().orElse(List.of());
                if (children.isEmpty()) {
                    return Optional.of(current);
                }

                // Recursively apply everywhere to all children
                final List<Typed<?>> newChildren = new java.util.ArrayList<>();
                for (final Typed<?> child : children) {
                    // Recursively call everywhere on each child
                    final Optional<Typed<?>> transformed = this.rewrite(child.type(), child);
                    newChildren.add(transformed.orElse(child));
                }

                // Reconstruct with new children
                final DataResult<Typed<?>> reconstructed = (DataResult<Typed<?>>) (DataResult)
                        current.withChildren(ops, newChildren);
                return reconstructed.result().or(() -> Optional.of(current));
            }

            /**
             * {@inheritDoc}
             *
             * @return {@inheritDoc}
             */
            @Override
            @NotNull
            public String toString() {
                return "everywhere(" + rule + ")";
            }
        };
        return withOperationsOf(base, base.toString(), rule);
    }

    /**
     * Creates a rule that recursively applies a rule everywhere (without DynamicOps).
     *
     * @param rule the rule to apply recursively
     * @return a rule that applies to self only (no child traversal without DynamicOps)
     * @deprecated Use {@link #everywhere(DynamicOps, TypeRewriteRule)} for actual recursive traversal
     */
    @Deprecated
    @NotNull
    public static TypeRewriteRule everywhere(@NotNull final TypeRewriteRule rule) {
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
                // Without DynamicOps, just apply to self
                return Optional.of(rule.rewrite(type, input).orElse(input));
            }

            /**
             * {@inheritDoc}
             *
             * @return {@inheritDoc}
             */
            @Override
            @NotNull
            public String toString() {
                return "everywhere(" + rule + ")";
            }
        };
        return withOperationsOf(base, base.toString(), rule);
    }

    /**
     * Creates a rule that applies a rule bottom-up (children first, then parent).
     *
     * <p>This combinator first recursively applies itself to all children,
     * then applies the rule to the parent node. This is useful when the parent transformation depends on child values
     * being already transformed.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * // Process leaves before branches
     * TypeRewriteRule processRule = Rules.transformType("process", someType, this::process);
     * TypeRewriteRule bottomUpProcess = Rules.bottomUp(GsonOps.INSTANCE, processRule);
     *
     * // Children are processed before their parents
     * }</pre>
     *
     * @param ops  the dynamic operations for encoding/decoding
     * @param rule the rule to apply
     * @param <T>  the dynamic type
     * @return a bottom-up rule, never {@code null}
     * @throws NullPointerException if any argument is {@code null}
     */
    @NotNull
    public static <T> TypeRewriteRule bottomUp(@NotNull final DynamicOps<T> ops,
                                               @NotNull final TypeRewriteRule rule) {
        Preconditions.checkNotNull(ops, "ops must not be null");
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
            @SuppressWarnings({"unchecked", "rawtypes"})
            public Optional<Typed<?>> rewrite(@NotNull final Type<?> type,
                                              @NotNull final Typed<?> input) {
                Preconditions.checkNotNull(type, "type must not be null");
                Preconditions.checkNotNull(input, "input must not be null");
                // First, recursively apply to children
                Typed<?> current = input;

                final DataResult<List<Typed<?>>> childrenResult = current.children(ops);
                if (childrenResult.result().isPresent()) {
                    final List<Typed<?>> children = childrenResult.result().get();
                    if (!children.isEmpty()) {
                        // Recursively apply bottomUp to all children
                        final List<Typed<?>> newChildren = new java.util.ArrayList<>();
                        for (final Typed<?> child : children) {
                            final Optional<Typed<?>> transformed = this.rewrite(child.type(), child);
                            newChildren.add(transformed.orElse(child));
                        }

                        // Reconstruct with new children
                        final DataResult<Typed<?>> reconstructed = (DataResult<Typed<?>>) (DataResult)
                                current.withChildren(ops, newChildren);
                        current = reconstructed.result().orElse(current);
                    }
                }

                // Then apply rule to self
                return Optional.of(rule.rewrite(current.type(), current).orElse(current));
            }

            /**
             * {@inheritDoc}
             *
             * @return {@inheritDoc}
             */
            @Override
            @NotNull
            public String toString() {
                return "bottomUp(" + rule + ")";
            }
        };
        return withOperationsOf(base, base.toString(), rule);
    }

    /**
     * Creates a rule that applies a rule bottom-up (without DynamicOps).
     *
     * @param rule the rule to apply
     * @return a rule that applies to self only (no child traversal without DynamicOps)
     * @deprecated Use {@link #bottomUp(DynamicOps, TypeRewriteRule)} for actual bottom-up traversal
     */
    @Deprecated
    @NotNull
    public static TypeRewriteRule bottomUp(@NotNull final TypeRewriteRule rule) {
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
                // Without DynamicOps, just apply to self
                return Optional.of(rule.rewrite(type, input).orElse(input));
            }

            /**
             * {@inheritDoc}
             *
             * @return {@inheritDoc}
             */
            @Override
            @NotNull
            public String toString() {
                return "bottomUp(" + rule + ")";
            }
        };
        return withOperationsOf(base, base.toString(), rule);
    }

    /**
     * Creates a rule that applies a rule top-down (parent first, then children).
     *
     * <p>This combinator first applies the rule to the parent node,
     * then recursively applies itself to all children. This is useful when child transformations depend on the parent
     * being already transformed.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * // Process parent before children
     * TypeRewriteRule processRule = Rules.transformType("process", someType, this::process);
     * TypeRewriteRule topDownProcess = Rules.topDown(GsonOps.INSTANCE, processRule);
     *
     * // Parents are processed before their children
     * }</pre>
     *
     * @param ops  the dynamic operations for encoding/decoding
     * @param rule the rule to apply
     * @param <T>  the dynamic type
     * @return a top-down rule, never {@code null}
     * @throws NullPointerException if any argument is {@code null}
     */
    @NotNull
    public static <T> TypeRewriteRule topDown(@NotNull final DynamicOps<T> ops,
                                              @NotNull final TypeRewriteRule rule) {
        Preconditions.checkNotNull(ops, "ops must not be null");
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
            @SuppressWarnings({"unchecked", "rawtypes"})
            public Optional<Typed<?>> rewrite(@NotNull final Type<?> type,
                                              @NotNull final Typed<?> input) {
                Preconditions.checkNotNull(type, "type must not be null");
                Preconditions.checkNotNull(input, "input must not be null");
                // First, apply rule to self
                Typed<?> current = rule.rewrite(type, input).orElse(input);

                // Then recursively apply to children
                final DataResult<List<Typed<?>>> childrenResult = current.children(ops);
                if (childrenResult.result().isEmpty()) {
                    return Optional.of(current);
                }

                final List<Typed<?>> children = childrenResult.result().get();
                if (children.isEmpty()) {
                    return Optional.of(current);
                }

                // Recursively apply topDown to all children
                final List<Typed<?>> newChildren = new java.util.ArrayList<>();
                for (final Typed<?> child : children) {
                    final Optional<Typed<?>> transformed = this.rewrite(child.type(), child);
                    newChildren.add(transformed.orElse(child));
                }

                // Reconstruct with new children
                final DataResult<Typed<?>> reconstructed = (DataResult<Typed<?>>) (DataResult)
                        current.withChildren(ops, newChildren);
                return reconstructed.result().or(() -> Optional.of(current));
            }

            /**
             * {@inheritDoc}
             *
             * @return {@inheritDoc}
             */
            @Override
            @NotNull
            public String toString() {
                return "topDown(" + rule + ")";
            }
        };
        return withOperationsOf(base, base.toString(), rule);
    }

    /**
     * Creates a rule that applies a rule top-down (without DynamicOps).
     *
     * @param rule the rule to apply
     * @return a rule that applies to self only (no child traversal without DynamicOps)
     * @deprecated Use {@link #topDown(DynamicOps, TypeRewriteRule)} for actual top-down traversal
     */
    @Deprecated
    @NotNull
    public static TypeRewriteRule topDown(@NotNull final TypeRewriteRule rule) {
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
                // Without DynamicOps, just apply to self
                return Optional.of(rule.rewrite(type, input).orElse(input));
            }

            /**
             * {@inheritDoc}
             *
             * @return {@inheritDoc}
             */
            @Override
            @NotNull
            public String toString() {
                return "topDown(" + rule + ")";
            }
        };
        return withOperationsOf(base, base.toString(), rule);
    }

    /**
     * Creates a rule that only applies to a specific type.
     *
     * <p>For a value of any other type, the rule does not match.</p>
     *
     * @param targetType the type to match
     * @param rule       the rule to apply
     * @return a filtered rule
     */
    @NotNull
    public static TypeRewriteRule ifType(@NotNull final Type<?> targetType,
                                         @NotNull final TypeRewriteRule rule) {
        Preconditions.checkNotNull(targetType, "targetType must not be null");
        Preconditions.checkNotNull(rule, "rule must not be null");
        return rule.ifType(targetType);
    }

    /**
     * Creates a rule that transforms a value of a specific type.
     *
     * <p>The rule looks only at the value that it is applied to. For a value of any other type, it does not match.</p>
     *
     * @param name        the rule name
     * @param type        the type to transform
     * @param transformer the transformation
     * @param <A>         the value type
     * @return a type-specific rule
     */
    @NotNull
    public static <A> TypeRewriteRule transformType(@NotNull final String name,
                                                    @NotNull final Type<A> type,
                                                    @NotNull final Function<A, A> transformer) {
        Preconditions.checkNotNull(name, "name must not be null");
        Preconditions.checkNotNull(type, "type must not be null");
        Preconditions.checkNotNull(transformer, "transformer must not be null");
        return TypeRewriteRule.forType(name, type, transformer);
    }

    /**
     * Creates a rule that transforms the dynamic representation at a specific path.
     *
     * @param <T>     the dynamic type
     * @param name    the rule name
     * @param ops     the dynamic ops
     * @param finder  the finder to locate the target
     * @param updater the update function
     * @return a rule that updates at a path
     */
    @NotNull
    public static <T> TypeRewriteRule updateAt(@NotNull final String name,
                                               @NotNull final DynamicOps<T> ops,
                                               @NotNull final Finder<?> finder,
                                               @NotNull final Function<Dynamic<?>, Dynamic<?>> updater) {
        Preconditions.checkNotNull(name, "name must not be null");
        Preconditions.checkNotNull(ops, "ops must not be null");
        Preconditions.checkNotNull(finder, "finder must not be null");
        Preconditions.checkNotNull(updater, "updater must not be null");
        return new TypeRewriteRule() {
            /**
             * {@inheritDoc}
             *
             * @param type {@inheritDoc}
             * @param input {@inheritDoc}
             * @return {@inheritDoc}
             */
            @Override
            @NotNull
            @SuppressWarnings({"unchecked", "rawtypes"})
            public Optional<Typed<?>> rewrite(@NotNull final Type<?> type,
                                                       @NotNull final Typed<?> input) {
                Preconditions.checkNotNull(type, "type must not be null");
                Preconditions.checkNotNull(input, "input must not be null");
                final DataResult<Typed<?>> updateResult = (DataResult<Typed<?>>) (DataResult) input.updateAt(ops, finder, updater);
                return updateResult.result();
            }

            /**
             * {@inheritDoc}
             *
             * @return {@inheritDoc}
             */
            @Override
            @NotNull
            public String toString() {
                return name + "[" + finder.id() + "]";
            }
        };
    }

    /**
     * Creates a rule that renames a field in the data structure.
     *
     * <p>This rule encodes the typed value to dynamic form, renames the field
     * if present, and decodes back. If the old field doesn't exist, the data is returned unchanged.</p>
     *
     * <p>If the new name already holds another value, that value is replaced and lost, and a
     * {@linkplain RuleWarnings warning} names the field.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * // Rename "playerName" to "name" in player data
     * TypeRewriteRule renameRule = Rules.renameField(
     *     GsonOps.INSTANCE,
     *     "playerName",
     *     "name"
     * );
     *
     * // Input:  {"playerName": "Alice", "age": 30}
     * // Output: {"name": "Alice", "age": 30}
     * }</pre>
     *
     * @param <T>     the underlying data format type (e.g., JsonElement)
     * @param ops     the dynamic operations for the data format, must not be {@code null}
     * @param oldName the current field name to rename, must not be {@code null}
     * @param newName the new field name, must not be {@code null}
     * @return a rule that renames the field, never {@code null}
     * @throws NullPointerException if any argument is {@code null}
     */
    @NotNull
    public static <T> TypeRewriteRule renameField(@NotNull final DynamicOps<T> ops,
                                                  @NotNull final String oldName,
                                                  @NotNull final String newName) {
        Preconditions.checkNotNull(ops, "ops must not be null");
        Preconditions.checkNotNull(oldName, "oldName must not be null");
        Preconditions.checkNotNull(newName, "newName must not be null");
        final String ruleName = "renameField(" + oldName + " -> " + newName + ")";
        final TypeRewriteRule base = new TypeRewriteRule() {
            /**
             * {@inheritDoc}
             *
             * @param type {@inheritDoc}
             * @param input {@inheritDoc}
             * @return {@inheritDoc}
             */
            @Override
            @NotNull
            @SuppressWarnings({"unchecked", "rawtypes"})
            public Optional<Typed<?>> rewrite(@NotNull final Type<?> type,
                                                       @NotNull final Typed<?> input) {
                Preconditions.checkNotNull(type, "type must not be null");
                Preconditions.checkNotNull(input, "input must not be null");
                final DataResult<Dynamic<T>> encodeResult = input.encode(ops);
                return encodeResult.flatMap(dynamic -> {
                    final Dynamic<T> updated = FieldWrites.rename(ruleName, dynamic, oldName, newName);
                    final Type rawType = input.type();
                    return rawType.read(updated);
                }).map(newValue -> new Typed<>((Type) input.type(), newValue)).result();
            }

            /**
             * {@inheritDoc}
             *
             * @return {@inheritDoc}
             */
            @Override
            @NotNull
            public String toString() {
                return ruleName;
            }
        };
        return withFieldOps(base, List.of(FieldOperation.rename(oldName, newName)), ruleName);
    }

    /**
     * Creates a rule that removes a field from the data structure.
     *
     * <p>This rule encodes the typed value to dynamic form, removes the specified
     * field if present, and decodes back. Useful for cleaning up deprecated fields during migration.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * // Remove deprecated "legacyScore" field
     * TypeRewriteRule removeRule = Rules.removeField(
     *     GsonOps.INSTANCE,
     *     "legacyScore"
     * );
     *
     * // Input:  {"name": "Alice", "legacyScore": 100, "score": 150}
     * // Output: {"name": "Alice", "score": 150}
     * }</pre>
     *
     * @param <T>       the underlying data format type (e.g., JsonElement)
     * @param ops       the dynamic operations for the data format, must not be {@code null}
     * @param fieldName the name of the field to remove, must not be {@code null}
     * @return a rule that removes the field, never {@code null}
     * @throws NullPointerException if any argument is {@code null}
     */
    @NotNull
    public static <T> TypeRewriteRule removeField(@NotNull final DynamicOps<T> ops,
                                                  @NotNull final String fieldName) {
        Preconditions.checkNotNull(ops, "ops must not be null");
        Preconditions.checkNotNull(fieldName, "fieldName must not be null");
        final String ruleName = "removeField(" + fieldName + ")";
        final TypeRewriteRule base = new TypeRewriteRule() {
            /**
             * {@inheritDoc}
             *
             * @param type {@inheritDoc}
             * @param input {@inheritDoc}
             * @return {@inheritDoc}
             */
            @Override
            @NotNull
            @SuppressWarnings({"unchecked", "rawtypes"})
            public Optional<Typed<?>> rewrite(@NotNull final Type<?> type,
                                                       @NotNull final Typed<?> input) {
                Preconditions.checkNotNull(type, "type must not be null");
                Preconditions.checkNotNull(input, "input must not be null");
                final DataResult<Dynamic<T>> encodeResult = input.encode(ops);
                return encodeResult.flatMap(dynamic -> {
                    final Dynamic<T> updated = dynamic.remove(fieldName);
                    final Type rawType = input.type();
                    return rawType.read(updated);
                }).map(newValue -> new Typed<>((Type) input.type(), newValue)).result();
            }

            /**
             * {@inheritDoc}
             *
             * @return {@inheritDoc}
             */
            @Override
            @NotNull
            public String toString() {
                return ruleName;
            }
        };
        return withFieldOps(base, List.of(FieldOperation.remove(fieldName)), ruleName);
    }

    /**
     * Creates a rule that adds a field with a default value if it doesn't exist.
     *
     * <p>This rule encodes the typed value to dynamic form, adds the field with
     * the default value only if the field doesn't already exist, and decodes back. Existing field values are
     * preserved.</p>
     *
     * <p>Data that is neither an object nor {@code null} stays unchanged, and a {@linkplain RuleWarnings warning} says
     * so.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * // Add "version" field with default value 1
     * TypeRewriteRule addRule = Rules.addField(
     *     GsonOps.INSTANCE,
     *     "version",
     *     new Dynamic<>(GsonOps.INSTANCE, new JsonPrimitive(1))
     * );
     *
     * // Input:  {"name": "Alice"}
     * // Output: {"name": "Alice", "version": 1}
     *
     * // If field exists, it's unchanged:
     * // Input:  {"name": "Alice", "version": 2}
     * // Output: {"name": "Alice", "version": 2}
     * }</pre>
     *
     * @param <T>          the underlying data format type (e.g., JsonElement)
     * @param ops          the dynamic operations for the data format, must not be {@code null}
     * @param fieldName    the name of the field to add, must not be {@code null}
     * @param defaultValue the default value for the field, must not be {@code null}
     * @return a rule that adds the field with a default value, never {@code null}
     * @throws NullPointerException if any argument is {@code null}
     */
    @NotNull
    public static <T> TypeRewriteRule addField(@NotNull final DynamicOps<T> ops,
                                               @NotNull final String fieldName,
                                               @NotNull final Dynamic<T> defaultValue) {
        Preconditions.checkNotNull(ops, "ops must not be null");
        Preconditions.checkNotNull(fieldName, "fieldName must not be null");
        Preconditions.checkNotNull(defaultValue, "defaultValue must not be null");
        final String ruleName = "addField(" + fieldName + ")";
        final TypeRewriteRule base = new TypeRewriteRule() {
            /**
             * {@inheritDoc}
             *
             * @param type {@inheritDoc}
             * @param input {@inheritDoc}
             * @return {@inheritDoc}
             */
            @Override
            @NotNull
            @SuppressWarnings({"unchecked", "rawtypes"})
            public Optional<Typed<?>> rewrite(@NotNull final Type<?> type,
                                                       @NotNull final Typed<?> input) {
                Preconditions.checkNotNull(type, "type must not be null");
                Preconditions.checkNotNull(input, "input must not be null");
                final DataResult<Dynamic<T>> encodeResult = input.encode(ops);
                return encodeResult.flatMap(dynamic -> {
                    final Dynamic<T> updated;
                    // Only add if field doesn't exist and the data can take fields
                    if (dynamic.get(fieldName) != null || !FieldWrites.accepts(ruleName, dynamic)) {
                        updated = dynamic;
                    } else {
                        updated = dynamic.set(fieldName, defaultValue);
                    }
                    final Type rawType = input.type();
                    return rawType.read(updated);
                }).map(newValue -> new Typed<>((Type) input.type(), newValue)).result();
            }

            /**
             * {@inheritDoc}
             *
             * @return {@inheritDoc}
             */
            @Override
            @NotNull
            public String toString() {
                return ruleName;
            }
        };
        return withFieldOps(base, List.of(FieldOperation.add(fieldName)), ruleName);
    }

    /**
     * Creates a rule that transforms the value of a specific field.
     *
     * <p>This rule uses a {@link Finder} to locate the field and applies the
     * transformation function to its value. The transformation is only applied if the field exists.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * // Double the value of the "score" field
     * TypeRewriteRule transformRule = Rules.transformField(
     *     GsonOps.INSTANCE,
     *     "score",
     *     d -> d.createInt(d.asInt().orElse(0) * 2)
     * );
     *
     * // Input:  {"name": "Alice", "score": 50}
     * // Output: {"name": "Alice", "score": 100}
     *
     * // Convert string level to integer
     * TypeRewriteRule levelFix = Rules.transformField(
     *     GsonOps.INSTANCE,
     *     "level",
     *     d -> d.createInt(Integer.parseInt(d.asString().orElse("1")))
     * );
     * }</pre>
     *
     * @param <T>       the underlying data format type (e.g., JsonElement)
     * @param ops       the dynamic operations for the data format, must not be {@code null}
     * @param fieldName the name of the field to transform, must not be {@code null}
     * @param transform the function to transform the field's value, must not be {@code null}
     * @return a rule that transforms the field value, never {@code null}
     * @throws NullPointerException if any argument is {@code null}
     */
    @NotNull
    public static <T> TypeRewriteRule transformField(@NotNull final DynamicOps<T> ops,
                                                     @NotNull final String fieldName,
                                                     @NotNull final Function<Dynamic<?>, Dynamic<?>> transform) {
        Preconditions.checkNotNull(ops, "ops must not be null");
        Preconditions.checkNotNull(fieldName, "fieldName must not be null");
        Preconditions.checkNotNull(transform, "transform must not be null");
        final String ruleName = "transformField(" + fieldName + ")";
        final TypeRewriteRule base = updateAt(ruleName, ops, Finder.field(fieldName), transform);
        return withFieldOps(base, List.of(FieldOperation.transform(fieldName)), ruleName);
    }

    /**
     * Creates a rule that applies multiple field operations in a single pass.
     *
     * <p>This is significantly more efficient than chaining multiple individual rules
     * (e.g., via {@link #seq}) because it performs all operations in a single encode/decode cycle instead of one cycle
     * per operation.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * // Instead of 4 encode/decode cycles:
     * // Rules.seq(
     * //     Rules.renameField(ops, "playerName", "name"),
     * //     Rules.renameField(ops, "xp", "experience"),
     * //     Rules.removeField(ops, "deprecated"),
     * //     Rules.addField(ops, "version", defaultVersion)
     * // )
     *
     * // Use batch for just 1 encode/decode cycle:
     * TypeRewriteRule batchRule = Rules.batch(GsonOps.INSTANCE, b -> b
     *     .rename("playerName", "name")
     *     .rename("xp", "experience")
     *     .remove("deprecated")
     *     .set("version", d -> d.createInt(2))
     * );
     * }</pre>
     *
     * <h4>Field-Level Diagnostics</h4>
     * <p>The returned rule implements {@link FieldAwareRule} with field operation
     * metadata derived from the batch operations (rename, remove, set, transform, addIfMissing).</p>
     *
     * @param <T>     the underlying data format type (e.g., JsonElement)
     * @param ops     the dynamic operations for the data format, must not be {@code null}
     * @param builder a consumer that configures the batch operations, must not be {@code null}
     * @return a rule that applies all operations in a single pass, never {@code null}
     * @throws NullPointerException if any argument is {@code null}
     * @see BatchTransform
     * @since 0.2.0
     */
    @NotNull
    public static <T> TypeRewriteRule batch(@NotNull final DynamicOps<T> ops,
                                            @NotNull final Consumer<BatchTransform<T>> builder) {
        Preconditions.checkNotNull(ops, "ops must not be null");
        Preconditions.checkNotNull(builder, "builder must not be null");

        final BatchTransform<T> batch = new BatchTransform<>(ops);
        builder.accept(batch);

        if (batch.isEmpty()) {
            return TypeRewriteRule.identity();
        }

        final String ruleName = "batch[" + batch.size() + " ops]";
        final TypeRewriteRule base = dynamicTransform(ruleName, ops, dynamic -> {
            @SuppressWarnings("unchecked") final Dynamic<T> typedDynamic = (Dynamic<T>) dynamic;
            return batch.apply(typedDynamic);
        });
        final List<FieldOperation> fieldOps = batch.diagnosticFieldOperations();
        if (!fieldOps.isEmpty()) {
            return withFieldOps(base, fieldOps, ruleName);
        }
        return base;
    }

    /**
     * Creates a rule that applies a custom transformation function to the dynamic representation.
     *
     * <p>This is the general-purpose combinator for custom transformations. It encodes the
     * typed value to dynamic form, applies the transformation function, and decodes back. Use this when the built-in
     * combinators don't cover your use case.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * // Compute a level field from experience
     * TypeRewriteRule computeLevel = Rules.dynamicTransform(
     *     "computeLevel",
     *     GsonOps.INSTANCE,
     *     dynamic -> withLevel(dynamic)
     * );
     *
     * // A type parameter lets the method create values for the same data
     * static <D> Dynamic<D> withLevel(Dynamic<D> player) {
     *     Dynamic<D> experience = player.get("experience");
     *     int xp = experience == null ? 0 : experience.asInt().orElse(0);
     *     int level = Math.max(1, (int) Math.sqrt(xp / 100.0));
     *     return player.set("level", player.createInt(level));
     * }
     * }</pre>
     *
     * @param <T>       the underlying data format type (e.g., JsonElement)
     * @param name      a descriptive name for debugging and logging, must not be {@code null}
     * @param ops       the dynamic operations for the data format, must not be {@code null}
     * @param transform the transformation function to apply, must not be {@code null}
     * @return a rule that applies the custom transformation, never {@code null}
     * @throws NullPointerException if any argument is {@code null}
     * @since 0.2.0
     */
    @NotNull
    public static <T> TypeRewriteRule dynamicTransform(@NotNull final String name,
                                                       @NotNull final DynamicOps<T> ops,
                                                       @NotNull final Function<Dynamic<?>, Dynamic<?>> transform) {
        Preconditions.checkNotNull(name, "name must not be null");
        Preconditions.checkNotNull(ops, "ops must not be null");
        Preconditions.checkNotNull(transform, "transform must not be null");

        return new TypeRewriteRule() {
            /**
             * {@inheritDoc}
             *
             * @param type {@inheritDoc}
             * @param input {@inheritDoc}
             * @return {@inheritDoc}
             */
            @Override
            @NotNull
            @SuppressWarnings({"unchecked", "rawtypes"})
            public Optional<Typed<?>> rewrite(@NotNull final Type<?> type,
                                              @NotNull final Typed<?> input) {
                Preconditions.checkNotNull(type, "type must not be null");
                Preconditions.checkNotNull(input, "input must not be null");
                return input.encode(ops).flatMap(dynamic -> {
                    final Dynamic<?> transformed = transform.apply(dynamic);
                    final Type rawType = input.type();
                    return rawType.read(transformed);
                }).map(value -> new Typed<>((Type) input.type(), value)).result();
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
     * Creates a rule that sets a field to a value, regardless of whether it exists.
     *
     * <p>Unlike {@link #addField} which only adds the field if it doesn't exist,
     * this method always sets the field to the specified value, overwriting any existing value.</p>
     *
     * <p>Data that is neither an object nor {@code null} stays unchanged, and a {@linkplain RuleWarnings warning} says
     * so.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * // Always set version to 2
     * TypeRewriteRule setVersion = Rules.setField(
     *     GsonOps.INSTANCE,
     *     "version",
     *     new Dynamic<>(GsonOps.INSTANCE, new JsonPrimitive(2))
     * );
     *
     * // Input:  {"name": "Alice", "version": 1}
     * // Output: {"name": "Alice", "version": 2}
     * }</pre>
     *
     * @param <T>       the underlying data format type (e.g., JsonElement)
     * @param ops       the dynamic operations for the data format, must not be {@code null}
     * @param fieldName the name of the field to set, must not be {@code null}
     * @param value     the value to set, must not be {@code null}
     * @return a rule that sets the field, never {@code null}
     * @throws NullPointerException if any argument is {@code null}
     * @since 0.2.0
     */
    @NotNull
    public static <T> TypeRewriteRule setField(@NotNull final DynamicOps<T> ops,
                                               @NotNull final String fieldName,
                                               @NotNull final Dynamic<T> value) {
        Preconditions.checkNotNull(ops, "ops must not be null");
        Preconditions.checkNotNull(fieldName, "fieldName must not be null");
        Preconditions.checkNotNull(value, "value must not be null");
        final String ruleName = "setField(" + fieldName + ")";
        final TypeRewriteRule base = new TypeRewriteRule() {
            /**
             * {@inheritDoc}
             *
             * @param type {@inheritDoc}
             * @param input {@inheritDoc}
             * @return {@inheritDoc}
             */
            @Override
            @NotNull
            @SuppressWarnings({"unchecked", "rawtypes"})
            public Optional<Typed<?>> rewrite(@NotNull final Type<?> type,
                                                       @NotNull final Typed<?> input) {
                Preconditions.checkNotNull(type, "type must not be null");
                Preconditions.checkNotNull(input, "input must not be null");
                final DataResult<Dynamic<T>> encodeResult = input.encode(ops);
                return encodeResult.flatMap(dynamic -> {
                    final Dynamic<T> updated = FieldWrites.accepts(ruleName, dynamic)
                            ? dynamic.set(fieldName, value) : dynamic;
                    final Type rawType = input.type();
                    return rawType.read(updated);
                }).map(newValue -> new Typed<>((Type) input.type(), newValue)).result();
            }

            /**
             * {@inheritDoc}
             *
             * @return {@inheritDoc}
             */
            @Override
            @NotNull
            public String toString() {
                return ruleName;
            }
        };
        return withFieldOps(base, List.of(FieldOperation.set(fieldName)), ruleName);
    }

    /**
     * Creates a rule that renames multiple fields in a single pass.
     *
     * <p>This is more efficient than chaining multiple {@link #renameField} calls
     * as it processes all renames in a single encode/decode cycle.</p>
     *
     * <p>If a new name already holds another value, that value is replaced and lost, and a
     * {@linkplain RuleWarnings warning} names the field.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * // Rename multiple fields at once
     * TypeRewriteRule renames = Rules.renameFields(
     *     GsonOps.INSTANCE,
     *     Map.of(
     *         "playerName", "name",
     *         "xp", "experience",
     *         "oldHealth", "health"
     *     )
     * );
     *
     * // Input:  {"playerName": "Steve", "xp": 1500, "oldHealth": 20}
     * // Output: {"name": "Steve", "experience": 1500, "health": 20}
     * }</pre>
     *
     * @param <T>     the underlying data format type (e.g., JsonElement)
     * @param ops     the dynamic operations for the data format, must not be {@code null}
     * @param renames a map from old field names to new field names, must not be {@code null}
     * @return a rule that renames all specified fields, never {@code null}
     * @throws NullPointerException if any argument is {@code null}
     * @since 0.2.0
     */
    @NotNull
    public static <T> TypeRewriteRule renameFields(@NotNull final DynamicOps<T> ops,
                                                   @NotNull final java.util.Map<String, String> renames) {
        Preconditions.checkNotNull(ops, "ops must not be null");
        Preconditions.checkNotNull(renames, "renames must not be null");

        if (renames.isEmpty()) {
            return TypeRewriteRule.identity();
        }

        final String ruleName = "renameFields(" + renames + ")";
        final TypeRewriteRule base = new TypeRewriteRule() {
            /**
             * {@inheritDoc}
             *
             * @param type {@inheritDoc}
             * @param input {@inheritDoc}
             * @return {@inheritDoc}
             */
            @Override
            @NotNull
            @SuppressWarnings({"unchecked", "rawtypes"})
            public Optional<Typed<?>> rewrite(@NotNull final Type<?> type,
                                                       @NotNull final Typed<?> input) {
                Preconditions.checkNotNull(type, "type must not be null");
                Preconditions.checkNotNull(input, "input must not be null");
                final DataResult<Dynamic<T>> encodeResult = input.encode(ops);
                return encodeResult.flatMap(dynamic -> {
                    Dynamic<T> current = dynamic;
                    for (final var entry : renames.entrySet()) {
                        current = FieldWrites.rename(ruleName, current, entry.getKey(), entry.getValue());
                    }
                    final Type rawType = input.type();
                    return rawType.read(current);
                }).map(newValue -> new Typed<>((Type) input.type(), newValue)).result();
            }

            /**
             * {@inheritDoc}
             *
             * @return {@inheritDoc}
             */
            @Override
            @NotNull
            public String toString() {
                return ruleName;
            }
        };
        final List<FieldOperation> fieldOps = renames.entrySet().stream()
                .map(e -> FieldOperation.rename(e.getKey(), e.getValue()))
                .toList();
        return withFieldOps(base, fieldOps, ruleName);
    }

    /**
     * Creates a rule that removes multiple fields in a single pass.
     *
     * <p>This is more efficient than chaining multiple {@link #removeField} calls
     * as it processes all removals in a single encode/decode cycle.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * // Remove deprecated fields
     * TypeRewriteRule cleanup = Rules.removeFields(
     *     GsonOps.INSTANCE,
     *     "deprecated1", "deprecated2", "legacyField"
     * );
     *
     * // Input:  {"name": "Alice", "deprecated1": true, "deprecated2": "old", "legacyField": 42}
     * // Output: {"name": "Alice"}
     * }</pre>
     *
     * @param <T>        the underlying data format type (e.g., JsonElement)
     * @param ops        the dynamic operations for the data format, must not be {@code null}
     * @param fieldNames the names of the fields to remove, must not be {@code null}
     * @return a rule that removes all specified fields, never {@code null}
     * @throws NullPointerException if any argument is {@code null}
     * @since 0.2.0
     */
    @NotNull
    public static <T> TypeRewriteRule removeFields(@NotNull final DynamicOps<T> ops,
                                                   @NotNull final String... fieldNames) {
        Preconditions.checkNotNull(ops, "ops must not be null");
        Preconditions.checkNotNull(fieldNames, "fieldNames must not be null");

        if (fieldNames.length == 0) {
            return TypeRewriteRule.identity();
        }

        final String ruleName = "removeFields(" + Arrays.toString(fieldNames) + ")";
        final TypeRewriteRule base = new TypeRewriteRule() {
            /**
             * {@inheritDoc}
             *
             * @param type {@inheritDoc}
             * @param input {@inheritDoc}
             * @return {@inheritDoc}
             */
            @Override
            @NotNull
            @SuppressWarnings({"unchecked", "rawtypes"})
            public Optional<Typed<?>> rewrite(@NotNull final Type<?> type,
                                                       @NotNull final Typed<?> input) {
                Preconditions.checkNotNull(type, "type must not be null");
                Preconditions.checkNotNull(input, "input must not be null");
                final DataResult<Dynamic<T>> encodeResult = input.encode(ops);
                return encodeResult.flatMap(dynamic -> {
                    Dynamic<T> current = dynamic;
                    for (final String fieldName : fieldNames) {
                        current = current.remove(fieldName);
                    }
                    final Type rawType = input.type();
                    return rawType.read(current);
                }).map(newValue -> new Typed<>((Type) input.type(), newValue)).result();
            }

            /**
             * {@inheritDoc}
             *
             * @return {@inheritDoc}
             */
            @Override
            @NotNull
            public String toString() {
                return ruleName;
            }
        };
        final List<FieldOperation> fieldOps = Arrays.stream(fieldNames)
                .map(FieldOperation::remove)
                .toList();
        return withFieldOps(base, fieldOps, ruleName);
    }

    /**
     * Creates a rule that groups multiple fields into a nested object.
     *
     * <p>This is useful when restructuring flat data into nested structures.
     * The source fields are removed from the root and placed into a new nested object with the specified name.</p>
     *
     * <ul>
     *   <li>If none of the source fields is present, the data stays unchanged, and no empty object appears. So a second
     *       run does not change grouped data, as long as the target is not one of the source fields. If it is, as in
     *       {@code groupFields(ops, "a", "a", "b")}, each run nests the data once more:
     *       {@code {"a":1,"b":2}} becomes {@code {"a":{"a":1,"b":2}}}, and then {@code {"a":{"a":{"a":1,"b":2}}}}.</li>
     *   <li>If some of them are missing, the new object holds only the others.</li>
     *   <li>If the target already holds another value, the new object replaces it, and a
     *       {@linkplain RuleWarnings warning} names the field. A target that is itself one of the source fields moves
     *       into the new object.</li>
     * </ul>
     *
     * <p>Data that is neither an object nor {@code null} stays unchanged, and a {@linkplain RuleWarnings warning} says
     * so.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * // Group coordinates into a position object
     * TypeRewriteRule groupPosition = Rules.groupFields(
     *     GsonOps.INSTANCE,
     *     "position",
     *     "x", "y", "z"
     * );
     *
     * // Input:  {"name": "Steve", "x": 100.5, "y": 64.0, "z": -200.25}
     * // Output: {"name": "Steve", "position": {"x": 100.5, "y": 64.0, "z": -200.25}}
     * }</pre>
     *
     * @param <T>          the underlying data format type (e.g., JsonElement)
     * @param ops          the dynamic operations for the data format, must not be {@code null}
     * @param targetField  the name of the new nested object, must not be {@code null}
     * @param sourceFields the fields to group into the new object, must not be {@code null}
     * @return a rule that groups the specified fields, never {@code null}
     * @throws NullPointerException if any argument is {@code null}
     * @since 0.2.0
     */
    @NotNull
    public static <T> TypeRewriteRule groupFields(@NotNull final DynamicOps<T> ops,
                                                  @NotNull final String targetField,
                                                  @NotNull final String... sourceFields) {
        Preconditions.checkNotNull(ops, "ops must not be null");
        Preconditions.checkNotNull(targetField, "targetField must not be null");
        Preconditions.checkNotNull(sourceFields, "sourceFields must not be null");

        if (sourceFields.length == 0) {
            return TypeRewriteRule.identity();
        }

        final String ruleName = "groupFields(" + targetField + ")";
        final TypeRewriteRule base = dynamicTransform(ruleName, ops, dynamic -> {
            @SuppressWarnings("unchecked")
            Dynamic<T> typedDynamic = (Dynamic<T>) dynamic;

            if (!FieldWrites.accepts(ruleName, typedDynamic)) {
                return dynamic;
            }

            // Create the nested object with the source fields
            boolean found = false;
            Dynamic<T> nested = typedDynamic.emptyMap();
            for (final String fieldName : sourceFields) {
                final Dynamic<T> value = typedDynamic.get(fieldName);
                if (value != null) {
                    nested = nested.set(fieldName, value);
                    found = true;
                }
            }
            if (!found) {
                return dynamic; // Nothing to group, so no empty object appears
            }

            // Remove source fields and add the nested object
            Dynamic<T> result = typedDynamic;
            for (final String fieldName : sourceFields) {
                result = result.remove(fieldName);
            }
            // A target that is one of the sources is already gone here, because it moved into the new object
            FieldWrites.warnIfReplaced(ruleName, targetField, result.get(targetField), nested);
            return result.set(targetField, nested);
        });
        return withFieldOps(base, List.of(FieldOperation.group(targetField, sourceFields)), ruleName);
    }

    /**
     * Creates a rule that flattens a nested object's fields to the root level.
     *
     * <p>This is the inverse of {@link #groupFields}. All fields from the nested
     * object are moved to the root level, and the nested object itself is removed.</p>
     *
     * <p>A nested field replaces a root field of the same name. If the two values differ, a
     * {@linkplain RuleWarnings warning} names the field.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * // Flatten position object to root
     * TypeRewriteRule flattenPosition = Rules.flattenField(
     *     GsonOps.INSTANCE,
     *     "position"
     * );
     *
     * // Input:  {"name": "Steve", "position": {"x": 100.5, "y": 64.0, "z": -200.25}}
     * // Output: {"name": "Steve", "x": 100.5, "y": 64.0, "z": -200.25}
     * }</pre>
     *
     * @param <T>       the underlying data format type (e.g., JsonElement)
     * @param ops       the dynamic operations for the data format, must not be {@code null}
     * @param fieldName the name of the nested object to flatten, must not be {@code null}
     * @return a rule that flattens the nested object, never {@code null}
     * @throws NullPointerException if any argument is {@code null}
     * @since 0.2.0
     */
    @NotNull
    public static <T> TypeRewriteRule flattenField(@NotNull final DynamicOps<T> ops,
                                                   @NotNull final String fieldName) {
        Preconditions.checkNotNull(ops, "ops must not be null");
        Preconditions.checkNotNull(fieldName, "fieldName must not be null");

        final String ruleName = "flattenField(" + fieldName + ")";
        final TypeRewriteRule base = dynamicTransform(ruleName, ops, dynamic -> {
            @SuppressWarnings("unchecked")
            Dynamic<T> typedDynamic = (Dynamic<T>) dynamic;

            final Dynamic<T> nested = typedDynamic.get(fieldName);
            if (nested == null || !nested.isMap()) {
                return dynamic; // No nested object to flatten
            }

            // Get all entries from the nested object
            final var entriesResult = nested.asMapStream();
            if (entriesResult.isError()) {
                return dynamic;
            }

            // Remove the nested object and add its fields to root
            final Dynamic<T> result = typedDynamic.remove(fieldName);
            final var entries = entriesResult.result().orElse(java.util.stream.Stream.empty()).toList();
            final List<Pair<T, T>> fields = new ArrayList<>(entries.size());
            for (final var entry : entries) {
                final Dynamic<?> keyDynamic = entry.first();
                final Dynamic<T> value = entry.second();
                if (keyDynamic == null || value == null) {
                    continue;
                }
                final String key = keyDynamic.asString().result().orElse(null);
                if (key == null) {
                    RuleWarnings.warn(ruleName + ": a field whose name is no text was left out and is lost");
                    continue;
                }
                FieldWrites.warnIfReplaced(ruleName, key, result.get(key), value);
                fields.add(Pair.of(ops.createString(key), value.value()));
            }
            // One merge for all fields: a set per field would copy the growing map once per field
            final DataResult<T> merged = ops.mergeToMap(result.value(), ops.createMap(fields.stream()));
            if (merged.isSuccess()) {
                return new Dynamic<>(ops, merged.result().orElseThrow());
            }
            Dynamic<T> stepwise = result;
            for (final Pair<T, T> field : fields) {
                // Both halves were built just above from values that are not null
                final T name = Objects.requireNonNull(field.first(), "field name");
                final T fieldValue = Objects.requireNonNull(field.second(), "field value");
                stepwise = stepwise.set(ops.getStringValue(name).result().orElseThrow(),
                        new Dynamic<>(ops, fieldValue));
            }
            return stepwise;
        });
        return withFieldOps(base, List.of(FieldOperation.flatten(fieldName)), ruleName);
    }

    /**
     * Creates a rule that moves a field from one location to another.
     *
     * <p>The source field is removed and its value is placed at the target location.
     * Both source and target support dot-notation for nested paths.</p>
     *
     * <p>On a list, a segment of digits is an index; everywhere else it is a field name.</p>
     *
     * <p>The value is taken out first, and the target path describes the data without it, so the value always ends
     * at the target path:</p>
     * <ul>
     *   <li>If both paths name an entry of the same list, the entry changes its place and nothing is replaced. Moving
     *       {@code l.0} to {@code l.1} turns {@code {"l": [1, 2, 3]}} into {@code {"l": [2, 1, 3]}}, and {@code l.2}
     *       to {@code l.0} turns it into {@code {"l": [3, 1, 2]}}. The last index of the list moves the entry to the
     *       end. An index that the list does not have, such as {@code l.3} here, adds nothing.</li>
     *   <li>If the target leads into a later entry of the list that the source comes from, that entry has moved one
     *       index forward. Moving {@code l.0} to {@code l.1.x} turns {@code {"l": [1, {}, {}]}} into
     *       {@code {"l": [{}, {"x": 1}]}}.</li>
     *   <li>Between two different lists, the value replaces the target entry like any other value at the
     *       target.</li>
     * </ul>
     *
     * <p>A value on the way to the target that is neither an object nor a list entry is never replaced, and an index
     * outside of a list adds nothing. In these cases the data stays unchanged, the source included, and a
     * {@linkplain RuleWarnings warning} says so. Missing parents, and parents that are {@code null}, become objects.</p>
     *
     * <p>A target below its own source is the exception: the value is wrapped, whatever it is, and nothing is lost. So
     * moving {@code a} to {@code a.b} turns {@code {"a": 7}} into {@code {"a": {"b": 7}}}, and
     * {@code {"a": {"x": 1}}} into {@code {"a": {"b": {"x": 1}}}}. All segments after the source are field names
     * then.</p>
     *
     * <p>If the target already holds another value, that value is replaced and lost, and a
     * {@linkplain RuleWarnings warning} names the field. An entry that changes its place inside its list replaces
     * nothing.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * // Move flat field into nested object
     * TypeRewriteRule moveX = Rules.moveField(
     *     GsonOps.INSTANCE,
     *     "x",
     *     "position.x"
     * );
     *
     * // Input:  {"name": "Steve", "x": 100.5, "position": {"y": 64.0}}
     * // Output: {"name": "Steve", "position": {"x": 100.5, "y": 64.0}}
     * }</pre>
     *
     * @param <T>        the underlying data format type (e.g., JsonElement)
     * @param ops        the dynamic operations for the data format, must not be {@code null}
     * @param sourcePath the path to the source field (dot-notation), must not be {@code null}
     * @param targetPath the path to the target field (dot-notation), must not be {@code null}
     * @return a rule that moves the field, never {@code null}
     * @throws NullPointerException     if any argument is {@code null}
     * @throws IllegalArgumentException if one of the paths has an empty segment
     * @since 0.2.0
     */
    @NotNull
    public static <T> TypeRewriteRule moveField(@NotNull final DynamicOps<T> ops,
                                                @NotNull final String sourcePath,
                                                @NotNull final String targetPath) {
        Preconditions.checkNotNull(ops, "ops must not be null");
        Preconditions.checkNotNull(sourcePath, "sourcePath must not be null");
        Preconditions.checkNotNull(targetPath, "targetPath must not be null");

        final DataPath source = DataPath.parse(sourcePath);
        final DataPath target = DataPath.parse(targetPath);

        final String ruleName = "moveField(" + sourcePath + " -> " + targetPath + ")";
        final TypeRewriteRule base = dynamicTransform(ruleName, ops,
                dynamic -> source.move(ruleName, dynamic, target));
        return withFieldOps(base, List.of(FieldOperation.move(sourcePath, targetPath)), ruleName);
    }

    /**
     * Creates a rule that copies a field from one location to another.
     *
     * <p>Unlike {@link #moveField}, this preserves the original field.
     * Both source and target support dot-notation for nested paths.</p>
     *
     * <p>On a list, a segment of digits is an index; everywhere else it is a field name.</p>
     *
     * <p>A value on the way to the target that is neither an object nor a list entry is never replaced, and an index
     * outside of a list adds nothing. In these cases the data stays unchanged, and a {@linkplain RuleWarnings warning}
     * says so. Missing parents, and parents that are {@code null}, become objects.</p>
     *
     * <p>If the target already holds another value, that value is replaced and lost, and a
     * {@linkplain RuleWarnings warning} names the field.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * // Copy name to displayName
     * TypeRewriteRule copyName = Rules.copyField(
     *     GsonOps.INSTANCE,
     *     "name",
     *     "displayName"
     * );
     *
     * // Input:  {"name": "Steve", "level": 10}
     * // Output: {"name": "Steve", "displayName": "Steve", "level": 10}
     * }</pre>
     *
     * @param <T>        the underlying data format type (e.g., JsonElement)
     * @param ops        the dynamic operations for the data format, must not be {@code null}
     * @param sourcePath the path to the source field (dot-notation), must not be {@code null}
     * @param targetPath the path to the target field (dot-notation), must not be {@code null}
     * @return a rule that copies the field, never {@code null}
     * @throws NullPointerException     if any argument is {@code null}
     * @throws IllegalArgumentException if one of the paths has an empty segment
     * @since 0.2.0
     */
    @NotNull
    public static <T> TypeRewriteRule copyField(@NotNull final DynamicOps<T> ops,
                                                @NotNull final String sourcePath,
                                                @NotNull final String targetPath) {
        Preconditions.checkNotNull(ops, "ops must not be null");
        Preconditions.checkNotNull(sourcePath, "sourcePath must not be null");
        Preconditions.checkNotNull(targetPath, "targetPath must not be null");

        final DataPath source = DataPath.parse(sourcePath);
        final DataPath target = DataPath.parse(targetPath);

        final String ruleName = "copyField(" + sourcePath + " -> " + targetPath + ")";
        final TypeRewriteRule base = dynamicTransform(ruleName, ops, dynamic -> {
            final Dynamic<?> value = source.get(dynamic);
            if (value == null || !target.accepts(ruleName, dynamic)) {
                return dynamic; // Nothing to copy, or no place for it
            }

            FieldWrites.warnIfReplaced(ruleName, targetPath, target.get(dynamic), value);
            return target.set(dynamic, value);
        });
        return withFieldOps(base, List.of(FieldOperation.copy(sourcePath, targetPath)), ruleName);
    }

    /**
     * Creates a rule that transforms a field at a nested path.
     *
     * <p>This is {@link #transformField} for a nested field, given by its path in dot-notation.</p>
     *
     * <p>On a list, a segment of digits is an index; everywhere else it is a field name. If the path does not lead
     * to a value, nothing changes.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * // Double the x coordinate in position
     * TypeRewriteRule doubleX = Rules.transformFieldAt(
     *     GsonOps.INSTANCE,
     *     "position.x",
     *     d -> d.createDouble(d.asDouble().result().orElse(0.0) * 2)
     * );
     *
     * // Input:  {"position": {"x": 100.0, "y": 64.0}}
     * // Output: {"position": {"x": 200.0, "y": 64.0}}
     * }</pre>
     *
     * @param <T>       the underlying data format type (e.g., JsonElement)
     * @param ops       the dynamic operations for the data format, must not be {@code null}
     * @param path      the dot-notation path to the field, must not be {@code null}
     * @param transform the transformation function, must not be {@code null}
     * @return a rule that transforms the nested field, never {@code null}
     * @throws NullPointerException     if any argument is {@code null}
     * @throws IllegalArgumentException if the path has an empty segment
     * @since 0.2.0
     */
    @NotNull
    public static <T> TypeRewriteRule transformFieldAt(@NotNull final DynamicOps<T> ops,
                                                       @NotNull final String path,
                                                       @NotNull final Function<Dynamic<?>, Dynamic<?>> transform) {
        Preconditions.checkNotNull(ops, "ops must not be null");
        Preconditions.checkNotNull(path, "path must not be null");
        Preconditions.checkNotNull(transform, "transform must not be null");

        final DataPath target = DataPath.parse(path);
        final String ruleName = "transformFieldAt(" + path + ")";
        final TypeRewriteRule base = dynamicTransform(ruleName, ops, dynamic -> {
            final Dynamic<?> value = target.get(dynamic);
            return value == null ? dynamic : target.set(dynamic, transform.apply(value));
        });
        return withFieldOps(base, List.of(FieldOperation.transformPath(path)), ruleName);
    }

    /**
     * Creates a rule that renames a field at a nested path.
     *
     * <p>Only the last segment of the path is renamed. The parent path remains unchanged.</p>
     *
     * <p>On a list, a segment of digits is an index; everywhere else it is a field name. List entries have no name,
     * so a path that ends in an index changes nothing.</p>
     *
     * <p>If the new name already holds another value, that value is replaced and lost, and a
     * {@linkplain RuleWarnings warning} names the field.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * // Rename position.posX to position.x
     * TypeRewriteRule renameX = Rules.renameFieldAt(
     *     GsonOps.INSTANCE,
     *     "position.posX",
     *     "x"
     * );
     *
     * // Input:  {"position": {"posX": 100.0, "y": 64.0}}
     * // Output: {"position": {"x": 100.0, "y": 64.0}}
     * }</pre>
     *
     * @param <T>     the underlying data format type (e.g., JsonElement)
     * @param ops     the dynamic operations for the data format, must not be {@code null}
     * @param path    the dot-notation path to the field to rename, must not be {@code null}
     * @param newName the new name for the field (just the name, not a path), must not be {@code null}
     * @return a rule that renames the nested field, never {@code null}
     * @throws NullPointerException     if any argument is {@code null}
     * @throws IllegalArgumentException if the path has an empty segment
     * @since 0.2.0
     */
    @NotNull
    public static <T> TypeRewriteRule renameFieldAt(@NotNull final DynamicOps<T> ops,
                                                    @NotNull final String path,
                                                    @NotNull final String newName) {
        Preconditions.checkNotNull(ops, "ops must not be null");
        Preconditions.checkNotNull(path, "path must not be null");
        Preconditions.checkNotNull(newName, "newName must not be null");

        DataPath.parse(path); // Reject an empty segment before the path is split
        final int lastDot = path.lastIndexOf('.');
        if (lastDot == -1) {
            // Simple case: no nesting
            return renameField(ops, path, newName);
        }

        // Build parent path using substring (faster than split + join)
        final String parentPath = path.substring(0, lastDot);
        final String oldName = path.substring(lastDot + 1);
        final DataPath parentAt = DataPath.parse(parentPath);

        final String ruleName = "renameFieldAt(" + path + " -> " + newName + ")";
        final TypeRewriteRule base = dynamicTransform(ruleName, ops, dynamic -> {
            final Dynamic<?> parent = parentAt.get(dynamic);
            if (parent == null || parent.get(oldName) == null) {
                return dynamic;
            }
            return parentAt.set(dynamic, FieldWrites.rename(ruleName, parent, oldName, newName));
        });
        return withFieldOps(base, List.of(FieldOperation.renamePath(path, newName)), ruleName);
    }

    /**
     * Creates a rule that removes a field at a nested path.
     *
     * <p>On a list, a segment of digits is an index; everywhere else it is a field name. So {@code "items.0"}
     * removes the first entry of the list {@code items}. If the path does not lead to a value, nothing changes.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * // Remove deprecated nested field
     * TypeRewriteRule removeDeprecated = Rules.removeFieldAt(
     *     GsonOps.INSTANCE,
     *     "metadata.deprecated"
     * );
     *
     * // Input:  {"data": "value", "metadata": {"deprecated": true, "version": 1}}
     * // Output: {"data": "value", "metadata": {"version": 1}}
     * }</pre>
     *
     * @param <T>  the underlying data format type (e.g., JsonElement)
     * @param ops  the dynamic operations for the data format, must not be {@code null}
     * @param path the dot-notation path to the field to remove, must not be {@code null}
     * @return a rule that removes the nested field, never {@code null}
     * @throws NullPointerException     if any argument is {@code null}
     * @throws IllegalArgumentException if the path has an empty segment
     * @since 0.2.0
     */
    @NotNull
    public static <T> TypeRewriteRule removeFieldAt(@NotNull final DynamicOps<T> ops,
                                                    @NotNull final String path) {
        Preconditions.checkNotNull(ops, "ops must not be null");
        Preconditions.checkNotNull(path, "path must not be null");

        final DataPath target = DataPath.parse(path);
        final String ruleName = "removeFieldAt(" + path + ")";
        final TypeRewriteRule base = dynamicTransform(ruleName, ops, target::remove);
        return withFieldOps(base, List.of(FieldOperation.removePath(path)), ruleName);
    }

    /**
     * Creates a rule that adds a field at a nested path if it doesn't exist.
     *
     * <p>On a list, a segment of digits is an index; everywhere else it is a field name. So {@code "items.0.y"}
     * adds {@code y} to the first entry of the list {@code items}.</p>
     *
     * <p>A value on the way to the target that is neither an object nor a list entry is never replaced, and an index
     * outside of a list adds nothing. In these cases the data stays unchanged, and a {@linkplain RuleWarnings warning}
     * says so. Missing parents, and parents that are {@code null}, become objects.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * // Add a new nested field
     * TypeRewriteRule addW = Rules.addFieldAt(
     *     GsonOps.INSTANCE,
     *     "position.w",
     *     new Dynamic<>(GsonOps.INSTANCE, new JsonPrimitive(0.0))
     * );
     *
     * // Input:  {"position": {"x": 100.0, "y": 64.0}}
     * // Output: {"position": {"x": 100.0, "y": 64.0, "w": 0.0}}
     * }</pre>
     *
     * @param <T>          the underlying data format type (e.g., JsonElement)
     * @param ops          the dynamic operations for the data format, must not be {@code null}
     * @param path         the dot-notation path to the field, must not be {@code null}
     * @param defaultValue the default value if the field doesn't exist, must not be {@code null}
     * @return a rule that adds the nested field, never {@code null}
     * @throws NullPointerException     if any argument is {@code null}
     * @throws IllegalArgumentException if the path has an empty segment
     * @since 0.2.0
     */
    @NotNull
    public static <T> TypeRewriteRule addFieldAt(@NotNull final DynamicOps<T> ops,
                                                 @NotNull final String path,
                                                 @NotNull final Dynamic<T> defaultValue) {
        Preconditions.checkNotNull(ops, "ops must not be null");
        Preconditions.checkNotNull(path, "path must not be null");
        Preconditions.checkNotNull(defaultValue, "defaultValue must not be null");

        final DataPath target = DataPath.parse(path);

        final String ruleName = "addFieldAt(" + path + ")";
        final TypeRewriteRule base = dynamicTransform(ruleName, ops, dynamic -> {
            // Only add if field doesn't exist and the data has a place for it
            if (target.get(dynamic) != null || !target.accepts(ruleName, dynamic)) {
                return dynamic;
            }
            return target.set(dynamic, defaultValue);
        });
        return withFieldOps(base, List.of(FieldOperation.addPath(path)), ruleName);
    }

    /**
     * Creates a rule that only executes if a field exists.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * // Only migrate if legacy field exists
     * TypeRewriteRule conditionalMigrate = Rules.ifFieldExists(
     *     GsonOps.INSTANCE,
     *     "legacyField",
     *     Rules.seq(
     *         Rules.renameField(ops, "legacyField", "newField"),
     *         Rules.removeField(ops, "oldFlag")
     *     )
     * );
     * }</pre>
     *
     * @param <T>       the underlying data format type (e.g., JsonElement)
     * @param ops       the dynamic operations for the data format, must not be {@code null}
     * @param fieldName the name of the field to check, must not be {@code null}
     * @param rule      the rule to execute if the field exists, must not be {@code null}
     * @return a conditional rule, never {@code null}
     * @throws NullPointerException if any argument is {@code null}
     * @since 0.2.0
     */
    @NotNull
    public static <T> TypeRewriteRule ifFieldExists(@NotNull final DynamicOps<T> ops,
                                                    @NotNull final String fieldName,
                                                    @NotNull final TypeRewriteRule rule) {
        Preconditions.checkNotNull(ops, "ops must not be null");
        Preconditions.checkNotNull(fieldName, "fieldName must not be null");
        Preconditions.checkNotNull(rule, "rule must not be null");

        final String ruleName = "ifFieldExists(" + fieldName + ", " + rule + ")";
        final TypeRewriteRule base = new TypeRewriteRule() {
            /**
             * {@inheritDoc}
             *
             * @param type {@inheritDoc}
             * @param input {@inheritDoc}
             * @return {@inheritDoc}
             */
            @Override
            @NotNull
            public Optional<Typed<?>> rewrite(@NotNull final Type<?> type,
                                              @NotNull final Typed<?> input) {
                Preconditions.checkNotNull(type, "type must not be null");
                Preconditions.checkNotNull(input, "input must not be null");
                final DataResult<Dynamic<T>> encodeResult = input.encode(ops);
                final boolean fieldExists = encodeResult.result()
                        .map(dynamic -> dynamic.get(fieldName) != null)
                        .orElse(false);

                if (fieldExists) {
                    return rule.rewrite(type, input);
                } else {
                    return Optional.of(input);
                }
            }

            /**
             * {@inheritDoc}
             *
             * @return {@inheritDoc}
             */
            @Override
            @NotNull
            public String toString() {
                return ruleName;
            }
        };
        return withFieldOps(base, conditionOf(fieldName, "exists", rule), ruleName);
    }

    /**
     * Creates a rule that only executes if a field is missing.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * // Add default value if field is missing
     * TypeRewriteRule addDefault = Rules.ifFieldMissing(
     *     GsonOps.INSTANCE,
     *     "version",
     *     Rules.addField(ops, "version", defaultVersion)
     * );
     * }</pre>
     *
     * @param <T>       the underlying data format type (e.g., JsonElement)
     * @param ops       the dynamic operations for the data format, must not be {@code null}
     * @param fieldName the name of the field to check, must not be {@code null}
     * @param rule      the rule to execute if the field is missing, must not be {@code null}
     * @return a conditional rule, never {@code null}
     * @throws NullPointerException if any argument is {@code null}
     * @since 0.2.0
     */
    @NotNull
    public static <T> TypeRewriteRule ifFieldMissing(@NotNull final DynamicOps<T> ops,
                                                     @NotNull final String fieldName,
                                                     @NotNull final TypeRewriteRule rule) {
        Preconditions.checkNotNull(ops, "ops must not be null");
        Preconditions.checkNotNull(fieldName, "fieldName must not be null");
        Preconditions.checkNotNull(rule, "rule must not be null");

        final String ruleName = "ifFieldMissing(" + fieldName + ", " + rule + ")";
        final TypeRewriteRule base = new TypeRewriteRule() {
            /**
             * {@inheritDoc}
             *
             * @param type {@inheritDoc}
             * @param input {@inheritDoc}
             * @return {@inheritDoc}
             */
            @Override
            @NotNull
            public Optional<Typed<?>> rewrite(@NotNull final Type<?> type,
                                              @NotNull final Typed<?> input) {
                Preconditions.checkNotNull(type, "type must not be null");
                Preconditions.checkNotNull(input, "input must not be null");
                final DataResult<Dynamic<T>> encodeResult = input.encode(ops);
                final boolean fieldMissing = encodeResult.result()
                        .map(dynamic -> dynamic.get(fieldName) == null)
                        .orElse(true);

                if (fieldMissing) {
                    return rule.rewrite(type, input);
                } else {
                    return Optional.of(input);
                }
            }

            /**
             * {@inheritDoc}
             *
             * @return {@inheritDoc}
             */
            @Override
            @NotNull
            public String toString() {
                return ruleName;
            }
        };
        return withFieldOps(base, conditionOf(fieldName, "missing", rule), ruleName);
    }

    /**
     * Creates a rule that only executes if a field equals a specific value.
     *
     * <p>Numbers are compared by value: {@code 5} equals {@code 5.0}, but not {@code 5.7}. The expected value is a
     * {@code String}, a {@code Boolean}, or a number of the types {@code Byte}, {@code Short}, {@code Integer},
     * {@code Long}, {@link BigInteger}, {@code Float}, {@code Double}, or {@link BigDecimal}. A text never equals a
     * number.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * // Only migrate version 1 data
     * TypeRewriteRule migrateV1 = Rules.ifFieldEquals(
     *     GsonOps.INSTANCE,
     *     "version",
     *     1,
     *     migrateFromV1Rule
     * );
     * }</pre>
     *
     * @param <T>       the underlying data format type (e.g., JsonElement)
     * @param <V>       the type of the value to compare
     * @param ops       the dynamic operations for the data format, must not be {@code null}
     * @param fieldName the name of the field to check, must not be {@code null}
     * @param value     the value to compare against, must not be {@code null}
     * @param rule      the rule to execute if the field equals the value, must not be {@code null}
     * @return a conditional rule, never {@code null}
     * @throws NullPointerException     if any argument is {@code null}
     * @throws IllegalArgumentException if the expected value has another type than the ones listed above
     * @since 0.2.0
     */
    @NotNull
    public static <T, V> TypeRewriteRule ifFieldEquals(@NotNull final DynamicOps<T> ops,
                                                       @NotNull final String fieldName,
                                                       @NotNull final V value,
                                                       @NotNull final TypeRewriteRule rule) {
        Preconditions.checkNotNull(ops, "ops must not be null");
        Preconditions.checkNotNull(fieldName, "fieldName must not be null");
        Preconditions.checkNotNull(value, "value must not be null");
        Preconditions.checkNotNull(rule, "rule must not be null");

        final Predicate<Dynamic<?>> expected = equalTo(value);
        final String ruleName = "ifFieldEquals(" + fieldName + " == " + value + ", " + rule + ")";
        final TypeRewriteRule base = new TypeRewriteRule() {
            /**
             * {@inheritDoc}
             *
             * @param type {@inheritDoc}
             * @param input {@inheritDoc}
             * @return {@inheritDoc}
             */
            @Override
            @NotNull
            public Optional<Typed<?>> rewrite(@NotNull final Type<?> type,
                                              @NotNull final Typed<?> input) {
                Preconditions.checkNotNull(type, "type must not be null");
                Preconditions.checkNotNull(input, "input must not be null");
                final DataResult<Dynamic<T>> encodeResult = input.encode(ops);
                final boolean matches = encodeResult.result()
                        .map(dynamic -> dynamic.get(fieldName))
                        .map(expected::test)
                        .orElse(false);

                if (matches) {
                    return rule.rewrite(type, input);
                } else {
                    return Optional.of(input);
                }
            }

            /**
             * {@inheritDoc}
             *
             * @return {@inheritDoc}
             */
            @Override
            @NotNull
            public String toString() {
                return ruleName;
            }
        };
        return withFieldOps(base, conditionOf(fieldName, "equals", rule), ruleName);
    }

    /**
     * Creates a rule that conditionally applies a transformation based on a predicate.
     *
     * <p>This is the most efficient conditional combinator as it performs the condition check
     * and transformation in a single encode/decode cycle. Use this when you need custom condition logic.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * // Only migrate if specific conditions are met
     * TypeRewriteRule conditionalFix = Rules.conditionalTransform(
     *     GsonOps.INSTANCE,
     *     dynamic -> dynamic.get("type").asString().result().orElse("").equals("player"),
     *     dynamic -> dynamic.set("migrated", dynamic.createBoolean(true))
     * );
     * }</pre>
     *
     * @param <T>       the underlying data format type (e.g., JsonElement)
     * @param ops       the dynamic operations for the data format, must not be {@code null}
     * @param condition the predicate to test, must not be {@code null}
     * @param transform the transformation to apply if condition is true, must not be {@code null}
     * @return a conditional rule that operates in a single pass, never {@code null}
     * @throws NullPointerException if any argument is {@code null}
     * @since 0.2.0
     */
    @NotNull
    public static <T> TypeRewriteRule conditionalTransform(@NotNull final DynamicOps<T> ops,
                                                           @NotNull final Predicate<Dynamic<T>> condition,
                                                           @NotNull final Function<Dynamic<T>, Dynamic<T>> transform) {
        Preconditions.checkNotNull(ops, "ops must not be null");
        Preconditions.checkNotNull(condition, "condition must not be null");
        Preconditions.checkNotNull(transform, "transform must not be null");

        return dynamicTransform("conditionalTransform", ops, dynamic -> {
            @SuppressWarnings("unchecked") final Dynamic<T> typedDynamic = (Dynamic<T>) dynamic;
            if (condition.test(typedDynamic)) {
                return transform.apply(typedDynamic);
            }
            return dynamic;
        });
    }

    /**
     * Creates a rule that applies a transformation if a field exists (single-pass version).
     *
     * <p>This is more efficient than {@link #ifFieldExists(DynamicOps, String, TypeRewriteRule)}
     * when the nested rule would perform another encode/decode cycle. This version performs the condition check and
     * transformation in a single encode/decode cycle.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * // Migrate legacy field in single pass
     * TypeRewriteRule migrateLegacy = Rules.ifFieldExists(
     *     GsonOps.INSTANCE,
     *     "legacyField",
     *     dynamic -> dynamic
     *         .remove("legacyField")
     *         .set("newField", dynamic.get("legacyField"))
     * );
     * }</pre>
     *
     * @param <T>       the underlying data format type (e.g., JsonElement)
     * @param ops       the dynamic operations for the data format, must not be {@code null}
     * @param fieldName the name of the field to check, must not be {@code null}
     * @param transform the transformation to apply if field exists, must not be {@code null}
     * @return a conditional rule that operates in a single pass, never {@code null}
     * @throws NullPointerException if any argument is {@code null}
     * @since 0.2.0
     */
    @NotNull
    public static <T> TypeRewriteRule ifFieldExists(@NotNull final DynamicOps<T> ops,
                                                    @NotNull final String fieldName,
                                                    @NotNull final Function<Dynamic<T>, Dynamic<T>> transform) {
        Preconditions.checkNotNull(ops, "ops must not be null");
        Preconditions.checkNotNull(fieldName, "fieldName must not be null");
        Preconditions.checkNotNull(transform, "transform must not be null");

        final String ruleName = "ifFieldExists(" + fieldName + ")";
        final TypeRewriteRule base = dynamicTransform(ruleName, ops, dynamic -> {
            @SuppressWarnings("unchecked") final Dynamic<T> typedDynamic = (Dynamic<T>) dynamic;
            if (typedDynamic.get(fieldName) != null) {
                return transform.apply(typedDynamic);
            }
            return dynamic;
        });
        return withFieldOps(base, List.of(FieldOperation.conditional(fieldName, "exists")), ruleName);
    }

    /**
     * Creates a rule that applies a transformation if a field is missing (single-pass version).
     *
     * <p>This is more efficient than {@link #ifFieldMissing(DynamicOps, String, TypeRewriteRule)}
     * when the nested rule would perform another encode/decode cycle. This version performs the condition check and
     * transformation in a single encode/decode cycle.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * // Add default values in single pass
     * TypeRewriteRule addDefaults = Rules.ifFieldMissing(
     *     GsonOps.INSTANCE,
     *     "version",
     *     dynamic -> dynamic
     *         .set("version", dynamic.createInt(1))
     *         .set("migrated", dynamic.createBoolean(true))
     * );
     * }</pre>
     *
     * @param <T>       the underlying data format type (e.g., JsonElement)
     * @param ops       the dynamic operations for the data format, must not be {@code null}
     * @param fieldName the name of the field to check, must not be {@code null}
     * @param transform the transformation to apply if field is missing, must not be {@code null}
     * @return a conditional rule that operates in a single pass, never {@code null}
     * @throws NullPointerException if any argument is {@code null}
     * @since 0.2.0
     */
    @NotNull
    public static <T> TypeRewriteRule ifFieldMissing(@NotNull final DynamicOps<T> ops,
                                                     @NotNull final String fieldName,
                                                     @NotNull final Function<Dynamic<T>, Dynamic<T>> transform) {
        Preconditions.checkNotNull(ops, "ops must not be null");
        Preconditions.checkNotNull(fieldName, "fieldName must not be null");
        Preconditions.checkNotNull(transform, "transform must not be null");

        final String ruleName = "ifFieldMissing(" + fieldName + ")";
        final TypeRewriteRule base = dynamicTransform(ruleName, ops, dynamic -> {
            @SuppressWarnings("unchecked") final Dynamic<T> typedDynamic = (Dynamic<T>) dynamic;
            if (typedDynamic.get(fieldName) == null) {
                return transform.apply(typedDynamic);
            }
            return dynamic;
        });
        return withFieldOps(base, List.of(FieldOperation.conditional(fieldName, "missing")), ruleName);
    }

    /**
     * Creates a rule that applies a transformation if a field equals a specific value (single-pass version).
     *
     * <p>This is more efficient than {@link #ifFieldEquals(DynamicOps, String, Object, TypeRewriteRule)}
     * when the nested rule would perform another encode/decode cycle. This version performs the condition check and
     * transformation in a single encode/decode cycle.</p>
     *
     * <p>Numbers are compared by value: {@code 5} equals {@code 5.0}, but not {@code 5.7}. The expected value is a
     * {@code String}, a {@code Boolean}, or a number of the types {@code Byte}, {@code Short}, {@code Integer},
     * {@code Long}, {@link BigInteger}, {@code Float}, {@code Double}, or {@link BigDecimal}. A text never equals a
     * number.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * // Migrate version 1 data in single pass
     * TypeRewriteRule migrateV1 = Rules.ifFieldEquals(
     *     GsonOps.INSTANCE,
     *     "version",
     *     1,
     *     dynamic -> dynamic
     *         .set("version", dynamic.createInt(2))
     *         .set("migrated", dynamic.createBoolean(true))
     * );
     * }</pre>
     *
     * @param <T>       the underlying data format type (e.g., JsonElement)
     * @param <V>       the type of the value to compare
     * @param ops       the dynamic operations for the data format, must not be {@code null}
     * @param fieldName the name of the field to check, must not be {@code null}
     * @param value     the value to compare against, must not be {@code null}
     * @param transform the transformation to apply if field equals value, must not be {@code null}
     * @return a conditional rule that operates in a single pass, never {@code null}
     * @throws NullPointerException     if any argument is {@code null}
     * @throws IllegalArgumentException if the expected value has another type than the ones listed above
     * @since 0.2.0
     */
    @NotNull
    public static <T, V> TypeRewriteRule ifFieldEquals(@NotNull final DynamicOps<T> ops,
                                                       @NotNull final String fieldName,
                                                       @NotNull final V value,
                                                       @NotNull final Function<Dynamic<T>, Dynamic<T>> transform) {
        Preconditions.checkNotNull(ops, "ops must not be null");
        Preconditions.checkNotNull(fieldName, "fieldName must not be null");
        Preconditions.checkNotNull(value, "value must not be null");
        Preconditions.checkNotNull(transform, "transform must not be null");

        final Predicate<Dynamic<?>> expected = equalTo(value);
        final String ruleName = "ifFieldEquals(" + fieldName + " == " + value + ")";
        final TypeRewriteRule base = dynamicTransform(ruleName, ops, dynamic -> {
            @SuppressWarnings("unchecked") final Dynamic<T> typedDynamic = (Dynamic<T>) dynamic;
            final Dynamic<T> field = typedDynamic.get(fieldName);

            if (field != null && expected.test(field)) {
                return transform.apply(typedDynamic);
            }
            return dynamic;
        });
        return withFieldOps(base, List.of(FieldOperation.conditional(fieldName, "equals")), ruleName);
    }

    /**
     * Creates the comparison behind {@code ifFieldEquals}.
     *
     * @param value the expected value, must not be {@code null}
     * @param <V>   the type of the expected value
     * @return a test for the value of the field, never {@code null}
     * @throws IllegalArgumentException if the value is no text, no boolean, and no supported number
     */
    @NotNull
    private static <V> Predicate<Dynamic<?>> equalTo(@NotNull final V value) {
        if (value instanceof String) {
            return field -> field.asString().result().map(value::equals).orElse(false);
        }
        if (value instanceof Boolean) {
            return field -> field.asBoolean().result().map(value::equals).orElse(false);
        }
        if (value instanceof Byte || value instanceof Short || value instanceof Integer || value instanceof Long
                || value instanceof BigInteger || value instanceof BigDecimal
                || value instanceof Float || value instanceof Double) {
            final Number expected = (Number) value;
            return field -> field.asNumber().result().map(actual -> sameNumber(expected, actual)).orElse(false);
        }
        throw new IllegalArgumentException("value must be a String, a Boolean, or a number of the types Byte, Short, "
                + "Integer, Long, BigInteger, Float, Double, or BigDecimal, got: " + value.getClass().getName());
    }

    /**
     * Compares two numbers by value, whatever their types are.
     *
     * <p>Both are compared as decimal numbers, so nothing is cut off or rounded. A {@code Float} stands for the
     * number that it prints, such as {@code 0.1}, and also for the {@code double} that it widens to, because some
     * formats store it like that.</p>
     *
     * @param expected the first number, must not be {@code null}
     * @param actual   the second number, must not be {@code null}
     * @return {@code true} if both have the same value
     */
    private static boolean sameNumber(@NotNull final Number expected,
                                      @NotNull final Number actual) {
        final BigDecimal first;
        final BigDecimal second;
        try {
            first = decimal(expected);
            second = decimal(actual);
        } catch (final NumberFormatException e) {
            // NaN and the infinities have no decimal form
            return Double.valueOf(expected.doubleValue()).equals(actual.doubleValue())
                    && !Double.isFinite(expected.doubleValue());
        }
        if (first.compareTo(second) == 0) {
            return true;
        }
        return (expected instanceof Float && widened(expected).compareTo(second) == 0)
                || (actual instanceof Float && widened(actual).compareTo(first) == 0);
    }

    /**
     * Returns a number as a decimal number with the same value.
     *
     * <p>A {@link BigDecimal} is returned as it is and a {@link BigInteger} is converted directly. Printing such a
     * number and reading the text again takes time that grows with the square of its digits. Every other number goes
     * through its text, because {@code doubleValue()} rounds a {@code long}.</p>
     *
     * @param value the number, must not be {@code null}
     * @return the decimal number, never {@code null}
     * @throws NumberFormatException if the number has no decimal form, as NaN and the infinities
     */
    @NotNull
    private static BigDecimal decimal(@NotNull final Number value) {
        if (value instanceof BigDecimal exact) {
            return exact;
        }
        if (value instanceof BigInteger whole) {
            return new BigDecimal(whole);
        }
        return new BigDecimal(value.toString());
    }

    /**
     * Returns the decimal form of the {@code double} that a {@code Float} widens to.
     *
     * @param value the number, must not be {@code null}
     * @return the decimal form, never {@code null}
     */
    @NotNull
    private static BigDecimal widened(@NotNull final Number value) {
        return new BigDecimal(Double.toString(value.doubleValue()));
    }

    /**
     * Lists the condition itself and then the field operations of the rule that it guards.
     *
     * @param fieldName     the name of the field that the condition checks, must not be {@code null}
     * @param conditionType the kind of the condition, must not be {@code null}
     * @param rule          the inner rule, must not be {@code null}
     * @return an unmodifiable list with at least one field operation, never {@code null}
     */
    @NotNull
    private static List<FieldOperation> conditionOf(@NotNull final String fieldName,
                                                    @NotNull final String conditionType,
                                                    @NotNull final TypeRewriteRule rule) {
        final List<FieldOperation> result = new ArrayList<>();
        result.add(FieldOperation.conditional(fieldName, conditionType));
        result.addAll(collectFieldOperations(rule));
        return List.copyOf(result);
    }

    /**
     * Passes the field operations of inner rules on to the rule that wraps them.
     *
     * @param rule  the wrapping rule, must not be {@code null}
     * @param name  the display name of the wrapping rule, must not be {@code null}
     * @param inner the inner rules in the order in which they run, must not be {@code null}
     * @return a field-aware rule, or the wrapping rule itself if no inner rule has field operations; never {@code null}
     */
    @NotNull
    static TypeRewriteRule withOperationsOf(@NotNull final TypeRewriteRule rule,
                                            @NotNull final String name,
                                            @NotNull final TypeRewriteRule... inner) {
        final List<FieldOperation> operations = collectFieldOperations(inner);
        return operations.isEmpty() ? rule : withFieldOps(rule, operations, name);
    }

    /**
     * Wraps a {@link TypeRewriteRule} with field-level metadata.
     *
     * @param rule            the rule to wrap, must not be {@code null}
     * @param fieldOperations the field operations metadata, must not be {@code null}
     * @param name            the display name for the wrapped rule, must not be {@code null}
     * @return a field-aware rule wrapping the delegate
     * @since 1.0.0
     */
    @NotNull
    private static TypeRewriteRule withFieldOps(@NotNull final TypeRewriteRule rule,
                                                @NotNull final List<FieldOperation> fieldOperations,
                                                @NotNull final String name) {
        return new FieldAwareTypeRewriteRule(rule, fieldOperations, name);
    }

    /**
     * Rejects a {@code null} element of the rules given to a composition, so that the mistake shows where the rule
     * is built and not in the middle of a migration.
     *
     * @param rules the rules, not {@code null} itself
     * @throws NullPointerException if an element is {@code null}; the message names its index
     */
    private static void checkElements(@NotNull final TypeRewriteRule[] rules) {
        for (int i = 0; i < rules.length; i++) {
            Preconditions.checkNotNull(rules[i], "rules[%s] must not be null", i);
        }
    }

    /**
     * Collects field operation metadata from all child rules that implement {@link FieldAwareRule}.
     *
     * <p>This is used by composition methods ({@link #seq}, {@link #seqAll}, {@link #choice})
     * to aggregate field-level metadata from their children into the composed rule.</p>
     *
     * @param rules the child rules to inspect
     * @return an unmodifiable list of aggregated field operations; empty if no children are field-aware
     * @since 1.0.0
     */
    @NotNull
    private static List<FieldOperation> collectFieldOperations(@NotNull final TypeRewriteRule... rules) {
        final List<FieldOperation> result = new ArrayList<>();
        for (final TypeRewriteRule rule : rules) {
            if (rule instanceof FieldAwareRule fieldAware) {
                result.addAll(fieldAware.fieldOperations());
            }
        }
        return List.copyOf(result);
    }

    /**
     * Creates the identity rule.
     *
     * @return an identity rule
     */
    @NotNull
    public static TypeRewriteRule noop() {
        return TypeRewriteRule.identity();
    }

    /**
     * Creates a rule that logs when applied using the default System.out logger.
     *
     * <p>For production use, prefer the overload that accepts a {@link Consumer}
     * to integrate with your logging framework.</p>
     *
     * @param message the message to log
     * @param rule    the wrapped rule
     * @return a logging rule
     * @see #log(String, TypeRewriteRule, Consumer)
     */
    @NotNull
    public static TypeRewriteRule log(@NotNull final String message,
                                      @NotNull final TypeRewriteRule rule) {
        Preconditions.checkNotNull(message, "message must not be null");
        Preconditions.checkNotNull(rule, "rule must not be null");
        return log(message, rule, System.out::println);
    }

    /**
     * Creates a rule that logs when applied using a custom logger.
     *
     * <p>The logger receives formatted messages including the type description.
     * This allows integration with SLF4J, Log4j, or any other logging framework.</p>
     *
     * <p><b>Usage Example</b></p>
     * <pre>{@code
     * // With SLF4J
     * Logger logger = LoggerFactory.getLogger(MyClass.class);
     * TypeRewriteRule logged = Rules.log("Processing", rule, logger::debug);
     *
     * // With custom lambda
     * TypeRewriteRule printed = Rules.log("Processing", rule,
     *     msg -> System.err.println("[DEBUG] " + msg));
     * }</pre>
     *
     * @param message the message to log
     * @param rule    the wrapped rule
     * @param logger  the consumer that receives log messages
     * @return a logging rule
     */
    @NotNull
    public static TypeRewriteRule log(@NotNull final String message,
                                      @NotNull final TypeRewriteRule rule,
                                      @NotNull final Consumer<String> logger) {
        Preconditions.checkNotNull(message, "message must not be null");
        Preconditions.checkNotNull(rule, "rule must not be null");
        Preconditions.checkNotNull(logger, "logger must not be null");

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
            public Optional<Typed<?>> rewrite(@NotNull final Type<?> type, @NotNull final Typed<?> input) {
                Preconditions.checkNotNull(type, "type must not be null");
                Preconditions.checkNotNull(input, "input must not be null");
                logger.accept("[Rule] " + message + " on type: " + type.describe());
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
                return "log(" + message + ", " + rule + ")";
            }
        };
        return withOperationsOf(base, base.toString(), rule);
    }

    /**
     * A {@link TypeRewriteRule} wrapper that also implements {@link FieldAwareRule}, providing structured field-level
     * metadata for diagnostic purposes.
     *
     * <p>This wrapper is used internally by the field operation factory methods
     * (e.g., {@link #renameField}, {@link #removeField}) to annotate the returned rules with metadata about which
     * fields they affect.</p>
     *
     * @param delegate        the underlying rule that performs the actual rewrite logic, must not be {@code null}
     * @param fieldOperations immutable list of field-level operation metadata describing which fields this rule
     *                        affects, must not be {@code null}
     * @param name            display name for this rule, used in {@link #toString()} and diagnostic output, must not be
     *                        {@code null}
     * @since 1.0.0
     */
    private record FieldAwareTypeRewriteRule(
            @NotNull TypeRewriteRule delegate,
            @NotNull List<FieldOperation> fieldOperations,
            @NotNull String name
    ) implements TypeRewriteRule, FieldAwareRule {

        /**
         * Creates a new field-aware rule wrapper.
         *
         * @param delegate        the underlying rule to delegate rewrite logic to, must not be {@code null}
         * @param fieldOperations the field-level operation metadata, must not be {@code null}
         * @param name            the display name for this rule, must not be {@code null}
         * @throws NullPointerException if any argument is {@code null}
         */
        private FieldAwareTypeRewriteRule {
            Preconditions.checkNotNull(delegate, "delegate must not be null");
            Preconditions.checkNotNull(fieldOperations, "fieldOperations must not be null");
            Preconditions.checkNotNull(name, "name must not be null");
            fieldOperations = List.copyOf(fieldOperations);
        }

        /**
         * {@inheritDoc}
         *
         * <p>Delegates to the underlying rule's rewrite logic.</p>
         *
         * @param type  the type descriptor of the input, must not be {@code null}
         * @param input the typed value to potentially rewrite, must not be {@code null}
         * @return an {@link Optional} containing the rewritten value if this rule applies, or {@link Optional#empty()}
         * if the rule doesn't match; never {@code null}
         */
        @Override
        @NotNull
        public Optional<Typed<?>> rewrite(@NotNull final Type<?> type,
                                          @NotNull final Typed<?> input) {
            return this.delegate.rewrite(type, input);
        }

        /**
         * Returns the display name of this rule.
         *
         * @return the rule name, never {@code null}
         */
        @Override
        @NotNull
        public String toString() {
            return this.name;
        }
    }
}
