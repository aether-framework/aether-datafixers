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

package de.splatgames.aether.datafixers.cli.command;

import com.google.common.base.Preconditions;
import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.api.bootstrap.DataFixerBootstrap;
import de.splatgames.aether.datafixers.api.fix.DataFix;
import de.splatgames.aether.datafixers.api.fix.FixRegistrar;
import de.splatgames.aether.datafixers.api.schema.Schema;
import de.splatgames.aether.datafixers.api.schema.SchemaRegistry;
import de.splatgames.aether.datafixers.cli.util.TerminalText;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Passes the registrations of a bootstrap on and remembers its types and versions.
 *
 * <p>A fixer returns data of an unknown type unchanged and accepts every target version.
 * On the command line both are most likely typing errors, so the commands create their
 * fixer from this wrapper and then ask {@link #findProblem(String, int)}. For each file they ask
 * {@link #findCutFix(String, int, int)}, because a fixer leaves out a fix that ends after the target.</p>
 *
 * @author Erik Pförtner
 * @see MigrateCommand
 * @see ValidateCommand
 * @since 1.0.0
 */
final class RecordingBootstrap implements DataFixerBootstrap {

    /**
     * The bootstrap of the user.
     */
    private final DataFixerBootstrap delegate;

    /**
     * The registered fixes by the IDs of their types.
     */
    private final Map<String, List<DataFix<?>>> fixesByType = new TreeMap<>();

    /**
     * The versions at which the registered fixes start and end.
     */
    private final TreeSet<DataVersion> fixVersions = new TreeSet<>();

    /**
     * The registry that received the schemas, or {@code null} before the registration.
     */
    @Nullable
    private SchemaRegistry schemas;

    /**
     * Wraps a bootstrap.
     *
     * @param delegate the bootstrap of the user, must not be {@code null}
     */
    RecordingBootstrap(@NotNull final DataFixerBootstrap delegate) {
        this.delegate = Preconditions.checkNotNull(delegate, "delegate must not be null");
    }

    /**
     * {@inheritDoc}
     *
     * @param schemas {@inheritDoc}
     */
    @Override
    public void registerSchemas(@NotNull final SchemaRegistry schemas) {
        Preconditions.checkNotNull(schemas, "schemas must not be null");

        this.schemas = schemas;
        this.delegate.registerSchemas(schemas);
    }

    /**
     * {@inheritDoc}
     *
     * @param fixes {@inheritDoc}
     */
    @Override
    public void registerFixes(@NotNull final FixRegistrar fixes) {
        Preconditions.checkNotNull(fixes, "fixes must not be null");

        this.delegate.registerFixes(new FixRegistrar() {
            @Override
            public void register(@NotNull final TypeReference type, @NotNull final DataFix<?> fix) {
                fixes.register(type, fix);
                record(type, fix);
            }

            @Override
            public void registerAll(@NotNull final TypeReference type,
                                    @NotNull final Iterable<? extends DataFix<?>> all) {
                // Only one pass, because an Iterable does not have to allow a second one
                for (final DataFix<?> fix : all) {
                    register(type, fix);
                }
            }
        });
    }

    /**
     * Remembers a fix with its type and its versions.
     *
     * @param type the type for which the fix is registered
     * @param fix  the fix
     */
    private void record(@NotNull final TypeReference type, @NotNull final DataFix<?> fix) {
        this.fixesByType.computeIfAbsent(type.getId(), id -> new ArrayList<>()).add(fix);
        this.fixVersions.add(fix.fromVersion());
        this.fixVersions.add(fix.toVersion());
    }

    /**
     * Checks the type and the target version of the command line against the registrations.
     *
     * <p>A target version between two registered ones is allowed, unless {@link #findCutFix} finds
     * a fix around it. Call this method after a fixer was created from this bootstrap.</p>
     *
     * @param typeId    the value of {@code --type}, must not be {@code null}
     * @param toVersion the value of {@code --to}
     * @return the message for the user, or {@code null} if both are known
     */
    @Nullable
    String findProblem(@NotNull final String typeId, final int toVersion) {
        Preconditions.checkNotNull(typeId, "typeId must not be null");

        final List<Schema> registered = this.schemas == null ? List.of() : this.schemas.stream().toList();

        // The types of the schemas are only built if no fix knows the type
        if (!this.fixesByType.containsKey(typeId)) {
            final Set<String> knownTypes = new TreeSet<>(this.fixesByType.keySet());
            for (final Schema schema : registered) {
                for (final TypeReference type : schema.types().references()) {
                    knownTypes.add(type.getId());
                }
            }
            if (!knownTypes.contains(typeId)) {
                return "Unknown type: " + TerminalText.neutralize(typeId) + System.lineSeparator()
                        + "Known types: " + knownTypes;
            }
        }

        final TreeSet<DataVersion> versions = new TreeSet<>(this.fixVersions);
        for (final Schema schema : registered) {
            versions.add(schema.version());
        }
        final int highest = versions.last().getVersion();
        return toVersion > highest
                ? "Unknown target version: " + toVersion
                        + ". The highest registered version is " + highest + "."
                : null;
    }

    /**
     * Checks if a migration would stop in the middle of a fix.
     *
     * <p>The fixer does not run a fix that ends after the target version. The data would keep its old
     * form, but get the target version, and a later migration would not find the fix any more.</p>
     *
     * @param typeId      the type of the data, must not be {@code null}
     * @param fromVersion the version of the data
     * @param toVersion   the target version
     * @return the message for the user, or {@code null} if no fix starts at or after the version of the
     * data and before the target version, but ends after the target version
     */
    @Nullable
    String findCutFix(@NotNull final String typeId, final int fromVersion, final int toVersion) {
        Preconditions.checkNotNull(typeId, "typeId must not be null");

        final List<DataFix<?>> fixes = this.fixesByType.getOrDefault(typeId, List.of());
        final DataFix<?> cut = cutFix(fixes, fromVersion, toVersion);
        if (cut == null) {
            return null;
        }

        // Name only versions between two fixes: the nearest one on each side of the target
        final TreeSet<Integer> possible = new TreeSet<>();
        for (final DataFix<?> fix : fixes) {
            possible.add(fix.fromVersion().getVersion());
            possible.add(fix.toVersion().getVersion());
        }
        possible.removeIf(version -> version <= fromVersion || cutFix(fixes, fromVersion, version) != null);
        final Integer below = possible.lower(toVersion);
        // The end of the last fix is always possible
        final Integer above = possible.higher(toVersion);
        return "Version " + toVersion + " lies inside the fix from " + cut.fromVersion().getVersion()
                + " to " + cut.toVersion().getVersion() + ". Migrate to "
                + (below != null ? below + " or " : "") + above + " instead.";
    }

    /**
     * Finds a fix that a migration would have to run only in part.
     *
     * @param fixes       the fixes of the type
     * @param fromVersion the version of the data
     * @param toVersion   the target version
     * @return the first such fix, or {@code null} if there is none
     */
    @Nullable
    private static DataFix<?> cutFix(@NotNull final List<DataFix<?>> fixes,
                                     final int fromVersion,
                                     final int toVersion) {
        for (final DataFix<?> fix : fixes) {
            final int start = fix.fromVersion().getVersion();
            if (start >= fromVersion && start < toVersion && fix.toVersion().getVersion() > toVersion) {
                return fix;
            }
        }
        return null;
    }
}
