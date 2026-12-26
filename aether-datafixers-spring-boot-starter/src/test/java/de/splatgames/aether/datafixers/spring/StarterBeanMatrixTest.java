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

import de.splatgames.aether.datafixers.api.bootstrap.DataFixerBootstrap;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.core.AetherDataFixer;
import de.splatgames.aether.datafixers.core.bootstrap.DataFixerRuntimeFactory;
import de.splatgames.aether.datafixers.spring.actuator.DataFixerEndpoint;
import de.splatgames.aether.datafixers.spring.actuator.DataFixerHealthIndicator;
import de.splatgames.aether.datafixers.spring.actuator.DataFixerInfoContributor;
import de.splatgames.aether.datafixers.spring.autoconfigure.DataFixerRegistry;
import de.splatgames.aether.datafixers.spring.docs.settings.SettingsMigrations;
import de.splatgames.aether.datafixers.spring.metrics.MigrationMetrics;
import de.splatgames.aether.datafixers.spring.service.MigrationService;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.TreeMap;
import java.util.stream.LongStream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Starts the starter in generated combinations of the documented settings and compares the beans it creates with the
 * bean table of the property reference: bootstraps, an own fixer, actuator on the class path, the switch
 * {@code aether.datafixers.enabled}, meter registries, the exposure of the endpoint, and the switches of the health and
 * info entries.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("Beans of the starter in generated configurations")
class StarterBeanMatrixTest {

