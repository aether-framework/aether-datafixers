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

import de.splatgames.aether.datafixers.spring.metrics.MigrationMetrics;
import io.micrometer.core.instrument.MeterRegistry;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Real {@link MigrationMetrics} that also records every call, in order.
 *
 * <p>Each call is recorded and then passed on to the real implementation, so a test can check both the arguments
 * and the meters in the registry.</p>
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
public final class RecordingMigrationMetrics extends MigrationMetrics {

    private final List<Recorded> calls = new CopyOnWriteArrayList<>();

    /**
     * Creates recording metrics on the given registry.
     *
     * @param registry the meter registry the real implementation writes to
     */
    public RecordingMigrationMetrics(@NotNull final MeterRegistry registry) {
        super(registry);
    }

    /**
     * Returns the calls made so far, in order.
     *
     * @return an immutable copy of the recorded calls
     */
    @NotNull
    public List<Recorded> calls() {
        return List.copyOf(this.calls);
    }

    @Override
    public void recordSuccess(@NotNull final String domain,
                              final int fromVersion,
                              final int toVersion,
                              @NotNull final Duration duration) {
        this.calls.add(new Recorded(true, domain, fromVersion, toVersion, duration, null));
        super.recordSuccess(domain, fromVersion, toVersion, duration);
    }

    @Override
    public void recordFailure(@NotNull final String domain,
                              final int fromVersion,
                              final int toVersion,
                              @NotNull final Duration duration,
                              @NotNull final Throwable error) {
        this.calls.add(new Recorded(false, domain, fromVersion, toVersion, duration, error));
        super.recordFailure(domain, fromVersion, toVersion, duration, error);
    }

    /**
     * One recorded call.
     *
     * @param success     {@code true} for {@code recordSuccess}, {@code false} for {@code recordFailure}
     * @param domain      the domain passed
     * @param fromVersion the source version passed
     * @param toVersion   the target version passed
     * @param duration    the duration passed
     * @param error       the error passed to {@code recordFailure}, or {@code null}
     * @author Erik Pförtner
     * @since 1.0.0
     */
    public record Recorded(boolean success,
                           @NotNull String domain,
                           int fromVersion,
                           int toVersion,
                           @NotNull Duration duration,
                           @Nullable Throwable error) {
    }
}
