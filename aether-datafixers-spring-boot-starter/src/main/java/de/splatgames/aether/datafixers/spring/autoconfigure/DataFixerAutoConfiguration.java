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

package de.splatgames.aether.datafixers.spring.autoconfigure;

import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.bootstrap.DataFixerBootstrap;
import de.splatgames.aether.datafixers.core.AetherDataFixer;
import de.splatgames.aether.datafixers.core.bootstrap.DataFixerRuntimeFactory;
import de.splatgames.aether.datafixers.spring.AetherDataFixersProperties;
import de.splatgames.aether.datafixers.spring.config.DataFixerDomainProperties;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.BeanFactoryUtils;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.boot.LazyInitializationExcludeFilter;
import org.springframework.boot.autoconfigure.condition.AnyNestedCondition;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnSingleCandidate;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Conditional;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.List;
import java.util.Map;

/**
 * Auto-configuration for {@link AetherDataFixer} beans from {@link DataFixerBootstrap} definitions.
 *
 * <p>This configuration class creates and registers the {@link AetherDataFixer} of an application
 * with one {@link DataFixerBootstrap} bean. An application with several domains declares one
 * {@link AetherDataFixer} bean per domain with {@link #createQualifiedFixer}.</p>
 *
 * <h2>Activation Conditions</h2>
 * <p>This auto-configuration is activated when all of the following conditions are met:</p>
 * <ul>
 *   <li>{@code aether.datafixers.enabled} is {@code true} (default)</li>
 *   <li>At least one {@link DataFixerBootstrap} bean or one {@link AetherDataFixer} bean is present
 *       in the context</li>
 * </ul>
 *
 * <h2>Single Bootstrap Setup</h2>
 * <p>For applications with a single data type or unified schema evolution, define one
 * bootstrap bean. The resulting {@link AetherDataFixer} will be registered as the primary
 * bean under the default domain.</p>
 * <pre>{@code
 * @Configuration
 * public class DataFixerConfig {
 *
 *     @Bean
 *     public DataFixerBootstrap myBootstrap() {
 *         return new MyDataFixerBootstrap();
 *     }
 * }
 * }</pre>
 *
 * <h2>Multi-Domain Setup</h2>
 * <p>For applications managing multiple independent data types, define one bootstrap bean and one
 * {@link AetherDataFixer} bean per domain. {@link #createQualifiedFixer} creates the fixer and
 * registers it in the {@link DataFixerRegistry} under the name of the domain. Bootstrap beans
 * alone create no fixer: the application starts, and a warning in the log says so.</p>
 * <pre>{@code
 * @Configuration
 * public class DataFixerConfig {
 *
 *     @Bean
 *     @Qualifier("game")
 *     public DataFixerBootstrap gameBootstrap() {
 *         return new GameDataBootstrap();
 *     }
 *
 *     @Bean
 *     @Qualifier("user")
 *     public DataFixerBootstrap userBootstrap() {
 *         return new UserDataBootstrap();
 *     }
 *
 *     @Bean
 *     @Qualifier("game")
 *     public AetherDataFixer gameFixer(
 *             @Qualifier("game") DataFixerBootstrap bootstrap,
 *             AetherDataFixersProperties properties,
 *             DataFixerRegistry registry) {
 *         return DataFixerAutoConfiguration.createQualifiedFixer(
 *             bootstrap, "game", properties, registry);
 *     }
 *
 *     @Bean
 *     @Qualifier("user")
 *     public AetherDataFixer userFixer(
 *             @Qualifier("user") DataFixerBootstrap bootstrap,
 *             AetherDataFixersProperties properties,
 *             DataFixerRegistry registry) {
 *         return DataFixerAutoConfiguration.createQualifiedFixer(
 *             bootstrap, "user", properties, registry);
 *     }
 * }
 * }</pre>
 * <p>A migration then names its domain:</p>
 * <pre>{@code
 * MigrationResult result = migrationService
 *     .migrate(data)
 *     .usingDomain("game")
 *     .from(100)
 *     .toLatest()
 *     .execute();
 * }</pre>
 *
 * <h2>Own DataFixer Bean</h2>
 * <p>An {@link AetherDataFixer} bean of the application replaces the one of this configuration, with
 * or without a bootstrap bean. It is not added to the {@link DataFixerRegistry} by itself, because
 * the name of its domain is not known. Create it with {@link #createQualifiedFixer}, or call
 * {@link DataFixerRegistry#register}, so that the
 * {@link de.splatgames.aether.datafixers.spring.service.MigrationService} finds it.</p>
 *
 * <h2>Version Resolution</h2>
 * <p>The current version for each DataFixer is resolved in the following order:</p>
 * <ol>
 *   <li><strong>Domain Properties:</strong> {@code aether.datafixers.domains.<domain>.current-version}</li>
 *   <li><strong>Bootstrap Constant:</strong> A public static {@code CURRENT_VERSION} field of type
 *       {@link DataVersion} in the bootstrap class</li>
 *   <li><strong>Default Version:</strong> {@code aether.datafixers.default-current-version}</li>
 * </ol>
 * <p>A {@code CURRENT_VERSION} field that is not static, is {@code null}, or has another type, such as
 * {@code int}, is ignored with a warning, and the next source counts.</p>
 * <p>If none of these sources provide a version, startup fails with an {@link IllegalStateException}.</p>
 *
 * <h2>Bootstrap Class with CURRENT_VERSION</h2>
 * <pre>{@code
 * public class GameDataBootstrap implements DataFixerBootstrap {
 *
 *     // This constant is automatically detected via reflection
 *     public static final DataVersion CURRENT_VERSION = new DataVersion(200);
 *
 *     @Override
 *     public void registerSchemas(SchemaRegistry schemas) {
 *         // Schema definitions
 *     }
 *
 *     @Override
 *     public void registerFixes(FixRegistrar fixes) {
 *         // Fix registrations
 *     }
 * }
 * }</pre>
 *
 * <h2>Configuration Properties</h2>
 * <pre>{@code
 * # application.yml
 * aether:
 *   datafixers:
 *     enabled: true                    # Enable auto-configuration (default: true)
 *     default-current-version: 100     # Fallback version for all domains
 *     domains:
 *       game:
 *         current-version: 200         # Override version for specific domain
 *       user:
 *         current-version: 150
 * }</pre>
 *
 * <h2>Injecting the DataFixer</h2>
 * <pre>{@code
 * // Single-domain setup (unqualified injection)
 * @Service
 * public class GameService {
 *     private final AetherDataFixer fixer;
 *
 *     public GameService(AetherDataFixer fixer) {
 *         this.fixer = fixer;
 *     }
 * }
 *
 * // Multi-domain setup (qualified injection)
 * @Service
 * public class MultiDomainService {
 *     private final AetherDataFixer gameFixer;
 *     private final AetherDataFixer userFixer;
 *
 *     public MultiDomainService(
 *             @Qualifier("game") AetherDataFixer gameFixer,
 *             @Qualifier("user") AetherDataFixer userFixer) {
 *         this.gameFixer = gameFixer;
 *         this.userFixer = userFixer;
 *     }
 * }
 * }</pre>
 *
 * <h2>Order of Configuration</h2>
 * <p>This configuration runs after {@link DynamicOpsAutoConfiguration} to ensure
 * that DynamicOps beans are available if needed. The registration happens in the
 * following order:</p>
 * <ol>
 *   <li>Create {@link DataFixerRegistry} bean</li>
 *   <li>Create the {@link AetherDataFixer} beans, also with lazy initialization</li>
 *   <li>Register each fixer in the registry</li>
 * </ol>
 *
 * @author Erik Pförtner
 * @see DataFixerBootstrap
 * @see AetherDataFixer
 * @see DataFixerRegistry
 * @see DataFixerRuntimeFactory
 * @see AetherDataFixersProperties
 * @since 0.4.0
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(
        prefix = "aether.datafixers",
        name = "enabled",
        havingValue = "true",
        matchIfMissing = true
)
@Conditional(DataFixerAutoConfiguration.OnBootstrapOrFixer.class)
@EnableConfigurationProperties(AetherDataFixersProperties.class)
public class DataFixerAutoConfiguration {

    /**
     * Logger for this configuration class.
     * Logs at INFO level for creation events and DEBUG for version resolution details.
     */
    private static final Logger LOG = LoggerFactory.getLogger(DataFixerAutoConfiguration.class);

    /**
     * Creates the central {@link DataFixerRegistry} bean for managing domain-to-fixer mappings.
     *
     * <p>The registry is created only if no other registry bean exists in the context.
     * It serves as the central repository for all DataFixer instances and is used by
     * the {@link de.splatgames.aether.datafixers.spring.service.MigrationService} and
     * actuator components.</p>
     *
     * @return a new DataFixerRegistry instance
     */
    @Bean
    @ConditionalOnMissingBean
    @NotNull
    public DataFixerRegistry dataFixerRegistry() {
        return new DataFixerRegistry();
    }

    /**
     * Keeps all {@link AetherDataFixer} beans out of the lazy initialization.
     *
     * <p>A fixer enters the {@link DataFixerRegistry} when its bean is created, and nothing else asks
     * for that bean. With {@code spring.main.lazy-initialization=true}, the registry would stay empty
     * without this filter.</p>
     *
     * @return the filter for beans of type {@link AetherDataFixer}
     */
    @Bean
    @NotNull
    static LazyInitializationExcludeFilter aetherDataFixerLazyInitializationExcludeFilter() {
        return LazyInitializationExcludeFilter.forBeanTypes(AetherDataFixer.class);
    }

    /**
     * Warns if there are several {@link DataFixerBootstrap} beans, but no {@link AetherDataFixer} bean.
     *
     * <p>The check runs before any other bean is created, so the warning is in the log even if the
     * application does not start because a class needs the missing
     * {@link de.splatgames.aether.datafixers.spring.service.MigrationService}. It reads only the names
     * and types of the beans and creates none of them.</p>
     *
     * @return the post-processor that checks the bean definitions
     */
    @Bean
    @NotNull
    static BeanFactoryPostProcessor bootstrapsWithoutFixerCheck() {
        return beanFactory -> {
            final String[] bootstraps = BeanFactoryUtils.beanNamesForTypeIncludingAncestors(
                    beanFactory, DataFixerBootstrap.class, true, false);
            final String[] fixers = BeanFactoryUtils.beanNamesForTypeIncludingAncestors(
                    beanFactory, AetherDataFixer.class, true, false);
            if (bootstraps.length > 1 && fixers.length == 0) {
                LOG.warn("Found {} DataFixerBootstrap beans {} but no AetherDataFixer bean. Declare one "
                                + "AetherDataFixer bean per domain with "
                                + "DataFixerAutoConfiguration.createQualifiedFixer(...).",
                        bootstraps.length, List.of(bootstraps));
            }
        };
    }

    /**
     * Creates the primary {@link AetherDataFixer} bean for single-bootstrap setups.
     *
     * <p>This bean is created when the application context has one {@link DataFixerBootstrap}
     * bean, or one that is primary (detected by {@code @ConditionalOnSingleCandidate}).
     * The fixer is marked as {@code @Primary} and registered under the default domain.</p>
     *
     * <p><b>Activation Conditions</b></p>
     * <ul>
     *   <li>One DataFixerBootstrap bean in context, or several with one marked as {@code @Primary}</li>
     *   <li>No AetherDataFixer bean already defined</li>
     * </ul>
     *
     * @param bootstrap  the single DataFixerBootstrap bean from the context
     * @param properties the configuration properties for version resolution
     * @param registry   the DataFixer registry for domain registration
     * @return the configured and registered AetherDataFixer instance
     */
    @Bean
    @Primary
    @ConditionalOnSingleCandidate(DataFixerBootstrap.class)
    @ConditionalOnMissingBean(AetherDataFixer.class)
    @NotNull
    public AetherDataFixer aetherDataFixer(@NotNull final DataFixerBootstrap bootstrap,
                                           @NotNull final AetherDataFixersProperties properties,
                                           @NotNull final DataFixerRegistry registry) {
        LOG.info("Creating primary AetherDataFixer from bootstrap: {}",
                bootstrap.getClass().getName());

        final DataVersion version = resolveVersion(bootstrap, properties, DataFixerRegistry.DEFAULT_DOMAIN);
        final AetherDataFixer fixer = createFixer(version, bootstrap);

        registry.register(DataFixerRegistry.DEFAULT_DOMAIN, fixer);

        LOG.info("AetherDataFixer created with current version: {}", version.getVersion());
        return fixer;
    }

    /**
     * Factory method for creating {@link AetherDataFixer} instances from qualified bootstrap beans.
     *
     * <p>This static method is designed to be called from user-defined configuration classes
     * when setting up multi-domain DataFixer configurations. It handles version resolution,
     * fixer creation, and registry registration in a single operation.</p>
     *
     * <p><b>Usage Example</b></p>
     * <pre>{@code
     * @Configuration
     * public class MultiDomainConfig {
     *
     *     @Bean("gameDataFixer")
     *     @Qualifier("game")
     *     public AetherDataFixer gameDataFixer(
     *             @Qualifier("game") DataFixerBootstrap bootstrap,
     *             AetherDataFixersProperties properties,
     *             DataFixerRegistry registry) {
     *         return DataFixerAutoConfiguration.createQualifiedFixer(
     *             bootstrap, "game", properties, registry);
     *     }
     * }
     * }</pre>
     *
     * @param bootstrap  the qualified bootstrap bean to create the fixer from
     * @param qualifier  the domain qualifier name (used for registry and logging)
     * @param properties the configuration properties for version resolution
     * @param registry   the DataFixer registry for domain registration
     * @return the configured and registered AetherDataFixer instance
     * @throws IllegalStateException if the version cannot be determined for the domain
     */
    @NotNull
    public static AetherDataFixer createQualifiedFixer(@NotNull final DataFixerBootstrap bootstrap,
                                                       @NotNull final String qualifier,
                                                       @NotNull final AetherDataFixersProperties properties,
                                                       @NotNull final DataFixerRegistry registry) {
        LOG.info("Creating AetherDataFixer for domain '{}' from bootstrap: {}",
                qualifier, bootstrap.getClass().getName());

        final DataVersion version = resolveVersion(bootstrap, properties, qualifier);
        final AetherDataFixer fixer = createFixer(version, bootstrap);

        registry.register(qualifier, fixer);

        LOG.info("AetherDataFixer for domain '{}' created with version: {}",
                qualifier, version.getVersion());
        return fixer;
    }

    /**
     * Creates an {@link AetherDataFixer} instance using the {@link DataFixerRuntimeFactory}.
     *
     * <p>This method encapsulates the factory invocation for consistent fixer creation
     * across all code paths.</p>
     *
     * @param version   the current version to initialize the fixer with
     * @param bootstrap the bootstrap containing schema and fix definitions
     * @return a fully initialized AetherDataFixer instance
     */
    @NotNull
    private static AetherDataFixer createFixer(@NotNull final DataVersion version,
                                               @NotNull final DataFixerBootstrap bootstrap) {
        return new DataFixerRuntimeFactory().create(version, bootstrap);
    }

    /**
     * Resolves the current schema version for a specific domain.
     *
     * <p>This method implements a cascading version resolution strategy that checks
     * multiple sources in priority order. This allows for flexible version configuration
     * from properties while supporting convention-based defaults.</p>
     *
     * <p><b>Resolution Order</b></p>
     * <ol>
     *   <li><strong>Domain Properties:</strong> {@code aether.datafixers.domains.<domain>.current-version}
     *       - Highest priority, allows per-domain override</li>
     *   <li><strong>Bootstrap Constant:</strong> A public static {@code CURRENT_VERSION} field of type
     *       {@link DataVersion} in the bootstrap class - Convention-based default</li>
     *   <li><strong>Global Default:</strong> {@code aether.datafixers.default-current-version}
     *       - Fallback for all domains</li>
     * </ol>
     *
     * <p><b>Error Handling</b></p>
     * <p>If none of the sources provide a version, this method throws an {@link IllegalStateException}
     * with a detailed message explaining the available configuration options.</p>
     *
     * @param bootstrap  the bootstrap to resolve version for
     * @param properties the configuration properties to check
     * @param domain     the domain name (for property lookup and error messages)
     * @return the resolved DataVersion
     * @throws IllegalStateException if version cannot be determined from any source
     */
    @NotNull
    private static DataVersion resolveVersion(@NotNull final DataFixerBootstrap bootstrap,
                                              @NotNull final AetherDataFixersProperties properties,
                                              @NotNull final String domain) {
        // 1. Check domain-specific properties
        final Map<String, DataFixerDomainProperties> domains = properties.getDomains();
        final DataFixerDomainProperties domainProps = domains.get(domain);
        if (domainProps != null && domainProps.getCurrentVersion() != null) {
            LOG.debug("Using version from properties for domain '{}': {}",
                    domain, domainProps.getCurrentVersion());
            return new DataVersion(domainProps.getCurrentVersion());
        }

        // 2. Try to find CURRENT_VERSION constant via reflection
        final DataVersion constant = readVersionConstant(bootstrap.getClass());
        if (constant != null) {
            LOG.debug("Using CURRENT_VERSION constant from bootstrap for domain '{}': {}",
                    domain, constant.getVersion());
            return constant;
        }

        // 3. Fall back to default version
        final Integer defaultVersion = properties.getDefaultCurrentVersion();
        if (defaultVersion != null) {
            LOG.debug("Using default version for domain '{}': {}", domain, defaultVersion);
            return new DataVersion(defaultVersion);
        }

        throw new IllegalStateException(
                "Cannot determine current version for domain '" + domain + "'. " +
                "Either define a CURRENT_VERSION constant in your bootstrap class (" +
                bootstrap.getClass().getName() + "), " +
                "or configure 'aether.datafixers.domains." + domain + ".current-version' " +
                "or 'aether.datafixers.default-current-version' in your application properties."
        );
    }

    /**
     * Reads the {@code CURRENT_VERSION} constant of a bootstrap class.
     *
     * <p>A public field with this name that cannot be used is reported with a warning.</p>
     *
     * @param bootstrapClass the class of the bootstrap
     * @return the version, or {@code null} if the class has no usable constant
     */
    @Nullable
    private static DataVersion readVersionConstant(@NotNull final Class<?> bootstrapClass) {
        final String problem;
        try {
            final Field field = bootstrapClass.getField("CURRENT_VERSION");
            if (!DataVersion.class.isAssignableFrom(field.getType())) {
                problem = field.getType().getTypeName();
            } else if (!Modifier.isStatic(field.getModifiers())) {
                problem = "not static";
            } else {
                final DataVersion version = (DataVersion) field.get(null);
                if (version != null) {
                    return version;
                }
                problem = "null";
            }
        } catch (final NoSuchFieldException e) {
            LOG.debug("No CURRENT_VERSION field found in bootstrap: {}", bootstrapClass.getName());
            return null;
        } catch (final IllegalAccessException e) {
            LOG.warn("Cannot access CURRENT_VERSION field in bootstrap: {}", bootstrapClass.getName());
            return null;
        }
        LOG.warn("Ignoring CURRENT_VERSION in {}: it must be a public static DataVersion, but is {}.",
                bootstrapClass.getName(), problem);
        return null;
    }

    /**
     * Matches if the context has a {@link DataFixerBootstrap} bean or an {@link AetherDataFixer} bean.
     *
     * <p>The service and the actuator components need the {@link DataFixerRegistry} for every
     * {@link AetherDataFixer} bean, also for one that the application creates without a bootstrap bean.</p>
     *
     * @author Erik Pförtner
     * @since 1.0.0
     */
    static class OnBootstrapOrFixer extends AnyNestedCondition {

        /**
         * Creates the condition. It is evaluated when beans are registered, because it depends on beans.
         */
        OnBootstrapOrFixer() {
            super(ConfigurationPhase.REGISTER_BEAN);
        }

        /**
         * Matches if there is a bootstrap bean.
         *
         * @author Erik Pförtner
         * @since 1.0.0
         */
        @ConditionalOnBean(DataFixerBootstrap.class)
        static class OnBootstrap {
        }

        /**
         * Matches if there is a fixer bean.
         *
         * @author Erik Pförtner
         * @since 1.0.0
         */
        @ConditionalOnBean(AetherDataFixer.class)
        static class OnFixer {
        }
    }
}
