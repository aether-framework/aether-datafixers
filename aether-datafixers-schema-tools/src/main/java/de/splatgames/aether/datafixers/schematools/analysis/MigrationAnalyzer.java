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

package de.splatgames.aether.datafixers.schematools.analysis;

import com.google.common.base.Preconditions;
import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.api.bootstrap.DataFixerBootstrap;
import de.splatgames.aether.datafixers.api.diagnostic.FieldOperation;
import de.splatgames.aether.datafixers.api.fix.DataFix;
import de.splatgames.aether.datafixers.api.rewrite.FieldAwareRule;
import de.splatgames.aether.datafixers.api.rewrite.TypeRewriteRule;
import de.splatgames.aether.datafixers.api.schema.Schema;
import de.splatgames.aether.datafixers.api.schema.SchemaRegistry;
import de.splatgames.aether.datafixers.core.fix.DataFixRegistry;
import de.splatgames.aether.datafixers.core.fix.DataFixerBuilder;
import de.splatgames.aether.datafixers.core.fix.SchemaDataFix;
import de.splatgames.aether.datafixers.core.schema.SimpleSchemaRegistry;
import de.splatgames.aether.datafixers.schematools.diff.SchemaDiff;
import de.splatgames.aether.datafixers.schematools.diff.SchemaDiffer;
import de.splatgames.aether.datafixers.schematools.diff.TypeDiff;
import de.splatgames.aether.datafixers.schematools.introspection.TypeIntrospector;
import de.splatgames.aether.datafixers.schematools.introspection.TypeStructure;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Fluent API for analyzing migration paths and fix coverage.
 *
 * <p>The MigrationAnalyzer provides comprehensive analysis of data migrations
 * between schema versions. It can determine:</p>
 * <ul>
 *   <li>The steps required to migrate from one version to another</li>
 *   <li>Which types are affected at each step</li>
 *   <li>Whether all schema changes have corresponding DataFixes (coverage)</li>
 * </ul>
 *
 * <h2>Usage Examples</h2>
 * <pre>{@code
 * // Analyze migration path
 * MigrationPath path = MigrationAnalyzer.forBootstrap(bootstrap)
 *     .from(1).to(5)
 *     .analyze();
 *
 * path.steps().forEach(step -> {
 *     System.out.println(step.sourceVersion() + " -> " + step.targetVersion());
 *     step.fixes().forEach(f -> System.out.println("  Fix: " + f.name()));
 * });
 *
 * // Analyze fix coverage
 * FixCoverage coverage = MigrationAnalyzer.forBootstrap(bootstrap)
 *     .from(1).to(5)
 *     .analyzeCoverage();
 *
 * if (!coverage.isFullyCovered()) {
 *     coverage.gaps().forEach(gap ->
 *         System.err.println("Missing fix for: " + gap.type().getId()));
 *     coverage.uncheckedTypes().forEach(type ->
 *         System.err.println("Declares no fields: " + type.getId()));
 * }
 * }</pre>
 *
 * <h2>Fixes of a Step</h2>
 * <p>The analyzer goes from one registered schema to the next. A fix belongs to the step from schema version {@code a}
 * to {@code b} if it starts at {@code a} or later and before {@code b}, for any type and whether or not the schemas
 * differ.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>This class is not thread-safe. Create a new instance for each analysis.</p>
 *
 * @author Erik Pförtner
 * @see MigrationPath
 * @see FixCoverage
 * @since 0.3.0
 */
public final class MigrationAnalyzer {

    /**
     * The registry containing all schema definitions.
     */
    @NotNull
    private final SchemaRegistry schemaRegistry;

    /**
     * The registry containing all DataFix registrations.
     */
    @NotNull
    private final DataFixRegistry fixRegistry;

    /**
     * The source version for analysis. Set via {@link #from(DataVersion)}.
     */
    @Nullable
    private DataVersion fromVersion;

    /**
     * The target version for analysis. Set via {@link #to(DataVersion)}.
     */
    @Nullable
    private DataVersion toVersion;

    /**
     * Flag controlling whether field-level analysis is included. Defaults to {@code false} for performance.
     */
    private boolean includeFieldLevel = false;

