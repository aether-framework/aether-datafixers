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

package de.splatgames.aether.datafixers.spring;

import com.google.gson.JsonParser;
import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.bootstrap.DataFixerBootstrap;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.TaggedDynamic;
import de.splatgames.aether.datafixers.api.fix.FixRegistrar;
import de.splatgames.aether.datafixers.api.schema.SchemaRegistry;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.core.AetherDataFixer;
import de.splatgames.aether.datafixers.core.bootstrap.DataFixerRuntimeFactory;
import de.splatgames.aether.datafixers.spring.actuator.DataFixerEndpoint;
import de.splatgames.aether.datafixers.spring.actuator.DataFixerHealthIndicator;
import de.splatgames.aether.datafixers.spring.actuator.DataFixerInfoContributor;
import de.splatgames.aether.datafixers.spring.autoconfigure.DataFixerAutoConfiguration;
import de.splatgames.aether.datafixers.spring.autoconfigure.DataFixerRegistry;
import de.splatgames.aether.datafixers.spring.docs.domains.UserDataConfiguration;
import de.splatgames.aether.datafixers.spring.docs.settings.MigrationConfiguration;
import de.splatgames.aether.datafixers.spring.docs.settings.SettingsMigrations;
import de.splatgames.aether.datafixers.spring.metrics.MigrationMetrics;
import de.splatgames.aether.datafixers.spring.service.DefaultMigrationService;
import de.splatgames.aether.datafixers.spring.service.MigrationResult;
import de.splatgames.aether.datafixers.spring.service.MigrationService;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import jakarta.annotation.PostConstruct;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.LazyInitializationBeanFactoryPostProcessor;
import org.springframework.boot.actuate.autoconfigure.metrics.CompositeMeterRegistryAutoConfiguration;
import org.springframework.boot.actuate.autoconfigure.metrics.MetricsAutoConfiguration;
import org.springframework.boot.actuate.autoconfigure.metrics.export.simple.SimpleMetricsExportAutoConfiguration;
import org.springframework.boot.actuate.health.Status;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Starts the whole starter in the situations an application can bring along.
 */
@DisplayName("Startup of the starter")
@ExtendWith(OutputCaptureExtension.class)
class StarterStartupTest {

