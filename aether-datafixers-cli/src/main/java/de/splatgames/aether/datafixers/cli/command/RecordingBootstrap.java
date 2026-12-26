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
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * Passes the registrations of a bootstrap on and remembers its types and versions.
 *
 * <p>A fixer returns data of an unknown type unchanged and accepts every target version.
 * On the command line both are most likely typing errors, so the commands create their
 * fixer from this wrapper and then ask {@link #findProblem(String, int)}.</p>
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
     * IDs of all types for which a fix is registered.
     */
    private final Set<String> fixedTypes = new TreeSet<>();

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
     * Remembers the type and the versions of a fix.
     *
     * @param type the type for which the fix is registered
     * @param fix  the fix
     */
    private void record(@NotNull final TypeReference type, @NotNull final DataFix<?> fix) {
        this.fixedTypes.add(type.getId());
        this.fixVersions.add(fix.fromVersion());
        this.fixVersions.add(fix.toVersion());
    }

    /**
     * Checks the type and the target version of the command line against the registrations.
     *
     * <p>A target version between two registered ones is allowed. Call this method after a
     * fixer was created from this bootstrap.</p>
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
        if (!this.fixedTypes.contains(typeId)) {
            final Set<String> knownTypes = new TreeSet<>(this.fixedTypes);
            for (final Schema schema : registered) {
                for (final TypeReference type : schema.types().references()) {
                    knownTypes.add(type.getId());
                }
            }
            if (!knownTypes.contains(typeId)) {
                return "Unknown type: " + typeId + System.lineSeparator() + "Known types: " + knownTypes;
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
}