    /**
     * Creates a new MigrationAnalyzer with the given registries.
     *
     * <p>This constructor is private; use {@link #forBootstrap} or
     * {@link #forRegistries} to create instances.</p>
     *
     * @param schemaRegistry the schema registry, must not be {@code null}
     * @param fixRegistry    the fix registry, must not be {@code null}
     * @throws NullPointerException if any argument is {@code null}
     */
    private MigrationAnalyzer(@NotNull final SchemaRegistry schemaRegistry,
                              @NotNull final DataFixRegistry fixRegistry) {
        this.schemaRegistry = Preconditions.checkNotNull(schemaRegistry, "schemaRegistry must not be null");
        this.fixRegistry = Preconditions.checkNotNull(fixRegistry, "fixRegistry must not be null");
    }

    /**
     * Creates an analyzer from a DataFixer bootstrap.
     *
     * <p>The bootstrap is executed internally to populate temporary registries
     * for analysis.</p>
     *
     * @param bootstrap the bootstrap to analyze, must not be {@code null}
     * @return a new analyzer, never {@code null}
     */
    @NotNull
    public static MigrationAnalyzer forBootstrap(@NotNull final DataFixerBootstrap bootstrap) {
        Preconditions.checkNotNull(bootstrap, "bootstrap must not be null");

        // Bootstrap into capturing registries
        final SchemaRegistry schemaRegistry = new SimpleSchemaRegistry();
        final DataFixerBuilder builder = new DataFixerBuilder(new DataVersion(Integer.MAX_VALUE));

        bootstrap.registerSchemas(schemaRegistry);
        bootstrap.registerFixes(builder);

        return new MigrationAnalyzer(schemaRegistry, builder.getFixRegistry());
    }

    /**
     * Creates an analyzer from pre-built registries.
     *
     * @param schemaRegistry the schema registry, must not be {@code null}
     * @param fixRegistry    the fix registry, must not be {@code null}
     * @return a new analyzer, never {@code null}
     */
    @NotNull
    public static MigrationAnalyzer forRegistries(@NotNull final SchemaRegistry schemaRegistry,
                                                  @NotNull final DataFixRegistry fixRegistry) {
        Preconditions.checkNotNull(schemaRegistry, "schemaRegistry must not be null");
        Preconditions.checkNotNull(fixRegistry, "fixRegistry must not be null");
        return new MigrationAnalyzer(schemaRegistry, fixRegistry);
    }

    /**
     * Sets the source version for the analysis.
     *
     * @param version the source version number
     * @return this analyzer for chaining
     */
    @NotNull
    public MigrationAnalyzer from(final int version) {
        return from(new DataVersion(version));
    }

    /**
     * Sets the source version for the analysis.
     *
     * @param version the source version, must not be {@code null}
     * @return this analyzer for chaining
     */
    @NotNull
    public MigrationAnalyzer from(@NotNull final DataVersion version) {
        this.fromVersion = Preconditions.checkNotNull(version, "version must not be null");
        return this;
    }

    /**
     * Sets the target version for the analysis.
     *
     * @param version the target version number
     * @return this analyzer for chaining
     */
    @NotNull
    public MigrationAnalyzer to(final int version) {
        return to(new DataVersion(version));
    }

    /**
     * Sets the target version for the analysis.
     *
     * @param version the target version, must not be {@code null}
     * @return this analyzer for chaining
     */
    @NotNull
    public MigrationAnalyzer to(@NotNull final DataVersion version) {
        this.toVersion = Preconditions.checkNotNull(version, "version must not be null");
        return this;
    }

    /**
     * Enables field-level analysis in the schema diffs of {@link #analyze()}.
     *
     * <p>This controls the detail of the diffs only. The fixes of a step are always listed, and
     * {@link #analyzeCoverage()} always compares fields.</p>
     *
     * @param include {@code true} to include field-level changes
     * @return this analyzer for chaining
     */
    @NotNull
    public MigrationAnalyzer includeFieldLevel(final boolean include) {
        this.includeFieldLevel = include;
        return this;
    }

    /**
     * Analyzes the migration path between the configured versions.
     *
     * <p>Each step lists all fixes that start within it. The types of these fixes count as affected, in addition to
     * the types with a schema difference.</p>
     *
     * @return the migration path, never {@code null}
     * @throws IllegalStateException if from/to versions are not set
     */
    @NotNull
    public MigrationPath analyze() {
        validateVersionRange();
        final DataVersion from = Objects.requireNonNull(this.fromVersion);
        final DataVersion to = Objects.requireNonNull(this.toVersion);

        final List<Schema> schemas = getSchemasInRange();
        if (schemas.size() < 2) {
            return MigrationPath.empty();
        }

        final MigrationPath.Builder pathBuilder = MigrationPath.builder(from, to);

        for (int i = 0; i < schemas.size() - 1; i++) {
            final Schema sourceSchema = schemas.get(i);
            final Schema targetSchema = schemas.get(i + 1);
            final MigrationStep step = analyzeStep(sourceSchema, targetSchema);
            pathBuilder.addStep(step);
        }

        return pathBuilder.build();
    }