    private static final String TWO_BOOTSTRAPS = "DataFixerBootstrap beans";
    private static final String IGNORED_VERSION = "Ignoring CURRENT_VERSION";

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(AetherDataFixersAutoConfiguration.class))
            .withPropertyValues("management.endpoints.web.exposure.include=*");

    private final ApplicationContextRunner lazyRunner = this.runner.withInitializer(context ->
            context.addBeanFactoryPostProcessor(new LazyInitializationBeanFactoryPostProcessor()));

    private static void migrate(final ApplicationContext context, final String domain) {
        assertThat(context.getBean(MigrationService.class)
                .migrate(settings()).usingDomain(domain).from(1).toLatest().withDiagnostics()
                .execute().isSuccess()).isTrue();
    }

    private static TaggedDynamic settings() {
        return new TaggedDynamic(SettingsMigrations.SETTINGS, new Dynamic<>(
                GsonOps.INSTANCE, JsonParser.parseString("{\"theme\":\"dark\"}")));
    }

    @Nested
    @DisplayName("Observability")
    class Observability {

        @Test
        @DisplayName("without actuator the service migrates")
        void withoutActuator() {
            runner.withUserConfiguration(MigrationConfiguration.class)
                    .withClassLoader(new FilteredClassLoader("org.springframework.boot.actuate", "io.micrometer"))
                    .run(context -> {
                        assertThat(context).hasNotFailed()
                                .doesNotHaveBean(DataFixerEndpoint.class)
                                .doesNotHaveBean(MigrationMetrics.class);
                        migrate(context, "default");
                    });
        }

        @Test
        @DisplayName("without a MeterRegistry bean everything but the meters works")
        void withoutMeterRegistry() {
            runner.withUserConfiguration(MigrationConfiguration.class).run(context -> {
                assertThat(context).hasNotFailed()
                        .doesNotHaveBean(MigrationMetrics.class)
                        .hasSingleBean(DataFixerEndpoint.class)
                        .hasSingleBean(DataFixerHealthIndicator.class)
                        .hasSingleBean(DataFixerInfoContributor.class);
                migrate(context, "default");
            });
        }

        @Test
        @DisplayName("several MeterRegistry beans without a primary one do not stop the application")
        void ambiguousMeterRegistries() {
            runner.withUserConfiguration(MigrationConfiguration.class)
                    .withBean("one", SimpleMeterRegistry.class, SimpleMeterRegistry::new)
                    .withBean("two", SimpleMeterRegistry.class, SimpleMeterRegistry::new)
                    .run(context -> {
                        assertThat(context).hasNotFailed().doesNotHaveBean(MigrationMetrics.class);
                        migrate(context, "default");
                    });
        }

        @Test
        @DisplayName("the registry of Spring Boot records the migrations")
        void registryOfSpringBoot() {
            runner.withUserConfiguration(MigrationConfiguration.class)
                    .withConfiguration(AutoConfigurations.of(
                            MetricsAutoConfiguration.class,
                            SimpleMetricsExportAutoConfiguration.class,
                            CompositeMeterRegistryAutoConfiguration.class))
                    .run(context -> {
                        assertThat(context).hasSingleBean(MigrationMetrics.class);
                        migrate(context, "default");
                        assertThat(context.getBean(MeterRegistry.class)
                                .get("aether.datafixers.migrations.success")
                                .tag("domain", "default").counter().count()).isEqualTo(1);
                    });
        }

        @Test
        @DisplayName("management.metrics.enable switches the meters off")
        void metersOff() {
            runner.withUserConfiguration(MigrationConfiguration.class)
                    .withPropertyValues("management.metrics.enable.aether.datafixers=false")
                    .withConfiguration(AutoConfigurations.of(
                            MetricsAutoConfiguration.class,
                            SimpleMetricsExportAutoConfiguration.class,
                            CompositeMeterRegistryAutoConfiguration.class))
                    .run(context -> {
                        migrate(context, "default");
                        assertThat(context.getBean(MeterRegistry.class)
                                .find("aether.datafixers.migrations.success").counter()).isNull();
                    });
        }

        @Test
        @DisplayName("without the health classes only the health indicator is missing")
        void withoutHealthClasses() {
            runner.withUserConfiguration(MigrationConfiguration.class)
                    .withClassLoader(new FilteredClassLoader("org.springframework.boot.actuate.health"))
                    .run(context -> {
                        assertThat(context).hasNotFailed()
                                .doesNotHaveBean(DataFixerHealthIndicator.class)
                                .hasSingleBean(DataFixerEndpoint.class);
                        migrate(context, "default");
                    });
        }
    }

    @Nested
    @DisplayName("Lazy initialization")
    class LazyInitialization {

        @Test
        @DisplayName("the default domain is there before the first migration")
        void oneBootstrap() {
            lazyRunner.withUserConfiguration(MigrationConfiguration.class).run(context -> {
                assertThat(context.getBean(DataFixerHealthIndicator.class).health().getStatus())
                        .isEqualTo(Status.UP);
                assertThat(context.getBean(MigrationService.class).getAvailableDomains())
                        .containsExactly("default");
                migrate(context, "default");
            });
        }

        @Test
        @DisplayName("fixers made with createQualifiedFixer are there before the first migration")
        void twoDomains() {
            lazyRunner.withUserConfiguration(UserDataConfiguration.class).run(context -> {
                assertThat(context.getBean(DataFixerHealthIndicator.class).health().getStatus())
                        .isEqualTo(Status.UP);
                assertThat(context.getBean(MigrationService.class).getAvailableDomains())
                        .containsExactlyInAnyOrder("settings", "profile");
                migrate(context, "settings");
            });
        }
    }

    @Nested
    @DisplayName("Migration while the application starts")
    class MigrationDuringStartup {

        private void assertMigrated(final ApplicationContextRunner contextRunner, final String domain) {
            contextRunner.withPropertyValues("test.domain=" + domain).run(context -> {
                assertThat(context).hasNotFailed();
                assertThat(context.getBean(StartupMigration.class).results).hasSize(2)
                        .allMatch(MigrationResult::isSuccess);
            });
        }

        @Test
        @DisplayName("works with one bootstrap, eager and lazy")
        void oneBootstrap() {
            assertMigrated(runner.withUserConfiguration(StartupMigration.class, MigrationConfiguration.class),
                    "default");
            assertMigrated(lazyRunner.withUserConfiguration(StartupMigration.class, MigrationConfiguration.class),
                    "default");
        }

        @Test
        @DisplayName("works with two domains, eager and lazy")
        void twoDomains() {
            assertMigrated(runner.withUserConfiguration(StartupMigration.class, UserDataConfiguration.class),
                    "settings");
            assertMigrated(lazyRunner.withUserConfiguration(StartupMigration.class, UserDataConfiguration.class),
                    "settings");
            runner.withUserConfiguration(StartupMigration.class, UserDataConfiguration.class)
                    .withPropertyValues("test.domain=settings").run(context ->
                            assertThat(context.getBean(StartupMigration.class).domains)
                                    .containsExactlyInAnyOrder("settings", "profile"));
        }

        @Test
        @DisplayName("works with an own fixer, eager and lazy")
        void ownFixer() {
            assertMigrated(runner.withUserConfiguration(StartupMigration.class, QualifiedFixer.class), "settings");
            assertMigrated(lazyRunner.withUserConfiguration(StartupMigration.class, QualifiedFixer.class), "settings");
        }

        @Test
        @DisplayName("a configuration that gets the service and declares a fixer still starts")
        void fixerNeedsService() {
            runner.withUserConfiguration(FixerBesideService.class).run(context -> {
                assertThat(context).hasNotFailed();
                migrate(context, "settings");
            });
            lazyRunner.withUserConfiguration(FixerBesideService.class).run(context -> migrate(context, "settings"));
        }

        @Test
        @DisplayName("a fixer that cannot be created stops the application with its reason")
        void brokenFixer() {
            runner.withUserConfiguration(StartupMigration.class)
                    .withBean(DataFixerBootstrap.class, WithoutVersion::new)
                    .withPropertyValues("test.domain=default")
                    .run(context -> assertThat(context).getFailure().rootCause()
                            .hasMessageContaining("Cannot determine current version for domain 'default'"));
        }
    }

    @Nested
    @DisplayName("Endpoint before service")
    class EndpointBeforeService {

        @Test
        @DisplayName("the endpoint shows diagnostics of a service that is created after it")
        void lazyService() {
            lazyRunner.withUserConfiguration(MigrationConfiguration.class)
                    .run(EndpointBeforeService.this::assertDiagnostics);
        }

        @Test
        @DisplayName("the endpoint finds a service that the application declares by its interface")
        void ownService() {
            lazyRunner.withUserConfiguration(MigrationConfiguration.class, OwnService.class)
                    .run(EndpointBeforeService.this::assertDiagnostics);
        }

        @Test
        @DisplayName("the endpoint finds the default service behind a primary service of another type")
        void primaryServiceOfAnotherType() {
            lazyRunner.withUserConfiguration(MigrationConfiguration.class, WrappedService.class).run(context -> {
                final DataFixerEndpoint endpoint = context.getBean(DataFixerEndpoint.class);
                context.getBean("ownService", MigrationService.class)
                        .migrate(settings()).from(1).toLatest().withDiagnostics().execute();
                assertThat(endpoint.domainDetails("default").lastDiagnostics()).isNotNull();
            });
        }

        private void assertDiagnostics(final ApplicationContext context) {
            final DataFixerEndpoint endpoint = context.getBean(DataFixerEndpoint.class);
            assertThat(endpoint.domainDetails("default").lastDiagnostics()).isNull();

            migrate(context, "default");

            assertThat(endpoint.domainDetails("default").lastDiagnostics()).isNotNull();
        }
    }

    @Nested
    @DisplayName("Bootstraps and fixers")
    class BootstrapsAndFixers {

        @Test
        @DisplayName("two bootstraps without a fixer start with one warning")
        void twoBootstraps(final CapturedOutput output) {
            runner.withUserConfiguration(TwoBootstraps.class).run(context -> {
                assertThat(context).hasNotFailed().doesNotHaveBean(AetherDataFixer.class);
                assertThat(output).containsOnlyOnce("WARN").containsOnlyOnce(
                        "Found 2 DataFixerBootstrap beans [gameBootstrap, userBootstrap] but no AetherDataFixer bean. "
                                + "Declare one AetherDataFixer bean per domain with "
                                + "DataFixerAutoConfiguration.createQualifiedFixer(...).");
            });
        }

        @Test
        @DisplayName("the warning is there when a class needs the missing service")
        void twoBootstrapsAndAConsumer(final CapturedOutput output) {
            runner.withUserConfiguration(TwoBootstraps.class, Consumer.class).run(context -> {
                assertThat(context).hasFailed();
                assertThat(output).contains("Found 2 DataFixerBootstrap beans [gameBootstrap, userBootstrap]");
            });
        }

        @Test
        @DisplayName("the warning is there with lazy initialization")
        void twoBootstrapsLazy(final CapturedOutput output) {
            lazyRunner.withUserConfiguration(TwoBootstraps.class).run(context ->
                    assertThat(output).containsOnlyOnce("Found 2 DataFixerBootstrap beans"));
        }

        @Test
        @DisplayName("correct setups start without a warning")
        void noWarning(final CapturedOutput output) {
            runner.withUserConfiguration(MigrationConfiguration.class).run(context -> migrate(context, "default"));
            runner.withUserConfiguration(UserDataConfiguration.class).run(context -> migrate(context, "settings"));
            runner.withUserConfiguration(PrimaryBootstrap.class).run(context -> migrate(context, "default"));
            runner.run(context -> assertThat(context).hasNotFailed());
            assertThat(output).doesNotContain(TWO_BOOTSTRAPS, IGNORED_VERSION);
        }

        @Test
        @DisplayName("an own fixer without a bootstrap bean starts, with and without actuator")
        void ownFixerWithoutBootstrap() {
            runner.withUserConfiguration(OwnFixer.class).run(this::assertOwnFixerIsNotRegistered);
            runner.withUserConfiguration(OwnFixer.class)
                    .withClassLoader(new FilteredClassLoader("org.springframework.boot.actuate", "io.micrometer"))
                    .run(this::assertOwnFixerIsNotRegistered);
        }

        @Test
        @DisplayName("an own fixer with a bootstrap bean replaces the one of the starter")
        void ownFixerWithBootstrap() {
            runner.withUserConfiguration(OwnFixer.class, MigrationConfiguration.class)
                    .run(this::assertOwnFixerIsNotRegistered);
        }

        @Test
        @DisplayName("an own fixer made with createQualifiedFixer needs no bootstrap bean")
        void qualifiedFixerWithoutBootstrapBean() {
            runner.withUserConfiguration(QualifiedFixer.class).run(context -> migrate(context, "settings"));
        }

        private void assertOwnFixerIsNotRegistered(final ApplicationContext context) {
            assertThat(context.getBeanNamesForType(AetherDataFixer.class)).containsExactly("settingsFixer");
            final DataFixerRegistry registry = context.getBean(DataFixerRegistry.class);
            assertThat(registry.isEmpty()).isTrue();

            registry.register("settings", context.getBean(AetherDataFixer.class));
            migrate(context, "settings");
        }
    }

    @Nested
    @DisplayName("CURRENT_VERSION")
    class CurrentVersion {

        @Test
        @DisplayName("an int is ignored with a warning, and the next source counts")
        void ofTypeInt(final CapturedOutput output) {
            assertVersionIsIgnored(new IntVersion(), "int", output);
        }

        @Test
        @DisplayName("a field that is not static is ignored with a warning, and the next source counts")
        void notStatic(final CapturedOutput output) {
            assertVersionIsIgnored(new InstanceVersion(), "not static", output);
        }

        @Test
        @DisplayName("null is ignored with a warning, and the next source counts")
        void nullValue(final CapturedOutput output) {
            assertVersionIsIgnored(new NullVersion(), "null", output);
        }

        private void assertVersionIsIgnored(final DataFixerBootstrap bootstrap,
                                            final String reason,
                                            final CapturedOutput output) {
            runner.withBean(DataFixerBootstrap.class, () -> bootstrap)
                    .withPropertyValues("aether.datafixers.default-current-version=2")
                    .run(context -> {
                        assertThat(context.getBean(AetherDataFixer.class).currentVersion().getVersion()).isEqualTo(2);
                        assertThat(output).containsOnlyOnce("Ignoring CURRENT_VERSION in "
                                + bootstrap.getClass().getName()
                                + ": it must be a public static DataVersion, but is " + reason + ".");
                    });
        }
    }

    @Nested
    @DisplayName("Removed properties")
    class RemovedProperties {

        @Test
        @DisplayName("an application that still sets them starts and migrates")
        void areIgnored() {
            runner.withUserConfiguration(MigrationConfiguration.class)
                    .withPropertyValues(
                            "aether.datafixers.default-format=jackson",
                            "aether.datafixers.domains.default.current-version=2",
                            "aether.datafixers.domains.default.primary=true",
                            "aether.datafixers.domains.default.description=Settings",
                            "aether.datafixers.actuator.include-schema-details=false",
                            "aether.datafixers.actuator.include-fix-details=false",
                            "aether.datafixers.actuator.include-field-details=false",
                            "aether.datafixers.metrics.timing=false",
                            "aether.datafixers.metrics.counting=false",
                            "aether.datafixers.metrics.domain-tag=")
                    .run(context -> {
                        assertThat(context).hasNotFailed();
                        migrate(context, "default");
                    });
        }
    }

    /** Fixes of the settings without a constant for the version. */
    static class WithoutVersion implements DataFixerBootstrap {

        private final SettingsMigrations migrations = new SettingsMigrations();

        @Override
        public void registerSchemas(final SchemaRegistry schemas) {
            this.migrations.registerSchemas(schemas);
        }

        @Override
        public void registerFixes(final FixRegistrar fixes) {
            this.migrations.registerFixes(fixes);
        }
    }

    /** Constant of the wrong type. */
    public static final class IntVersion extends WithoutVersion {
        public static final int CURRENT_VERSION = 1;
    }

    /** Field that is no constant. */
    public static final class InstanceVersion extends WithoutVersion {
        public final de.splatgames.aether.datafixers.api.DataVersion CURRENT_VERSION =
                new de.splatgames.aether.datafixers.api.DataVersion(1);
    }

    /** Constant without a value. */
    public static final class NullVersion extends WithoutVersion {
        public static final de.splatgames.aether.datafixers.api.DataVersion CURRENT_VERSION = null;
    }

    @Configuration
    static class TwoBootstraps {
        @Bean
        DataFixerBootstrap gameBootstrap() {
            return new SettingsMigrations();
        }

        @Bean
        DataFixerBootstrap userBootstrap() {
            return new SettingsMigrations();
        }
    }

    @Configuration
    static class PrimaryBootstrap {
        @Bean
        @Primary
        DataFixerBootstrap gameBootstrap() {
            return new SettingsMigrations();
        }

        @Bean
        DataFixerBootstrap userBootstrap() {
            return new SettingsMigrations();
        }
    }

    @Configuration
    static class Consumer {
        @Bean
        String consumer(final MigrationService service) {
            return service.toString();
        }
    }

    @Configuration
    static class OwnFixer {
        @Bean
        AetherDataFixer settingsFixer() {
            return new DataFixerRuntimeFactory()
                    .create(SettingsMigrations.CURRENT_VERSION, new SettingsMigrations());
        }
    }

    @Configuration
    static class QualifiedFixer {
        @Bean
        AetherDataFixer settingsFixer(final AetherDataFixersProperties properties,
                                      final DataFixerRegistry registry) {
            return DataFixerAutoConfiguration.createQualifiedFixer(
                    new SettingsMigrations(), "settings", properties, registry);
        }
    }

    /** Migrates as soon as it has its dependencies. */
    static class StartupMigration implements InitializingBean {

        private final MigrationService service;
        private final String domain;
        private final List<MigrationResult> results = new ArrayList<>();
        private Set<String> domains = Set.of();

        StartupMigration(final MigrationService service, @Value("${test.domain}") final String domain) {
            this.service = service;
            this.domain = domain;
        }

        @PostConstruct
        void migrateOnce() {
            this.domains = Set.copyOf(this.service.getAvailableDomains());
            this.results.add(this.service.migrate(settings()).usingDomain(this.domain).from(1).toLatest().execute());
        }

        @Override
        public void afterPropertiesSet() {
            migrateOnce();
        }
    }

    @Configuration
    static class FixerBesideService {

        FixerBesideService(final MigrationService service) {
            assertThat(service.getAvailableDomains()).isEmpty();
        }

        @Bean
        AetherDataFixer settingsFixer(final AetherDataFixersProperties properties,
                                      final DataFixerRegistry registry) {
            return DataFixerAutoConfiguration.createQualifiedFixer(
                    new SettingsMigrations(), "settings", properties, registry);
        }
    }

    @Configuration
    static class OwnService {
        @Bean
        MigrationService ownService(final DataFixerRegistry registry) {
            return new DefaultMigrationService(registry, null);
        }
    }

    @Configuration
    static class WrappedService extends OwnService {
        @Bean
        @Primary
        MigrationService wrapper(@Qualifier("ownService") final MigrationService own) {
            return new ForwardingMigrationService(own);
        }
    }

    /**
     * A primary service of another type than the default one: it passes every call on.
     */
    static final class ForwardingMigrationService implements MigrationService {

        private final MigrationService delegate;

        ForwardingMigrationService(@NotNull final MigrationService delegate) {
            this.delegate = delegate;
        }

        @Override
        @NotNull
        public MigrationService.MigrationRequestBuilder migrate(@NotNull final TaggedDynamic data) {
            return this.delegate.migrate(data);
        }

        @Override
        @NotNull
        public DataVersion getCurrentVersion() {
            return this.delegate.getCurrentVersion();
        }

        @Override
        @NotNull
        public DataVersion getCurrentVersion(@NotNull final String domain) {
            return this.delegate.getCurrentVersion(domain);
        }

        @Override
        public boolean hasDomain(@NotNull final String domain) {
            return this.delegate.hasDomain(domain);
        }

        @Override
        @NotNull
        public Set<String> getAvailableDomains() {
            return this.delegate.getAvailableDomains();
        }
    }
}
