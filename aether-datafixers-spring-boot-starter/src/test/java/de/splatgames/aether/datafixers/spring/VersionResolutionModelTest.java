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
import de.splatgames.aether.datafixers.api.fix.FixRegistrar;
import de.splatgames.aether.datafixers.api.schema.SchemaRegistry;
import de.splatgames.aether.datafixers.core.AetherDataFixer;
import de.splatgames.aether.datafixers.spring.autoconfigure.DataFixerAutoConfiguration;
import de.splatgames.aether.datafixers.spring.autoconfigure.DataFixerRegistry;
import de.splatgames.aether.datafixers.spring.docs.settings.SettingsMigrations;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
import java.util.stream.LongStream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Checks the order in which the starter finds the current version of a domain, on generated combinations: the
 * property of the domain, then the constant {@code CURRENT_VERSION} of the bootstrap, then the default property; the
 * application does not start without one of them or with a negative version.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("Current version of a domain in generated configurations")
class VersionResolutionModelTest {

    private static final ApplicationContextRunner RUNNER = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(AetherDataFixersAutoConfiguration.class));

    private static final List<Integer> VERSIONS = List.of(-1, 0, 1, 2, 3, 7);

    @NotNull
    static LongStream seeds() {
        return LongStream.range(0, 60).map(index -> 0x5E75L + index * 0x9E3779B97F4A7C15L);
    }

    /**
     * The settings fixes without a constant for the version.
     */
    static class WithoutConstant implements DataFixerBootstrap {

        private final SettingsMigrations migrations = new SettingsMigrations();

        @Override
        public void registerSchemas(@NotNull final SchemaRegistry schemas) {
            this.migrations.registerSchemas(schemas);
        }

        @Override
        public void registerFixes(@NotNull final FixRegistrar fixes) {
            this.migrations.registerFixes(fixes);
        }
    }

    /**
     * One domain created with {@code createQualifiedFixer}; the domain name and the bootstrap come from properties.
     */
    @Configuration(proxyBeanMethods = false)
    static class QualifiedDomain {
        @Bean
        @NotNull
        AetherDataFixer domainFixer(@NotNull @Value("${test.domain}") final String domain,
                                    @Value("${test.constant}") final boolean constant,
                                    @NotNull final AetherDataFixersProperties properties,
                                    @NotNull final DataFixerRegistry registry) {
            return DataFixerAutoConfiguration.createQualifiedFixer(
                    constant ? new SettingsMigrations() : new WithoutConstant(), domain, properties, registry);
        }
    }

    @Nullable
    private static Integer pick(@NotNull final SplittableRandom random) {
        return random.nextInt(3) == 0 ? null : VERSIONS.get(random.nextInt(VERSIONS.size()));
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("the property of the domain wins over the constant, which wins over the default property")
    void versionFollowsTheOrder(final long seed) {
        final SplittableRandom random = new SplittableRandom(seed);
        final String domain = List.of("settings", "profile", "user_data", "game-state").get(random.nextInt(4));
        final boolean constant = random.nextBoolean();
        @Nullable final Integer domainVersion = pick(random);
        @Nullable final Integer defaultVersion = pick(random);
        final List<String> properties = new ArrayList<>(List.of("test.domain=" + domain, "test.constant=" + constant));
        if (domainVersion != null) {
            properties.add("aether.datafixers.domains." + domain + ".current-version=" + domainVersion);
        }
        if (defaultVersion != null) {
            properties.add("aether.datafixers.default-current-version=" + defaultVersion);
        }
        @Nullable final Integer expected = domainVersion != null ? domainVersion
                : constant ? Integer.valueOf(SettingsMigrations.CURRENT_VERSION.getVersion()) : defaultVersion;
        final String what = "seed " + seed + ": " + properties;

        RUNNER.withUserConfiguration(QualifiedDomain.class).withPropertyValues(properties.toArray(String[]::new))
                .run(context -> {
                    if (expected == null || expected < 0) {
                        assertThat(context).as(what).hasFailed();
                    } else {
                        assertThat(context).as(what).hasNotFailed();
                        assertThat(context.getBean(DataFixerRegistry.class).require(domain).currentVersion()
                                .getVersion()).as(what).isEqualTo(expected);
                    }
                });
    }

    @Test
    @DisplayName("the property of a domain whose name has capitals is found")
    void propertyOfCamelCaseDomainIsFound() {
        RUNNER.withUserConfiguration(QualifiedDomain.class)
                .withPropertyValues("test.domain=userData", "test.constant=true",
                        "aether.datafixers.domains.userData.current-version=1")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean(DataFixerRegistry.class).require("userData").currentVersion()
                            .getVersion()).isEqualTo(1);
                });
    }
}