    /**
     * Analyzes fix coverage for the migration between configured versions.
     *
     * <p><b>Known limitation:</b> Coverage analysis operates at the <i>type</i> level, not the
     * <i>field</i> level. While {@link CoverageGap.Reason} defines field-level reasons
     * ({@code FIELD_ADDED}, {@code FIELD_REMOVED}, {@code FIELD_TYPE_CHANGED}), these are not currently populated
     * because the analysis cannot determine which specific fields a DataFix handles. If any fix exists for a type at a
     * given version, all field changes for that type are considered covered. See {@link #checkTypeDiffCoverage} for
     * details.</p>
     *
     * <p>A type without a fix whose schemas, or a choice of whose tagged choice, declare nothing to compare is reported
     * in {@link FixCoverage#uncheckedTypes()}. So is a type whose declarations differ in something other than a field.
     * A fix for a type that is in neither schema of its step is reported in {@link FixCoverage#orphanFixes()}.</p>
     *
     * @return the coverage analysis result, never {@code null}
     * @throws IllegalStateException if from/to versions are not set
     */
    @NotNull
    public FixCoverage analyzeCoverage() {
        validateVersionRange();
        final DataVersion from = Objects.requireNonNull(this.fromVersion);
        final DataVersion to = Objects.requireNonNull(this.toVersion);

        final List<Schema> schemas = getSchemasInRange();
        if (schemas.size() < 2) {
            return FixCoverage.fullyCovered(from, to);
        }

        final FixCoverage.Builder coverageBuilder = FixCoverage.builder(from, to);

        for (int i = 0; i < schemas.size() - 1; i++) {
            final Schema sourceSchema = schemas.get(i);
            final Schema targetSchema = schemas.get(i + 1);
            analyzeStepCoverage(sourceSchema, targetSchema, coverageBuilder);
        }

        return coverageBuilder.build();
    }

    /**
     * Statically analyzes the field-level operations performed by all fixes in the configured version range.
     *
     * <p>This method walks every migration step between {@link #from} and
     * {@link #to}, collects the unique {@link DataFix} instances applicable to each step, and introspects each one to
     * extract the {@link FieldOperation field operations} its rule would perform — without running any data through the
     * fixer.</p>
     *
     * <h4>Introspection Mechanism</h4>
     * <p>For each fix, the analyzer:</p>
     * <ol>
     *   <li>Checks whether it extends
     *       {@link SchemaDataFix} — only such fixes can be statically introspected</li>
     *   <li>If yes, calls
     *       {@link SchemaDataFix#introspectRule(Schema, Schema)} to obtain its rule</li>
     *   <li>Tests the rule with {@code instanceof FieldAwareRule}; composition
     *       combinators ({@code seq}, {@code choice}, etc.) already aggregate child
     *       field operations flat into the wrapper rule, so a single
     *       {@code instanceof} check is sufficient — no recursive walking needed</li>
     *   <li>Records the operations in a {@link FixFieldOperations} entry</li>
     * </ol>
     *
     * <p>Fixes that do not extend {@code SchemaDataFix} are recorded as opaque
     * entries (see {@link FixFieldOperations#opaque}) and counted in
     * {@link FieldOperationReport#opaqueFixCount()}.</p>
     *
     * <h4>Usage Example</h4>
     * <pre>{@code
     * FieldOperationReport report = MigrationAnalyzer.forBootstrap(bootstrap)
     *     .from(100).to(200)
     *     .analyzeFieldOperations();
     *
     * System.out.println(report.toSummary());
     * report.affectedFieldPaths().forEach(System.out::println);
     *
     * if (!report.isFullyIntrospectable()) {
     *     System.out.println(report.opaqueFixCount() + " opaque fixes - "
     *         + "consider extending SchemaDataFix to enable static analysis");
     * }
     * }</pre>
     *
     * @return a report of all field operations across the configured version range, never {@code null}
     * @throws IllegalStateException if {@code from} or {@code to} is not set
     * @see FieldOperationReport
     * @see FixFieldOperations
     * @see SchemaDataFix#introspectRule(Schema, Schema)
     * @since 1.0.0
     */
    @NotNull
    public FieldOperationReport analyzeFieldOperations() {
        validateVersionRange();
        final DataVersion from = Objects.requireNonNull(this.fromVersion);
        final DataVersion to = Objects.requireNonNull(this.toVersion);

        final List<Schema> schemas = getSchemasInRange();
        if (schemas.size() < 2) {
            return FieldOperationReport.empty();
        }

        final FieldOperationReport.Builder reportBuilder =
                FieldOperationReport.builder(from, to);

        for (int i = 0; i < schemas.size() - 1; i++) {
            final Schema sourceSchema = schemas.get(i);
            final Schema targetSchema = schemas.get(i + 1);
            collectStepFieldOperations(sourceSchema, targetSchema, reportBuilder);
        }

        return reportBuilder.build();
    }

