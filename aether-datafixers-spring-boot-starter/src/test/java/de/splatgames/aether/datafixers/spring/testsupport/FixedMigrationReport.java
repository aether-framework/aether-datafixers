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

package de.splatgames.aether.datafixers.spring.testsupport;

import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.api.diagnostic.FixExecution;
import de.splatgames.aether.datafixers.api.diagnostic.MigrationReport;
import de.splatgames.aether.datafixers.core.diagnostic.MigrationReportImpl;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * A {@link MigrationReport} with values the test fixes, including its duration.
 *
 * <p>The counting methods ({@code fixCount()}, {@code totalFieldOperationCount()}, ...) are the interface's own
 * defaults, computed from the fix executions. {@link #unreadable(String)} creates a report whose fix executions
 * cannot be read, for code that has to survive a broken report. {@link #real(int, int)} creates a report with the
 * real builder of the core module, for tests that only need some report.</p>
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
public final class FixedMigrationReport implements MigrationReport {

    private static final TypeReference TYPE = new TypeReference("test");
    private static final Instant START = Instant.parse("2025-01-01T00:00:00Z");

    private final DataVersion fromVersion;
    private final DataVersion toVersion;
    private final Duration totalDuration;
    private final List<FixExecution> fixExecutions;
    @Nullable
    private final String unreadableMessage;

    private FixedMigrationReport(@NotNull final DataVersion fromVersion,
                                 @NotNull final DataVersion toVersion,
                                 @NotNull final Duration totalDuration,
                                 @NotNull final List<FixExecution> fixExecutions,
                                 @Nullable final String unreadableMessage) {
        this.fromVersion = fromVersion;
        this.toVersion = toVersion;
        this.totalDuration = totalDuration;
        this.fixExecutions = List.copyOf(fixExecutions);
        this.unreadableMessage = unreadableMessage;
    }

    /**
     * Creates a report with the given versions, duration and fix executions.
     *
     * @param from          the source version
     * @param to            the target version
     * @param totalDuration the total duration
     * @param fixExecutions the fix executions, in order
     * @return the report
     */
    @NotNull
    public static FixedMigrationReport of(final int from,
                                          final int to,
                                          @NotNull final Duration totalDuration,
                                          @NotNull final List<FixExecution> fixExecutions) {
        return new FixedMigrationReport(new DataVersion(from), new DataVersion(to),
                Objects.requireNonNull(totalDuration, "totalDuration"),
                Objects.requireNonNull(fixExecutions, "fixExecutions"), null);
    }

    /**
     * Creates a report whose {@link #fixExecutions()} throws an {@link IllegalStateException}.
     *
     * @param message the message of the exception
     * @return the report
     */
    @NotNull
    public static FixedMigrationReport unreadable(@NotNull final String message) {
        return new FixedMigrationReport(new DataVersion(1), new DataVersion(2), Duration.ZERO, List.of(),
                Objects.requireNonNull(message, "message"));
    }

    /**
     * Creates a report of a migration without fixes, with the real builder of the core module.
     *
     * @param from the source version
     * @param to   the target version
     * @return a new, distinct report
     */
    @NotNull
    public static MigrationReport real(final int from, final int to) {
        return MigrationReportImpl.builder()
                .startMigration(TYPE, new DataVersion(from), new DataVersion(to))
                .build();
    }

    @Override
    @NotNull
    public TypeReference type() {
        return TYPE;
    }

    @Override
    @NotNull
    public DataVersion fromVersion() {
        return this.fromVersion;
    }

    @Override
    @NotNull
    public DataVersion toVersion() {
        return this.toVersion;
    }

    @Override
    @NotNull
    public Instant startTime() {
        return START;
    }

    @Override
    @NotNull
    public Instant endTime() {
        return START.plus(this.totalDuration);
    }

    @Override
    @NotNull
    public Duration totalDuration() {
        return this.totalDuration;
    }

    @Override
    @NotNull
    public List<FixExecution> fixExecutions() {
        if (this.unreadableMessage != null) {
            throw new IllegalStateException(this.unreadableMessage);
        }
        return this.fixExecutions;
    }

    @Override
    @NotNull
    public Set<TypeReference> touchedTypes() {
        return Set.of(TYPE);
    }

    @Override
    @NotNull
    public List<String> warnings() {
        return List.of();
    }

    @Override
    @NotNull
    public Optional<String> inputSnapshot() {
        return Optional.empty();
    }

    @Override
    @NotNull
    public Optional<String> outputSnapshot() {
        return Optional.empty();
    }
}
