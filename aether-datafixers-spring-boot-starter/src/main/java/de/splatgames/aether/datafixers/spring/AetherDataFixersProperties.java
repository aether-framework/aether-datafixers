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

import com.google.common.base.Preconditions;
import de.splatgames.aether.datafixers.spring.config.DataFixerDomainProperties;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.HashMap;
import java.util.Map;

/**
 * Configuration properties for the Aether Datafixers Spring Boot integration.
 *
 * <p>The starter has three properties. All of them are optional, because the current version of a
 * domain normally comes from the {@code CURRENT_VERSION} constant of its bootstrap.</p>
 *
 * <h2>Property Prefix</h2>
 * <p>All properties are prefixed with {@code aether.datafixers}.</p>
 *
 * <h2>Configuration Example (application.yml)</h2>
 * <pre>{@code
 * aether:
 *   datafixers:
 *     enabled: true
 *     default-current-version: 200
 *     domains:
 *       game:
 *         current-version: 200
 *       user:
 *         current-version: 150
 * }</pre>
 *
 * <h2>Configuration Example (application.properties)</h2>
 * <pre>{@code
 * aether.datafixers.enabled=true
 * aether.datafixers.default-current-version=200
 * aether.datafixers.domains.game.current-version=200
 * aether.datafixers.domains.user.current-version=150
 * }</pre>
 *
 * <h2>Property Reference</h2>
 * <table border="1">
 *   <caption>Available Configuration Properties</caption>
 *   <tr><th>Property</th><th>Type</th><th>Default</th><th>Description</th></tr>
 *   <tr><td>enabled</td><td>boolean</td><td>true</td><td>Enable/disable auto-configuration</td></tr>
 *   <tr><td>default-current-version</td><td>Integer</td><td>null</td><td>Fallback version number</td></tr>
 *   <tr><td>domains.&lt;name&gt;.current-version</td><td>Integer</td><td>null</td>
 *       <td>Version number of one domain</td></tr>
 * </table>
 *
 * <p>The actuator components and the meters are controlled with the properties of Spring Boot, for
 * example {@code management.metrics.enable.aether.datafixers=false}.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>This class is mutable and not thread-safe. It is designed to be configured
 * during application startup and should not be modified at runtime.</p>
 *
 * @author Erik Pförtner
 * @see AetherDataFixersAutoConfiguration
 * @see DataFixerDomainProperties
 * @since 0.4.0
 */
@ConfigurationProperties(prefix = "aether.datafixers")
public class AetherDataFixersProperties {

    /**
     * Flag to enable or disable Aether Datafixers auto-configuration.
     *
     * <p>When set to {@code false}, no DataFixer beans will be automatically
     * created, allowing for manual configuration or complete disabling of
     * the functionality.</p>
     */
    private boolean enabled = true;

    /**
     * The default current version used as fallback when not specified elsewhere.
     *
     * <p>Version resolution priority:</p>
     * <ol>
     *   <li>Domain-specific version ({@code domains.<name>.current-version})</li>
     *   <li>Bootstrap's {@code CURRENT_VERSION} constant</li>
     *   <li>This default value</li>
     * </ol>
     */
    @Nullable
    private Integer defaultCurrentVersion;

    /**
     * Per-domain configuration map for multi-domain setups.
     *
     * <p>Each entry maps a domain name to its specific configuration,
     * allowing different DataFixer instances to have independent settings.</p>
     */
    @NotNull
    private Map<String, DataFixerDomainProperties> domains = new HashMap<>();

    /**
     * Returns whether the Aether Datafixers auto-configuration is enabled.
     *
     * <p>When disabled, no automatic bean creation occurs, and the application
     * must configure DataFixer beans manually if needed.</p>
     *
     * @return {@code true} if auto-configuration is enabled, {@code false} otherwise
     */
    public boolean isEnabled() {
        return this.enabled;
    }

    /**
     * Sets whether the Aether Datafixers auto-configuration is enabled.
     *
     * @param enabled {@code true} to enable auto-configuration, {@code false} to disable
     */
    public void setEnabled(final boolean enabled) {
        this.enabled = enabled;
    }

    /**
     * Returns the default current version number.
     *
     * <p>This value is used as a fallback when the version cannot be determined
     * from domain configuration or the bootstrap class.</p>
     *
     * @return the default version number, or {@code null} if not configured
     */
    @Nullable
    public Integer getDefaultCurrentVersion() {
        return this.defaultCurrentVersion;
    }

    /**
     * Sets the default current version number.
     *
     * <p>Set to {@code null} to disable the fallback and require explicit
     * version configuration in each domain or bootstrap.</p>
     *
     * @param defaultCurrentVersion the version number, or {@code null} to disable fallback
     */
    public void setDefaultCurrentVersion(@Nullable final Integer defaultCurrentVersion) {
        this.defaultCurrentVersion = defaultCurrentVersion;
    }

    /**
     * Returns the per-domain configuration map.
     *
     * <p>This map allows configuring multiple DataFixer domains with individual
     * settings. The map keys are domain names (as passed to {@code createQualifiedFixer}),
     * and the values contain domain-specific configuration.</p>
     *
     * @return the mutable domain configuration map, never {@code null}
     */
    @SuppressFBWarnings(
            value = "EI_EXPOSE_REP",
            justification = "Spring @ConfigurationProperties requires mutable getters for property binding."
    )
    @NotNull
    public Map<String, DataFixerDomainProperties> getDomains() {
        return this.domains;
    }

    /**
     * Sets the per-domain configuration map.
     *
     * @param domains the domain configuration map, must not be {@code null}
     * @throws NullPointerException if domains is {@code null}
     */
    public void setDomains(@NotNull final Map<String, DataFixerDomainProperties> domains) {
        this.domains = Preconditions.checkNotNull(domains, "domains must not be null");
    }
}