    /**
     * Collects all unique fixes applicable at a single migration step and adds their field operations to the report
     * builder.
     *
     * <p>This method walks <i>every</i> registered
     * type in the {@link DataFixRegistry} and collects the fixes that start within the step, whether or not the schema
     * of the type has changed.</p>
     *
     * <p>Fixes are deduplicated by reference identity within a step, since the
     * same {@code DataFix} instance may be registered for multiple types but always carries the same rule.</p>
     *
     * @param sourceSchema  the source schema for this step, must not be {@code null}
     * @param targetSchema  the target schema for this step, must not be {@code null}
     * @param reportBuilder the builder accumulating fix entries, must not be {@code null}
     * @since 1.0.0
     */
    private void collectStepFieldOperations(@NotNull final Schema sourceSchema,
                                            @NotNull final Schema targetSchema,
                                            @NotNull final FieldOperationReport.Builder reportBuilder) {
        Preconditions.checkNotNull(sourceSchema, "sourceSchema must not be null");
        Preconditions.checkNotNull(targetSchema, "targetSchema must not be null");
        Preconditions.checkNotNull(reportBuilder, "reportBuilder must not be null");

        // The same fix instance may be registered for multiple types but always carries the same rule.
        final Set<DataFix<?>> uniqueFixes = newFixSet();
        for (final TypeReference ref : typesWithFixes()) {
            uniqueFixes.addAll(findStepFixes(ref, sourceSchema, targetSchema));
        }

        for (final DataFix<?> fix : uniqueFixes) {
            reportBuilder.addFix(introspectFix(fix, sourceSchema, targetSchema));
        }
    }

    /**
     * Introspects a single fix and produces its {@link FixFieldOperations} entry.
     *
     * <p>If the fix extends {@link SchemaDataFix}, its rule is obtained via
     * {@link SchemaDataFix#introspectRule(Schema, Schema)} and tested for the {@link FieldAwareRule} marker. Otherwise
     * the fix is recorded as opaque.</p>
     *
     * @param fix          the fix to introspect, must not be {@code null}
     * @param sourceSchema the source schema of the step, used if no schema applies to the fix's source version,
     *                     must not be {@code null}
     * @param targetSchema the target schema of the step, used if no schema applies to the fix's target version,
     *                     must not be {@code null}
     * @return the field operations entry for this fix, never {@code null}
     * @since 1.0.0
     */
    @NotNull
    private FixFieldOperations introspectFix(@NotNull final DataFix<?> fix,
                                             @NotNull final Schema sourceSchema,
                                             @NotNull final Schema targetSchema) {
        if (!(fix instanceof SchemaDataFix schemaFix)) {
            return FixFieldOperations.opaque(fix.name(), fix.fromVersion(), fix.toVersion());
        }

        // A fix can start or end between two schemas. At runtime it gets the schemas that apply to its own versions.
        final Schema inputSchema = this.schemaRegistry.get(fix.fromVersion());
        final Schema outputSchema = this.schemaRegistry.get(fix.toVersion());
        final TypeRewriteRule rule = schemaFix.introspectRule(
                inputSchema != null ? inputSchema : sourceSchema,
                outputSchema != null ? outputSchema : targetSchema);
        final List<FieldOperation> operations = rule instanceof FieldAwareRule fieldAware
                ? fieldAware.fieldOperations()
                : List.of();

        return FixFieldOperations.introspectable(
                fix.name(), fix.fromVersion(), fix.toVersion(), operations);
    }