    private static final ApplicationContextRunner RUNNER = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(AetherDataFixersAutoConfiguration.class));

    @NotNull
    static LongStream seeds() {
        return LongStream.range(0, 100).map(index -> 0xBEA5L + index * 0x9E3779B97F4A7C15L);
    }

    /**
     * One generated configuration.
     */
    private record Setup(int bootstraps, boolean primaryBootstrap, boolean ownFixer, boolean actuator,
                         String enabled, int meterRegistries, boolean primaryMeterRegistry, boolean exposed,
                         boolean healthOff, boolean infoOff) {

        @NotNull
        static Setup generate(final long seed) {
            final SplittableRandom random = new SplittableRandom(seed);
            final int bootstraps = random.nextInt(3);
            final int meters = random.nextInt(3);
            return new Setup(bootstraps, bootstraps == 2 && random.nextBoolean(), random.nextInt(3) == 0,
                    random.nextInt(4) != 0, List.of("", "true", "false").get(random.nextInt(3)), meters,
                    meters == 2 && random.nextBoolean(), random.nextBoolean(), random.nextInt(4) == 0,
                    random.nextInt(4) == 0);
        }

        @NotNull
        ApplicationContextRunner runner() {
            ApplicationContextRunner runner = RUNNER;
            final List<Class<?>> configurations = new ArrayList<>();
            if (this.bootstraps == 1) {
                configurations.add(OneBootstrap.class);
            } else if (this.bootstraps == 2) {
                configurations.add(this.primaryBootstrap ? TwoBootstrapsOnePrimary.class : TwoBootstraps.class);
            }
            if (this.ownFixer) {
                configurations.add(OwnFixer.class);
            }
            if (this.meterRegistries == 1) {
                configurations.add(OneMeterRegistry.class);
            } else if (this.meterRegistries == 2) {
                configurations.add(this.primaryMeterRegistry ? TwoMeterRegistriesOnePrimary.class
                        : TwoMeterRegistries.class);
            }
            runner = runner.withUserConfiguration(configurations.toArray(Class<?>[]::new));
            if (!this.actuator) {
                runner = runner.withClassLoader(new FilteredClassLoader("org.springframework.boot.actuate"));
            }
            if (!this.enabled.isEmpty()) {
                runner = runner.withPropertyValues("aether.datafixers.enabled=" + this.enabled);
            }
            if (this.exposed) {
                runner = runner.withPropertyValues("management.endpoints.web.exposure.include=datafixers");
            }
            if (this.healthOff) {
                runner = runner.withPropertyValues("management.health.datafixer.enabled=false");
            }
            if (this.infoOff) {
                runner = runner.withPropertyValues("management.info.datafixer.enabled=false");
            }
            return runner;
        }

        /**
         * The beans the property reference promises for this configuration, by bean type, as bean counts.
         */
        @NotNull
        Map<String, Integer> expected() {
            final Map<String, Integer> beans = new TreeMap<>();
            final boolean on = !"false".equals(this.enabled);
            final boolean starterFixer = on && !this.ownFixer && (this.bootstraps == 1 || this.primaryBootstrap);
            final boolean fixer = this.ownFixer || starterFixer;
            final boolean starterBeans = on && fixer;
            beans.put("DataFixerRegistry", on && (this.bootstraps > 0 || this.ownFixer) ? 1 : 0);
            beans.put("AetherDataFixer", this.ownFixer || starterFixer ? 1 : 0);
            beans.put("MigrationService", starterBeans ? 1 : 0);
            beans.put("DataFixerEndpoint", starterBeans && this.actuator && this.exposed ? 1 : 0);
            beans.put("DataFixerHealthIndicator", starterBeans && this.actuator && !this.healthOff ? 1 : 0);
            beans.put("DataFixerInfoContributor", starterBeans && this.actuator && !this.infoOff ? 1 : 0);
            beans.put("MigrationMetrics", starterBeans && this.actuator
                    && (this.meterRegistries == 1 || this.primaryMeterRegistry) ? 1 : 0);
            beans.put("GsonOps", on ? 1 : 0);
            return beans;
        }
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("the starter creates exactly the beans of the table")
    void beansFollowTheTable(final long seed) {
        final Setup setup = Setup.generate(seed);

        setup.runner().run(context -> {
            assertThat(context).as("seed %d: %s", seed, setup).hasNotFailed();
            final Map<String, Integer> actual = new TreeMap<>();
            actual.put("DataFixerRegistry", context.getBeanNamesForType(DataFixerRegistry.class).length);
            actual.put("AetherDataFixer", context.getBeanNamesForType(AetherDataFixer.class).length);
            actual.put("MigrationService", context.getBeanNamesForType(MigrationService.class).length);
            actual.put("DataFixerEndpoint", context.getBeanNamesForType(DataFixerEndpoint.class).length);
            actual.put("DataFixerHealthIndicator", context.getBeanNamesForType(DataFixerHealthIndicator.class).length);
            actual.put("DataFixerInfoContributor", context.getBeanNamesForType(DataFixerInfoContributor.class).length);
            actual.put("MigrationMetrics", context.getBeanNamesForType(MigrationMetrics.class).length);
            actual.put("GsonOps", context.getBeanNamesForType(GsonOps.class).length);
            assertThat(actual).as("seed %d: %s", seed, setup).isEqualTo(setup.expected());
        });
    }

    @Configuration(proxyBeanMethods = false)
    static class OneBootstrap {
        @Bean
        @NotNull
        DataFixerBootstrap settingsBootstrap() {
            return new SettingsMigrations();
        }
    }

    @Configuration(proxyBeanMethods = false)
    static class TwoBootstraps {
        @Bean
        @NotNull
        DataFixerBootstrap gameBootstrap() {
            return new SettingsMigrations();
        }

        @Bean
        @NotNull
        DataFixerBootstrap userBootstrap() {
            return new SettingsMigrations();
        }
    }

    @Configuration(proxyBeanMethods = false)
    static class TwoBootstrapsOnePrimary {
        @Bean
        @Primary
        @NotNull
        DataFixerBootstrap gameBootstrap() {
            return new SettingsMigrations();
        }

        @Bean
        @NotNull
        DataFixerBootstrap userBootstrap() {
            return new SettingsMigrations();
        }
    }

    @Configuration(proxyBeanMethods = false)
    static class OwnFixer {
        @Bean
        @NotNull
        AetherDataFixer settingsFixer() {
            return new DataFixerRuntimeFactory().create(SettingsMigrations.CURRENT_VERSION, new SettingsMigrations());
        }
    }

    @Configuration(proxyBeanMethods = false)
    static class OneMeterRegistry {
        @Bean
        @NotNull
        MeterRegistry meterRegistry() {
            return new SimpleMeterRegistry();
        }
    }

    @Configuration(proxyBeanMethods = false)
    static class TwoMeterRegistries {
        @Bean
        @NotNull
        MeterRegistry firstRegistry() {
            return new SimpleMeterRegistry();
        }

        @Bean
        @NotNull
        MeterRegistry secondRegistry() {
            return new SimpleMeterRegistry();
        }
    }

    @Configuration(proxyBeanMethods = false)
    static class TwoMeterRegistriesOnePrimary {
        @Bean
        @Primary
        @NotNull
        MeterRegistry firstRegistry() {
            return new SimpleMeterRegistry();
        }

        @Bean
        @NotNull
        MeterRegistry secondRegistry() {
            return new SimpleMeterRegistry();
        }
    }
}
