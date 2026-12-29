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

package de.splatgames.aether.datafixers.spring.service;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.TaggedDynamic;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.core.bootstrap.DataFixerRuntimeFactory;
import de.splatgames.aether.datafixers.spring.autoconfigure.DataFixerRegistry;
import de.splatgames.aether.datafixers.spring.docs.settings.SettingsMigrations;
import de.splatgames.aether.datafixers.spring.testsupport.RecordingMigrationMetrics;
import de.splatgames.aether.datafixers.spring.testsupport.RecordingMigrationMetrics.Recorded;
import de.splatgames.aether.datafixers.spring.testsupport.ScriptedDataFixer;
import de.splatgames.aether.datafixers.spring.testsupport.ScriptedDataFixer.Call;
import de.splatgames.aether.datafixers.spring.testsupport.TestFixers;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static de.splatgames.aether.datafixers.spring.testsupport.TestFixers.version;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertAll;

/**
 * Unit tests for {@link DefaultMigrationService}.
 *
 * <p>The service works on real {@link de.splatgames.aether.datafixers.core.AetherDataFixer} instances. Their
 * migrations are answered and recorded by a {@link ScriptedDataFixer}, and the metrics are real
 * {@link de.splatgames.aether.datafixers.spring.metrics.MigrationMetrics} on a {@link SimpleMeterRegistry} that
 * also record their calls.</p>
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("DefaultMigrationService")
class DefaultMigrationServiceTest {

    private static final String SUCCESS_METER = "aether.datafixers.migrations.success";
    private static final String FAILURE_METER = "aether.datafixers.migrations.failure";

    private DataFixerRegistry registry;
    private SimpleMeterRegistry meters;
    private RecordingMigrationMetrics metrics;
    private DefaultMigrationService service;
    private ScriptedDataFixer defaultFixer;
    private TaggedDynamic data;

    @BeforeEach
    void setUp() {
        this.registry = new DataFixerRegistry();
        this.meters = new SimpleMeterRegistry();
        this.metrics = new RecordingMigrationMetrics(this.meters);
        this.defaultFixer = new ScriptedDataFixer(200);
        this.data = TestFixers.tagged("player", "name", "Alex");

        this.registry.register(DataFixerRegistry.DEFAULT_DOMAIN, TestFixers.fixer(this.defaultFixer));

        this.service = new DefaultMigrationService(this.registry, this.metrics);
    }

    @NotNull
    private ScriptedDataFixer registerDomain(@NotNull final String domain, final int currentVersion) {
        final ScriptedDataFixer fixer = new ScriptedDataFixer(currentVersion);
        this.registry.register(domain, TestFixers.fixer(fixer));
        return fixer;
    }

    private static void assertSingleCall(@NotNull final ScriptedDataFixer fixer, final int from, final int to) {
        final List<Call> calls = fixer.calls();
        assertThat(calls).hasSize(1);
        assertAll(
                () -> assertThat(calls.get(0).from()).isEqualTo(version(from)),
                () -> assertThat(calls.get(0).to()).isEqualTo(version(to)));
    }

    private double successCount(@NotNull final String domain) {
        return this.meters.get(SUCCESS_METER).tag("domain", domain).counter().count();
    }

    @Nested
    @DisplayName("Constructor")
    class Constructor {

        @Test
        @DisplayName("rejects null registry")
        void rejectsNullRegistry() {
            assertThatThrownBy(() -> new DefaultMigrationService(null, DefaultMigrationServiceTest.this.metrics))
                    .isInstanceOf(NullPointerException.class)
                    .hasMessageContaining("registry");
        }

        @Test
        @DisplayName("accepts null metrics and still migrates")
        void acceptsNullMetrics() {
            final DefaultMigrationService svc =
                    new DefaultMigrationService(DefaultMigrationServiceTest.this.registry, null);

            final MigrationResult result = svc.migrate(DefaultMigrationServiceTest.this.data)
                    .from(100).to(200).execute();

            assertThat(result.isSuccess()).isTrue();
        }

        @Test
        @DisplayName("rejects null executor")
        void rejectsNullExecutor() {
            assertThatThrownBy(() -> new DefaultMigrationService(DefaultMigrationServiceTest.this.registry,
                    DefaultMigrationServiceTest.this.metrics, null))
                    .isInstanceOf(NullPointerException.class)
                    .hasMessageContaining("asyncExecutor");
        }

        @Test
        @DisplayName("accepts custom executor and runs async migrations on it")
        void acceptsCustomExecutor() {
            final Executor direct = Runnable::run;
            final DefaultMigrationService svc = new DefaultMigrationService(
                    DefaultMigrationServiceTest.this.registry, DefaultMigrationServiceTest.this.metrics, direct);

            final CompletableFuture<MigrationResult> future = svc.migrate(DefaultMigrationServiceTest.this.data)
                    .from(100).to(200).executeAsync();

            assertThat(future).isCompleted();
            assertThat(future.join().isSuccess()).isTrue();
        }
    }

    @Nested
    @DisplayName("Happy Path - Successful Migrations")
    class HappyPath {

        @Test
        @DisplayName("executes simple migration from version A to B")
        void executesSimpleMigration() {
            final Dynamic<JsonElement> migrated = TestFixers.json("name", "Steve");
            DefaultMigrationServiceTest.this.defaultFixer.returning(migrated);

            final MigrationResult result = DefaultMigrationServiceTest.this.service
                    .migrate(DefaultMigrationServiceTest.this.data)
                    .from(new DataVersion(100))
                    .to(new DataVersion(200))
                    .execute();

            assertAll(
                    () -> assertThat(result.isSuccess()).isTrue(),
                    () -> assertThat(result.getData().value()).isSameAs(migrated),
                    () -> assertThat(result.getData().type()).isEqualTo(DefaultMigrationServiceTest.this.data.type()),
                    () -> assertThat(result.getFromVersion()).isEqualTo(new DataVersion(100)),
                    () -> assertThat(result.getToVersion()).isEqualTo(new DataVersion(200)),
                    () -> assertThat(result.getDomain()).isEqualTo(DataFixerRegistry.DEFAULT_DOMAIN));
        }

        @Test
        @DisplayName("passes the type, the data and both versions to the fixer, without a context")
        void passesRequestToFixer() {
            DefaultMigrationServiceTest.this.service.migrate(DefaultMigrationServiceTest.this.data)
                    .from(100).to(200).execute();

            final Call call = DefaultMigrationServiceTest.this.defaultFixer.calls().get(0);
            assertAll(
                    () -> assertThat(call.type()).isEqualTo(DefaultMigrationServiceTest.this.data.type()),
                    () -> assertThat(call.input()).isSameAs(DefaultMigrationServiceTest.this.data.value()),
                    () -> assertThat(call.from()).isEqualTo(version(100)),
                    () -> assertThat(call.to()).isEqualTo(version(200)),
                    () -> assertThat(call.context()).isNull());
        }

        @Test
        @DisplayName("executes migration to latest version")
        void executesToLatestVersion() {
            final MigrationResult result = DefaultMigrationServiceTest.this.service
                    .migrate(DefaultMigrationServiceTest.this.data)
                    .from(new DataVersion(100))
                    .toLatest()
                    .execute();

            assertThat(result.isSuccess()).isTrue();
            assertThat(result.getToVersion()).isEqualTo(new DataVersion(200));
            assertSingleCall(DefaultMigrationServiceTest.this.defaultFixer, 100, 200);
        }

        @Test
        @DisplayName("executes migration for specific domain")
        void executesForSpecificDomain() {
            final ScriptedDataFixer gameFixer = registerDomain("game", 150);

            final MigrationResult result = DefaultMigrationServiceTest.this.service
                    .migrate(DefaultMigrationServiceTest.this.data)
                    .usingDomain("game")
                    .from(new DataVersion(100))
                    .to(new DataVersion(150))
                    .execute();

            assertThat(result.isSuccess()).isTrue();
            assertThat(result.getDomain()).isEqualTo("game");
            assertSingleCall(gameFixer, 100, 150);
            assertThat(DefaultMigrationServiceTest.this.defaultFixer.calls()).isEmpty();
        }

        @Test
        @DisplayName("records success metrics")
        void recordsSuccessMetrics() {
            DefaultMigrationServiceTest.this.service.migrate(DefaultMigrationServiceTest.this.data)
                    .from(new DataVersion(100))
                    .to(new DataVersion(200))
                    .execute();

            final List<Recorded> calls = DefaultMigrationServiceTest.this.metrics.calls();
            assertThat(calls).hasSize(1);
            final Recorded call = calls.get(0);
            assertAll(
                    () -> assertThat(call.success()).isTrue(),
                    () -> assertThat(call.domain()).isEqualTo(DataFixerRegistry.DEFAULT_DOMAIN),
                    () -> assertThat(call.fromVersion()).isEqualTo(100),
                    () -> assertThat(call.toVersion()).isEqualTo(200),
                    () -> assertThat(call.duration()).isGreaterThanOrEqualTo(Duration.ZERO),
                    () -> assertThat(successCount(DataFixerRegistry.DEFAULT_DOMAIN)).isEqualTo(1.0));
        }

        @Test
        @DisplayName("returns duration in result")
        void returnsDurationInResult() {
            final MigrationResult result = DefaultMigrationServiceTest.this.service
                    .migrate(DefaultMigrationServiceTest.this.data)
                    .from(new DataVersion(100))
                    .to(new DataVersion(200))
                    .execute();

            assertThat(result.getDuration()).isNotNull();
            assertThat(result.getDuration()).isGreaterThanOrEqualTo(Duration.ZERO);
        }

        @Test
        @DisplayName("works without metrics")
        void worksWithoutMetrics() {
            final DefaultMigrationService noMetricsService =
                    new DefaultMigrationService(DefaultMigrationServiceTest.this.registry, null);

            final MigrationResult result = noMetricsService.migrate(DefaultMigrationServiceTest.this.data)
                    .from(new DataVersion(100))
                    .to(new DataVersion(200))
                    .execute();

            assertThat(result.isSuccess()).isTrue();
            assertThat(DefaultMigrationServiceTest.this.meters.getMeters()).isEmpty();
        }

        @Test
        @DisplayName("executes migration from int version")
        void executesFromIntVersion() {
            final MigrationResult result = DefaultMigrationServiceTest.this.service
                    .migrate(DefaultMigrationServiceTest.this.data)
                    .from(100)
                    .to(200)
                    .execute();

            assertThat(result.isSuccess()).isTrue();
            assertThat(result.getFromVersion().getVersion()).isEqualTo(100);
            assertThat(result.getToVersion().getVersion()).isEqualTo(200);
        }
    }

    @Nested
    @DisplayName("Negative Tests - Error Handling")
    class NegativeTests {

        @Test
        @DisplayName("returns failure when fixer throws exception")
        void returnsFailureWhenFixerThrows() {
            final RuntimeException exception = new RuntimeException("Migration failed");
            DefaultMigrationServiceTest.this.defaultFixer.failingWith(exception);

            final MigrationResult result = DefaultMigrationServiceTest.this.service
                    .migrate(DefaultMigrationServiceTest.this.data)
                    .from(new DataVersion(100))
                    .to(new DataVersion(200))
                    .execute();

            assertThat(result.isFailure()).isTrue();
            assertThat(result.getError()).isPresent();
            assertThat(result.getError().get()).isSameAs(exception);
        }

        @Test
        @DisplayName("records failure metrics when migration fails")
        void recordsFailureMetrics() {
            final RuntimeException exception = new RuntimeException("Test error");
            DefaultMigrationServiceTest.this.defaultFixer.failingWith(exception);

            DefaultMigrationServiceTest.this.service.migrate(DefaultMigrationServiceTest.this.data)
                    .from(new DataVersion(100))
                    .to(new DataVersion(200))
                    .execute();

            final List<Recorded> calls = DefaultMigrationServiceTest.this.metrics.calls();
            assertThat(calls).hasSize(1);
            final Recorded call = calls.get(0);
            assertAll(
                    () -> assertThat(call.success()).isFalse(),
                    () -> assertThat(call.domain()).isEqualTo(DataFixerRegistry.DEFAULT_DOMAIN),
                    () -> assertThat(call.fromVersion()).isEqualTo(100),
                    () -> assertThat(call.toVersion()).isEqualTo(200),
                    () -> assertThat(call.duration()).isGreaterThanOrEqualTo(Duration.ZERO),
                    () -> assertThat(call.error()).isSameAs(exception),
                    () -> assertThat(DefaultMigrationServiceTest.this.meters.find(SUCCESS_METER).counter())
                            .isNull(),
                    () -> assertThat(DefaultMigrationServiceTest.this.meters.get(FAILURE_METER)
                            .tag("domain", DataFixerRegistry.DEFAULT_DOMAIN)
                            .tag("error_type", "unknown_error")
                            .counter().count()).isEqualTo(1.0));
        }

        @Test
        @DisplayName("throws when source version not specified")
        void throwsWhenSourceVersionMissing() {
            assertThatThrownBy(() ->
                    DefaultMigrationServiceTest.this.service.migrate(DefaultMigrationServiceTest.this.data)
                            .to(new DataVersion(200))
                            .execute()
            )
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("Source version not specified");
            assertThat(DefaultMigrationServiceTest.this.defaultFixer.calls()).isEmpty();
            assertThat(DefaultMigrationServiceTest.this.metrics.calls()).isEmpty();
        }

        @Test
        @DisplayName("throws when target version not specified")
        void throwsWhenTargetVersionMissing() {
            assertThatThrownBy(() ->
                    DefaultMigrationServiceTest.this.service.migrate(DefaultMigrationServiceTest.this.data)
                            .from(new DataVersion(100))
                            .execute()
            )
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("Target version not specified");
            assertThat(DefaultMigrationServiceTest.this.defaultFixer.calls()).isEmpty();
            assertThat(DefaultMigrationServiceTest.this.metrics.calls()).isEmpty();
        }

        @Test
        @DisplayName("throws when domain not found")
        void throwsWhenDomainNotFound() {
            assertThatThrownBy(() ->
                    DefaultMigrationServiceTest.this.service.migrate(DefaultMigrationServiceTest.this.data)
                            .usingDomain("unknown")
                            .from(new DataVersion(100))
                            .to(new DataVersion(200))
                            .execute()
            )
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("Unknown domain")
                    .hasMessageContaining("unknown");
            assertThat(DefaultMigrationServiceTest.this.metrics.calls()).isEmpty();
        }

        @Test
        @DisplayName("throws when data is null")
        void throwsWhenDataIsNull() {
            assertThatThrownBy(() -> DefaultMigrationServiceTest.this.service.migrate(null))
                    .isInstanceOf(NullPointerException.class)
                    .hasMessageContaining("data");
        }

        @Test
        @DisplayName("throws when from version is null")
        void throwsWhenFromVersionIsNull() {
            assertThatThrownBy(() ->
                    DefaultMigrationServiceTest.this.service.migrate(DefaultMigrationServiceTest.this.data)
                            .from((DataVersion) null)
            )
                    .isInstanceOf(NullPointerException.class);
        }

        @Test
        @DisplayName("throws when to version is null")
        void throwsWhenToVersionIsNull() {
            assertThatThrownBy(() ->
                    DefaultMigrationServiceTest.this.service.migrate(DefaultMigrationServiceTest.this.data)
                            .to((DataVersion) null)
            )
                    .isInstanceOf(NullPointerException.class);
        }

        @Test
        @DisplayName("throws when domain is null")
        void throwsWhenDomainIsNull() {
            assertThatThrownBy(() ->
                    DefaultMigrationServiceTest.this.service.migrate(DefaultMigrationServiceTest.this.data)
                            .usingDomain(null)
            )
                    .isInstanceOf(NullPointerException.class);
        }

        @Test
        @DisplayName("getData throws on failed result")
        void getDataThrowsOnFailedResult() {
            DefaultMigrationServiceTest.this.defaultFixer.failingWith(new RuntimeException("Test"));

            final MigrationResult result = DefaultMigrationServiceTest.this.service
                    .migrate(DefaultMigrationServiceTest.this.data)
                    .from(100)
                    .to(200)
                    .execute();

            assertThatThrownBy(result::getData)
                    .isInstanceOf(IllegalStateException.class);
        }
    }

    @Nested
    @DisplayName("Edge Cases and Worst Case")
    class EdgeCases {

        @Test
        @DisplayName("handles migration from same version to same version")
        void handlesSameVersionMigration() {
            final MigrationResult result = DefaultMigrationServiceTest.this.service
                    .migrate(DefaultMigrationServiceTest.this.data)
                    .from(new DataVersion(100))
                    .to(new DataVersion(100))
                    .execute();

            assertThat(result.isSuccess()).isTrue();
            assertThat(result.getVersionSpan()).isZero();
            assertSingleCall(DefaultMigrationServiceTest.this.defaultFixer, 100, 100);
        }

        @Test
        @DisplayName("reports a downgrade as a failed result whose error says the data is newer than the target")
        void handlesDowngradeMigration() {
            final MigrationResult result = DefaultMigrationServiceTest.this.service
                    .migrate(DefaultMigrationServiceTest.this.data)
                    .from(new DataVersion(200))
                    .to(new DataVersion(100))
                    .execute();

            assertAll(
                    () -> assertThat(result.isFailure()).isTrue(),
                    () -> assertThat(result.getVersionSpan()).isEqualTo(100),
                    () -> assertThat(result.getError()).get()
                            .isInstanceOf(IllegalArgumentException.class)
                            .extracting(Throwable::getMessage).asString()
                            .startsWith("fromVersion")
                            .contains("must be <= toVersion"),
                    () -> assertThat(DefaultMigrationServiceTest.this.defaultFixer.calls()).isEmpty(),
                    () -> assertThat(DefaultMigrationServiceTest.this.metrics.calls())
                            .singleElement().extracting(Recorded::success).isEqualTo(false));
        }

        @Test
        @DisplayName("handles very large version numbers")
        void handlesLargeVersionNumbers() {
            final ScriptedDataFixer huge = registerDomain("huge", Integer.MAX_VALUE);

            final MigrationResult result = DefaultMigrationServiceTest.this.service
                    .migrate(DefaultMigrationServiceTest.this.data)
                    .usingDomain("huge")
                    .from(new DataVersion(Integer.MAX_VALUE - 1))
                    .toLatest()
                    .execute();

            assertThat(result.isSuccess()).isTrue();
            assertThat(result.getVersionSpan()).isEqualTo(1);
            assertSingleCall(huge, Integer.MAX_VALUE - 1, Integer.MAX_VALUE);
        }

        @Test
        @DisplayName("handles zero version")
        void handlesZeroVersion() {
            final MigrationResult result = DefaultMigrationServiceTest.this.service
                    .migrate(DefaultMigrationServiceTest.this.data)
                    .from(new DataVersion(0))
                    .to(new DataVersion(100))
                    .execute();

            assertThat(result.isSuccess()).isTrue();
            assertSingleCall(DefaultMigrationServiceTest.this.defaultFixer, 0, 100);
        }

        // Note: DataVersion does not allow negative values, so we don't test for negative versions

        @Test
        @DisplayName("toLatest() overrides previous to() call")
        void toLatestOverridesToVersion() {
            final MigrationResult result = DefaultMigrationServiceTest.this.service
                    .migrate(DefaultMigrationServiceTest.this.data)
                    .from(100)
                    .to(150)
                    .toLatest()
                    .execute();

            assertThat(result.getToVersion()).isEqualTo(new DataVersion(200));
            assertSingleCall(DefaultMigrationServiceTest.this.defaultFixer, 100, 200);
        }

        @Test
        @DisplayName("to() overrides previous toLatest() call")
        void toVersionOverridesToLatest() {
            final MigrationResult result = DefaultMigrationServiceTest.this.service
                    .migrate(DefaultMigrationServiceTest.this.data)
                    .from(100)
                    .toLatest()
                    .to(150)
                    .execute();

            assertThat(result.getToVersion()).isEqualTo(new DataVersion(150));
            assertSingleCall(DefaultMigrationServiceTest.this.defaultFixer, 100, 150);
        }

        @Test
        @DisplayName("lets an OutOfMemoryError through and records no metrics")
        void handlesOutOfMemoryError() {
            DefaultMigrationServiceTest.this.defaultFixer.failingWith(new OutOfMemoryError("Test OOM"));

            assertThatThrownBy(() ->
                    DefaultMigrationServiceTest.this.service.migrate(DefaultMigrationServiceTest.this.data)
                            .from(100)
                            .to(200)
                            .execute()
            ).isInstanceOf(OutOfMemoryError.class).hasMessage("Test OOM");
            assertThat(DefaultMigrationServiceTest.this.metrics.calls()).isEmpty();
        }

        @Test
        @DisplayName("lets a StackOverflowError through and records no metrics")
        void handlesStackOverflowError() {
            DefaultMigrationServiceTest.this.defaultFixer.failingWith(new StackOverflowError("Test"));

            assertThatThrownBy(() ->
                    DefaultMigrationServiceTest.this.service.migrate(DefaultMigrationServiceTest.this.data)
                            .from(100)
                            .to(200)
                            .execute()
            ).isInstanceOf(StackOverflowError.class).hasMessage("Test");
            assertThat(DefaultMigrationServiceTest.this.metrics.calls()).isEmpty();
        }
    }

    @Nested
    @DisplayName("Async Execution")
    class AsyncExecution {

        @Test
        @Timeout(5)
        @DisplayName("executeAsync returns CompletableFuture")
        void executeAsyncReturnsCompletableFuture() throws Exception {
            final CompletableFuture<MigrationResult> future = DefaultMigrationServiceTest.this.service
                    .migrate(DefaultMigrationServiceTest.this.data)
                    .from(100)
                    .to(200)
                    .executeAsync();

            assertThat(future).isNotNull();
            final MigrationResult result = future.get();
            assertThat(result.isSuccess()).isTrue();
            assertSingleCall(DefaultMigrationServiceTest.this.defaultFixer, 100, 200);
        }

        @Test
        @Timeout(5)
        @DisplayName("executeAsync handles exceptions")
        void executeAsyncHandlesExceptions() throws Exception {
            DefaultMigrationServiceTest.this.defaultFixer.failingWith(new RuntimeException("Async error"));

            final CompletableFuture<MigrationResult> future = DefaultMigrationServiceTest.this.service
                    .migrate(DefaultMigrationServiceTest.this.data)
                    .from(100)
                    .to(200)
                    .executeAsync();

            final MigrationResult result = future.get();
            assertThat(result.isFailure()).isTrue();
            assertThat(result.getError().get().getMessage()).isEqualTo("Async error");
        }

        @Test
        @Timeout(5)
        @DisplayName("executeAsync uses custom executor")
        void executeAsyncUsesCustomExecutor() throws Exception {
            final AtomicInteger executionCount = new AtomicInteger(0);
            final Executor countingExecutor = runnable -> {
                executionCount.incrementAndGet();
                runnable.run();
            };

            final DefaultMigrationService customService = new DefaultMigrationService(
                    DefaultMigrationServiceTest.this.registry, DefaultMigrationServiceTest.this.metrics,
                    countingExecutor);

            customService.migrate(DefaultMigrationServiceTest.this.data)
                    .from(100)
                    .to(200)
                    .executeAsync()
                    .get();

            assertThat(executionCount.get()).isEqualTo(1);
            assertSingleCall(DefaultMigrationServiceTest.this.defaultFixer, 100, 200);
        }

        @Test
        @Timeout(10)
        @DisplayName("multiple async migrations execute concurrently")
        void multipleAsyncMigrationsExecuteConcurrently() throws Exception {
            final CountDownLatch startLatch = new CountDownLatch(3);
            // Each migration waits until all three have started; it fails if they do not overlap.
            DefaultMigrationServiceTest.this.defaultFixer.answering(call -> {
                startLatch.countDown();
                try {
                    if (!startLatch.await(5, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("the migrations did not run at the same time");
                    }
                } catch (final InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(e);
                }
                return call.input();
            });

            final ExecutorService parallelExecutor = Executors.newFixedThreadPool(3);
            try {
                final DefaultMigrationService parallelService = new DefaultMigrationService(
                        DefaultMigrationServiceTest.this.registry, DefaultMigrationServiceTest.this.metrics,
                        parallelExecutor);

                final CompletableFuture<MigrationResult> f1 = parallelService
                        .migrate(DefaultMigrationServiceTest.this.data).from(100).to(200).executeAsync();
                final CompletableFuture<MigrationResult> f2 = parallelService
                        .migrate(DefaultMigrationServiceTest.this.data).from(100).to(200).executeAsync();
                final CompletableFuture<MigrationResult> f3 = parallelService
                        .migrate(DefaultMigrationServiceTest.this.data).from(100).to(200).executeAsync();

                CompletableFuture.allOf(f1, f2, f3).get(10, TimeUnit.SECONDS);

                assertThat(f1.get().isSuccess()).isTrue();
                assertThat(f2.get().isSuccess()).isTrue();
                assertThat(f3.get().isSuccess()).isTrue();
                assertThat(DefaultMigrationServiceTest.this.defaultFixer.calls()).hasSize(3);
                assertThat(successCount(DataFixerRegistry.DEFAULT_DOMAIN)).isEqualTo(3.0);
            } finally {
                parallelExecutor.shutdownNow();
            }
        }
    }

    @Nested
    @DisplayName("Service Methods")
    class ServiceMethods {

        @Test
        @DisplayName("getCurrentVersion returns default domain version")
        void getCurrentVersionReturnsDefaultDomainVersion() {
            final DataVersion currentVersion = DefaultMigrationServiceTest.this.service.getCurrentVersion();
            assertThat(currentVersion).isEqualTo(new DataVersion(200));
        }

        @Test
        @DisplayName("getCurrentVersion with domain returns domain version")
        void getCurrentVersionWithDomainReturnsDomainVersion() {
            registerDomain("game", 150);

            final DataVersion currentVersion = DefaultMigrationServiceTest.this.service.getCurrentVersion("game");
            assertThat(currentVersion).isEqualTo(new DataVersion(150));
        }

        @Test
        @DisplayName("getCurrentVersion throws for unknown domain")
        void getCurrentVersionThrowsForUnknownDomain() {
            assertThatThrownBy(() -> DefaultMigrationServiceTest.this.service.getCurrentVersion("unknown"))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("hasDomain returns true for registered domain")
        void hasDomainReturnsTrueForRegistered() {
            assertThat(DefaultMigrationServiceTest.this.service.hasDomain(DataFixerRegistry.DEFAULT_DOMAIN))
                    .isTrue();
        }

        @Test
        @DisplayName("hasDomain returns false for unregistered domain")
        void hasDomainReturnsFalseForUnregistered() {
            assertThat(DefaultMigrationServiceTest.this.service.hasDomain("unknown")).isFalse();
        }

        @Test
        @DisplayName("getAvailableDomains returns all domains")
        void getAvailableDomainsReturnsAllDomains() {
            registerDomain("game", 1);
            registerDomain("user", 1);

            final Set<String> domains = DefaultMigrationServiceTest.this.service.getAvailableDomains();

            assertThat(domains).containsExactlyInAnyOrder(
                    DataFixerRegistry.DEFAULT_DOMAIN, "game", "user"
            );
        }

        @Test
        @DisplayName("getCurrentVersion rejects null domain")
        void getCurrentVersionRejectsNullDomain() {
            assertThatThrownBy(() -> DefaultMigrationServiceTest.this.service.getCurrentVersion(null))
                    .isInstanceOf(NullPointerException.class);
        }

        @Test
        @DisplayName("hasDomain rejects null domain")
        void hasDomainRejectsNullDomain() {
            assertThatThrownBy(() -> DefaultMigrationServiceTest.this.service.hasDomain(null))
                    .isInstanceOf(NullPointerException.class);
        }
    }

    @Nested
    @DisplayName("Multi-Domain Scenarios")
    class MultiDomainScenarios {

        private ScriptedDataFixer gameFixer;
        private ScriptedDataFixer userFixer;

        @BeforeEach
        void setupMultipleDomains() {
            this.gameFixer = registerDomain("game", 300);
            this.userFixer = registerDomain("user", 150);
        }

        @Test
        @DisplayName("migrates in correct domain")
        void migratesInCorrectDomain() {
            final MigrationResult result = DefaultMigrationServiceTest.this.service
                    .migrate(DefaultMigrationServiceTest.this.data)
                    .usingDomain("game")
                    .from(100)
                    .toLatest()
                    .execute();

            assertThat(result.getDomain()).isEqualTo("game");
            assertThat(result.getToVersion()).isEqualTo(new DataVersion(300));
            assertSingleCall(this.gameFixer, 100, 300);
            assertThat(this.userFixer.calls()).isEmpty();
            assertThat(DefaultMigrationServiceTest.this.defaultFixer.calls()).isEmpty();
        }

        @Test
        @DisplayName("uses default domain when not specified")
        void usesDefaultDomainWhenNotSpecified() {
            final MigrationResult result = DefaultMigrationServiceTest.this.service
                    .migrate(DefaultMigrationServiceTest.this.data)
                    .from(100)
                    .toLatest()
                    .execute();

            assertThat(result.getDomain()).isEqualTo(DataFixerRegistry.DEFAULT_DOMAIN);
            assertThat(result.getToVersion()).isEqualTo(new DataVersion(200));
            assertSingleCall(DefaultMigrationServiceTest.this.defaultFixer, 100, 200);
            assertThat(this.gameFixer.calls()).isEmpty();
        }

        @Test
        @DisplayName("switch domain updates toLatest version")
        void switchDomainUpdatesToLatestVersion() {
            final MigrationResult result = DefaultMigrationServiceTest.this.service
                    .migrate(DefaultMigrationServiceTest.this.data)
                    .usingDomain("user")
                    .from(100)
                    .toLatest()
                    .execute();

            assertThat(result.getToVersion()).isEqualTo(new DataVersion(150));
            assertSingleCall(this.userFixer, 100, 150);
        }
    }

    @Nested
    @DisplayName("With a fixer built from a real bootstrap")
    class RealBootstrap {

        private DefaultMigrationService settingsService;

        @BeforeEach
        void setUpSettings() {
            final DataFixerRegistry settingsRegistry = new DataFixerRegistry();
            settingsRegistry.register(DataFixerRegistry.DEFAULT_DOMAIN, new DataFixerRuntimeFactory()
                    .create(SettingsMigrations.CURRENT_VERSION, new SettingsMigrations()));
            this.settingsService = new DefaultMigrationService(settingsRegistry, null);
        }

        @NotNull
        private TaggedDynamic settings(@NotNull final String json) {
            return new TaggedDynamic(SettingsMigrations.SETTINGS,
                    new Dynamic<>(GsonOps.INSTANCE, JsonParser.parseString(json)));
        }

        @Test
        @DisplayName("runs the fixes of the bootstrap on the data")
        void runsTheFixes() {
            final MigrationResult result = this.settingsService.migrate(settings("{\"colorScheme\":\"dark\"}"))
                    .from(1)
                    .toLatest()
                    .execute();

            assertThat(result.isSuccess()).isTrue();
            assertThat(result.getData().value().value().toString()).isEqualTo("{\"theme\":\"dark\"}");
        }

        @Test
        @DisplayName("reports a target above the current version as a failed result")
        void targetAboveCurrentVersion() {
            final MigrationResult result = this.settingsService.migrate(settings("{\"colorScheme\":\"dark\"}"))
                    .from(1)
                    .to(3)
                    .execute();

            assertThat(result.isFailure()).isTrue();
            assertThat(result.getError()).get().extracting(Throwable::getMessage).asString()
                    .contains("toVersion must be <= currentVersion");
        }

        @Test
        @DisplayName("diagnostics produce a report with the one fix of the bootstrap")
        void diagnosticsProduceReport() {
            final MigrationResult result = this.settingsService.migrate(settings("{\"colorScheme\":\"dark\"}"))
                    .from(1)
                    .toLatest()
                    .withDiagnostics()
                    .execute();

            assertThat(result.getDiagnosticReport()).get()
                    .satisfies(report -> assertAll(
                            () -> assertThat(report.fromVersion()).isEqualTo(version(1)),
                            () -> assertThat(report.toVersion()).isEqualTo(version(2)),
                            () -> assertThat(report.fixCount()).isEqualTo(1),
                            () -> assertThat(report.fixExecutions().get(0).fixName())
                                    .isEqualTo("rename-color-scheme")));
        }
    }
}