    /**
     * Validates that the version range is properly configured.
     *
     * <p>This method ensures both {@code fromVersion} and {@code toVersion}
     * have been set, and that {@code fromVersion} does not exceed {@code toVersion}.</p>
     *
     * @throws IllegalStateException if from/to versions are not set or if fromVersion > toVersion
     */
    private void validateVersionRange() {
        Preconditions.checkState(this.fromVersion != null, "fromVersion must be set. Use from().");
        Preconditions.checkState(this.toVersion != null, "toVersion must be set. Use to().");
        Preconditions.checkState(
                this.fromVersion.compareTo(this.toVersion) <= 0,
                "fromVersion must be <= toVersion"
        );
    }

    /**
     * Retrieves all schemas within the configured version range.
     *
     * <p>Iterates through all schemas in the registry and filters those
     * with versions between {@code fromVersion} and {@code toVersion} (inclusive). The resulting list is sorted by
     * version number in ascending order.</p>
     *
     * @return a mutable list of schemas sorted by version, never {@code null}
     */
    @NotNull
    private List<Schema> getSchemasInRange() {
        final DataVersion from = Objects.requireNonNull(this.fromVersion, "validateVersionRange() ensures non-null");
        final DataVersion to = Objects.requireNonNull(this.toVersion, "validateVersionRange() ensures non-null");
        final List<Schema> schemas = new ArrayList<>();

        for (final Schema schema : this.schemaRegistry.stream().toList()) {
            final int version = schema.version().getVersion();
            if (version >= from.getVersion() && version <= to.getVersion()) {
                schemas.add(schema);
            }
        }

        schemas.sort(Comparator.comparingInt(s -> s.version().getVersion()));
        return schemas;
    }

    /**
     * Analyzes a single migration step between two consecutive schemas.
     *
     * <p>This method performs the following analysis:</p>
     * <ol>
     *   <li>Computes the schema diff between source and target</li>
     *   <li>Identifies all types with a difference (added, removed, or modified)</li>
     *   <li>Looks up the DataFixes that start within the step, for every type that has fixes</li>
     *   <li>Constructs a MigrationStep with the collected information</li>
     * </ol>
     *
     * @param sourceSchema the source schema, must not be {@code null}
     * @param targetSchema the target schema, must not be {@code null}
     * @return the analyzed migration step, never {@code null}
     */
    @NotNull
    private MigrationStep analyzeStep(@NotNull final Schema sourceSchema,
                                      @NotNull final Schema targetSchema) {
        Preconditions.checkNotNull(sourceSchema, "sourceSchema must not be null");
        Preconditions.checkNotNull(targetSchema, "targetSchema must not be null");

        // Diff the schemas
        final SchemaDiff diff = SchemaDiffer.compare(sourceSchema, targetSchema)
                .includeFieldLevel(this.includeFieldLevel)
                .diff();

        // Collect affected types
        final Set<TypeReference> affectedTypes = new HashSet<>();
        affectedTypes.addAll(diff.addedTypes());
        affectedTypes.addAll(diff.removedTypes());

        // Add types with field changes
        for (final TypeReference commonType : diff.commonTypes()) {
            diff.typeDiff(commonType).ifPresent(typeDiff -> {
                if (typeDiff.hasFieldChanges()) {
                    affectedTypes.add(commonType);
                }
            });
        }

        // List every fix of the step, whether or not the schema declares what it changes
        final Set<DataFix<?>> fixes = newFixSet();
        for (final TypeReference ref : typesWithFixes()) {
            final List<DataFix<?>> typeFixes = findStepFixes(ref, sourceSchema, targetSchema);
            if (!typeFixes.isEmpty()) {
                affectedTypes.add(ref);
                fixes.addAll(typeFixes);
            }
        }

        final MigrationStep.Builder stepBuilder = MigrationStep.builder(
                        sourceSchema.version(),
                        targetSchema.version()
                ).schemaDiff(diff)
                .affectedTypes(affectedTypes);

        // Add all applicable fixes for this migration step
        stepBuilder.fixes(List.copyOf(fixes));

        return stepBuilder.build();
    }

    /**
     * Analyzes fix coverage for a single migration step.
     *
     * <p>Examines the schema diff between versions and checks if each
     * change (added/removed/modified types) has a corresponding DataFix. Missing fixes are recorded as coverage gaps in
     * the builder.</p>
     *
     * @param sourceSchema    the source schema, must not be {@code null}
     * @param targetSchema    the target schema, must not be {@code null}
     * @param coverageBuilder the builder to accumulate gaps, must not be {@code null}
     */
    private void analyzeStepCoverage(@NotNull final Schema sourceSchema,
                                     @NotNull final Schema targetSchema,
                                     @NotNull final FixCoverage.Builder coverageBuilder) {
        Preconditions.checkNotNull(sourceSchema, "sourceSchema must not be null");
        Preconditions.checkNotNull(targetSchema, "targetSchema must not be null");
        Preconditions.checkNotNull(coverageBuilder, "coverageBuilder must not be null");

        // Diff the schemas to find changes
        final SchemaDiff diff = SchemaDiffer.compare(sourceSchema, targetSchema)
                .includeFieldLevel(true)
                .diff();

        // Check coverage for added types
        for (final TypeReference addedType : diff.addedTypes()) {
            final List<DataFix<?>> fixes = findStepFixes(addedType, sourceSchema, targetSchema);
            if (fixes.isEmpty()) {
                coverageBuilder.addGap(CoverageGap.typeLevel(
                        addedType,
                        sourceSchema.version(),
                        targetSchema.version(),
                        CoverageGap.Reason.TYPE_ADDED
                ));
            }
        }

        // Check coverage for removed types
        for (final TypeReference removedType : diff.removedTypes()) {
            final List<DataFix<?>> fixes = findStepFixes(removedType, sourceSchema, targetSchema);
            if (fixes.isEmpty()) {
                coverageBuilder.addGap(CoverageGap.typeLevel(
                        removedType,
                        sourceSchema.version(),
                        targetSchema.version(),
                        CoverageGap.Reason.TYPE_REMOVED
                ));
            }
        }

        // Check coverage for modified types (field changes)
        for (final TypeReference commonType : diff.commonTypes()) {
            diff.typeDiff(commonType).ifPresent(typeDiff -> checkTypeDiffCoverage(commonType, sourceSchema, targetSchema, typeDiff, coverageBuilder));
        }

        // Find fixes for types that are in neither schema
        final Set<DataFix<?>> orphanFixes = newFixSet();
        for (final TypeReference ref : typesWithFixes()) {
            if (!sourceSchema.types().has(ref) && !targetSchema.types().has(ref)) {
                orphanFixes.addAll(findStepFixes(ref, sourceSchema, targetSchema));
            }
        }
        orphanFixes.forEach(coverageBuilder::addOrphanFix);
    }

    /**
     * Finds the fixes of a type that belong to a migration step.
     *
     * <p>These are the fixes that start at the source schema or later and before the target schema. A fix does not
     * need a schema of its own for the version it starts from.</p>
     *
     * @param type         the type to look up, must not be {@code null}
     * @param sourceSchema the source schema of the step, must not be {@code null}
     * @param targetSchema the target schema of the step, must not be {@code null}
     * @return the fixes in the order of their versions, never {@code null}
     */
    @NotNull
    private List<DataFix<?>> findStepFixes(@NotNull final TypeReference type,
                                           @NotNull final Schema sourceSchema,
                                           @NotNull final Schema targetSchema) {
        return this.fixRegistry.getFixes(type, sourceSchema.version(), targetSchema.version()).stream()
                .filter(fix -> fix.fromVersion().compareTo(targetSchema.version()) < 0)
                .toList();
    }

    /**
     * Returns the types that have fixes, ordered by their ID.
     *
     * @return the types, never {@code null}
     */
    @NotNull
    private List<TypeReference> typesWithFixes() {
        return this.fixRegistry.registeredTypes().stream()
                .sorted(Comparator.comparing(TypeReference::getId))
                .toList();
    }

    /**
     * Creates an empty set for the fixes of a step, which lists a fix registered for several types once.
     *
     * @return a new mutable set in insertion order, never {@code null}
     */
    @NotNull
    private static Set<DataFix<?>> newFixSet() {
        return new LinkedHashSet<>();
    }

    /**
     * Checks if the declarations of a type allow to tell whether the type has changed.
     *
     * <p>Declared fields are compared by the diff. Without fields, only a type whose structure is known completely
     * is known to be unchanged, and the same goes for each choice of a tagged choice. A type whose declarations differ
     * in something other than fields is not comparable.</p>
     *
     * @param typeDiff the diff of a type without field changes, must not be {@code null}
     * @return {@code true} if a change of the type would have been found
     */
    private static boolean isComparable(@NotNull final TypeDiff typeDiff) {
        return TypeIntrospector.hasSameStructure(typeDiff.sourceType(), typeDiff.targetType())
                && !hidesChanges(TypeIntrospector.introspect(typeDiff.sourceType()));
    }

    /**
     * Checks if a structure, or one of the choices in it, declares no fields and says nothing about its content.
     *
     * @param structure the structure to check, must not be {@code null}
     * @return {@code true} if a change could be missed
     */
    private static boolean hidesChanges(@NotNull final TypeStructure structure) {
        return structure.fields().isEmpty() && isOpaque(structure) || hasOpaqueChoice(structure);
    }

    /**
     * Checks if a structure contains a tagged choice with a choice that {@linkplain #hidesChanges hides changes}.
     *
     * @param structure the structure to check, must not be {@code null}
     * @return {@code true} if there is such a choice
     */
    private static boolean hasOpaqueChoice(@NotNull final TypeStructure structure) {
        return structure.children().stream().anyMatch(child ->
                structure.kind() == TypeStructure.TypeKind.TAGGED_CHOICE ? hidesChanges(child) : hasOpaqueChoice(child));
    }

    /**
     * Checks if a structure contains a part that says nothing about its content.
     *
     * @param structure the structure to check, must not be {@code null}
     * @return {@code true} if it contains a passthrough type or a type of unknown kind
     */
    private static boolean isOpaque(@NotNull final TypeStructure structure) {
        return structure.kind() == TypeStructure.TypeKind.PASSTHROUGH
                || structure.kind() == TypeStructure.TypeKind.UNKNOWN
                || structure.children().stream().anyMatch(MigrationAnalyzer::isOpaque);
    }

    /**
     * Checks fix coverage for field-level changes within a type.
     *
     * <p>If the type has field-level changes (added, removed, or modified fields)
     * but no DataFix is registered to handle the type within this step, a coverage gap is recorded. If the schemas
     * declare nothing that can be compared, and there is no DataFix either, the type is recorded as unchecked.</p>
     *
     * <p><b>Known Limitation:</b> This implementation only checks whether <i>any</i> fix
     * exists for the type within this step. It does <b>not</b> verify that the fix handles all specific field changes
     * (e.g., a fix may handle field 'armor' but not 'health'). This can produce false negatives where a gap exists at
     * the field level but is not reported because a type-level fix is present. Verifying field-level coverage would
     * require metadata in {@link DataFix} about which fields it modifies, which is not currently part of the API.</p>
     *
     * @param type            the type being analyzed, must not be {@code null}
     * @param sourceSchema    the source schema, must not be {@code null}
     * @param targetSchema    the target schema, must not be {@code null}
     * @param typeDiff        the detailed type diff, must not be {@code null}
     * @param coverageBuilder the builder to accumulate gaps, must not be {@code null}
     */
    private void checkTypeDiffCoverage(@NotNull final TypeReference type,
                                       @NotNull final Schema sourceSchema,
                                       @NotNull final Schema targetSchema,
                                       @NotNull final TypeDiff typeDiff,
                                       @NotNull final FixCoverage.Builder coverageBuilder) {
        Preconditions.checkNotNull(type, "type must not be null");
        Preconditions.checkNotNull(sourceSchema, "sourceSchema must not be null");
        Preconditions.checkNotNull(targetSchema, "targetSchema must not be null");
        Preconditions.checkNotNull(typeDiff, "typeDiff must not be null");
        Preconditions.checkNotNull(coverageBuilder, "coverageBuilder must not be null");

        if (!findStepFixes(type, sourceSchema, targetSchema).isEmpty()) {
            // Note: A more sophisticated implementation would check if the fix
            // actually handles all the specific field changes
            return;
        }

        // No fix for this type at all
        if (typeDiff.hasFieldChanges()) {
            coverageBuilder.addGap(CoverageGap.typeLevel(
                    type,
                    sourceSchema.version(),
                    targetSchema.version(),
                    CoverageGap.Reason.TYPE_MODIFIED,
                    typeDiff
            ));
        } else if (!isComparable(typeDiff)) {
            coverageBuilder.addUncheckedType(type);
        }
    }
}
