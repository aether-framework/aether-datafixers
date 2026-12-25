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

package de.splatgames.aether.datafixers.spring.actuator;

import com.google.common.base.Preconditions;
import de.splatgames.aether.datafixers.api.diagnostic.FieldOperation;
import de.splatgames.aether.datafixers.api.diagnostic.FixExecution;
import de.splatgames.aether.datafixers.api.diagnostic.MigrationReport;
import de.splatgames.aether.datafixers.api.diagnostic.RuleApplication;
import de.splatgames.aether.datafixers.core.AetherDataFixer;
import de.splatgames.aether.datafixers.spring.autoconfigure.DataFixerRegistry;
import de.splatgames.aether.datafixers.spring.service.DiagnosticReportStore;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.boot.actuate.endpoint.annotation.Endpoint;
import org.springframework.boot.actuate.endpoint.annotation.ReadOperation;
import org.springframework.boot.actuate.endpoint.annotation.Selector;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Custom Spring Boot Actuator endpoint for comprehensive DataFixer management and monitoring.
 *
 * <p>This endpoint provides detailed operational visibility into registered DataFixer instances,
 * exposing version information, health status, and domain details through a RESTful API.
 * It is accessible at {@code /actuator/datafixers} when properly configured.</p>
 *
 * <h2>Available Operations</h2>
 * <table class="striped">
 *   <caption>Endpoint Operations</caption>
 *   <tr>
 *     <th>HTTP Method</th>
 *     <th>Path</th>
 *     <th>Description</th>
 *   </tr>
 *   <tr>
 *     <td>GET</td>
 *     <td>/actuator/datafixers</td>
 *     <td>Returns summary of all registered domains with versions and status</td>
 *   </tr>
 *   <tr>
 *     <td>GET</td>
 *     <td>/actuator/datafixers/{domain}</td>
 *     <td>Returns detailed information for a specific domain (404 if not found)</td>
 *   </tr>
 * </table>
 *
 * <h2>Response Examples</h2>
 *
 * <h3>Summary Response (GET /actuator/datafixers)</h3>
 * <pre>{@code
 * {
 *   "domains": {
 *     "default": {
 *       "currentVersion": 200,
 *       "status": "UP",
 *       "error": null
 *     },
 *     "game": {
 *       "currentVersion": 150,
 *       "status": "UP",
 *       "error": null
 *     }
 *   }
 * }
 * }</pre>
 *
 * <h3>Domain Details Response (GET /actuator/datafixers/game)</h3>
 * <pre>{@code
 * {
 *   "domain": "game",
 *   "currentVersion": 150,
 *   "status": "UP",
 *   "error": null,
 *   "lastDiagnostics": null
 * }
 * }</pre>
 * <p>{@code error} and {@code lastDiagnostics} are always there. After a migration with
 * {@code withDiagnostics()}, {@code lastDiagnostics} describes the last one of this domain, see
 * {@link FieldDiagnosticsSummary}.</p>
 *
 * <h3>Error Response (Domain Failure)</h3>
 * <pre>{@code
 * {
 *   "domain": "game",
 *   "currentVersion": -1,
 *   "status": "DOWN",
 *   "error": "Schema not initialized",
 *   "lastDiagnostics": null
 * }
 * }</pre>
 *
 * <h2>Configuration</h2>
 * <p>To expose this endpoint, configure Spring Boot Actuator:</p>
 * <pre>{@code
 * # application.yml
 * management:
 *   endpoints:
 *     web:
 *       exposure:
 *         include: health, info, datafixers  # Include custom endpoint
 *   endpoint:
 *     datafixers:
 *       enabled: true                         # Enable endpoint (default: true)
 * }</pre>
 *
 * <h2>Security Considerations</h2>
 * <p>This endpoint exposes internal version information. In production environments,
 * consider securing it with Spring Security:</p>
 * <pre>{@code
 * @Configuration
 * public class ActuatorSecurityConfig {
 *
 *     @Bean
 *     public SecurityFilterChain actuatorSecurity(HttpSecurity http) throws Exception {
 *         return http
 *             .securityMatcher(EndpointRequest.toAnyEndpoint())
 *             .authorizeHttpRequests(auth -> auth
 *                 .requestMatchers(EndpointRequest.to("health", "info")).permitAll()
 *                 .requestMatchers(EndpointRequest.to("datafixers")).hasRole("ADMIN")
 *                 .anyRequest().authenticated()
 *             )
 *             .httpBasic(Customizer.withDefaults())
 *             .build();
 *     }
 * }
 * }</pre>
 *
 * <h2>Use Cases</h2>
 * <ul>
 *   <li><strong>Operational Monitoring:</strong> Track schema versions across deployments</li>
 *   <li><strong>Debugging:</strong> Verify domain configuration in running applications</li>
 *   <li><strong>Automation:</strong> Query version info in deployment scripts</li>
 *   <li><strong>Alerting:</strong> Monitor for DOWN domains in production</li>
 * </ul>
 *
 * <h2>Thread Safety</h2>
 * <p>This class is thread-safe. All operations are read-only and the underlying
 * {@link DataFixerRegistry} uses thread-safe data structures.</p>
 *
 * @author Erik Pförtner
 * @see Endpoint
 * @see DataFixerRegistry
 * @see de.splatgames.aether.datafixers.spring.autoconfigure.ActuatorAutoConfiguration
 * @since 0.4.0
 */
@Endpoint(id = "datafixers")
public class DataFixerEndpoint {

    /**
     * Registry containing all DataFixer instances to expose through this endpoint.
     */
    private final DataFixerRegistry registry;

    /**
     * Optional store for diagnostic reports. May be null if no DefaultMigrationService
     * is available.
     */
    @Nullable
    private final DiagnosticReportStore diagnosticReportStore;

    /**
     * Creates a new DataFixerEndpoint with the specified registry.
     *
     * <p>The endpoint will expose information about all DataFixers registered
     * in the provided registry through its operations. No diagnostic report
     * store is attached; field-level diagnostics will not be available.</p>
     *
     * @param registry the DataFixer registry containing all domain fixers,
     *                 must not be {@code null}
     * @throws NullPointerException if registry is {@code null}
     */
    public DataFixerEndpoint(@NotNull final DataFixerRegistry registry) {
        this(registry, null);
    }

    /**
     * Creates a new DataFixerEndpoint with the specified registry and diagnostic report store.
     *
     * <p>The endpoint will expose information about all DataFixers registered
     * in the provided registry. When a diagnostic report store is provided,
     * the domain details response will include field-level operation summaries
     * from the most recent diagnostic migration.</p>
     *
     * @param registry              the DataFixer registry containing all domain fixers,
     *                              must not be {@code null}
     * @param diagnosticReportStore the store for diagnostic reports, may be {@code null}
     * @throws NullPointerException if registry is {@code null}
     * @since 1.0.0
     */
    public DataFixerEndpoint(@NotNull final DataFixerRegistry registry,
                             @Nullable final DiagnosticReportStore diagnosticReportStore) {
        this.registry = Preconditions.checkNotNull(registry, "registry must not be null");
        this.diagnosticReportStore = diagnosticReportStore;
    }

    /**
     * Returns summary information for all registered DataFixer domains.
     *
     * <p>This operation provides a high-level overview of all registered domains,
     * including their current schema version and operational status. It is useful
     * for quick health checks and monitoring dashboards.</p>
     *
     * <p><b>Response Structure</b></p>
     * <p>The response includes a map of domain names to their summaries, where each
     * summary contains:</p>
     * <ul>
     *   <li>{@code currentVersion} - The current schema version (or -1 on error)</li>
     *   <li>{@code status} - "UP" if operational, or "DOWN" on failure</li>
     *   <li>{@code error} - The message of the failure, or {@code null}</li>
     * </ul>
     *
     * @return the summary response containing all domain information
     */
    @NotNull
    @ReadOperation
    public DataFixersSummary summary() {
        final Map<String, DomainSummary> domains = new LinkedHashMap<>();

        for (final Map.Entry<String, AetherDataFixer> entry : this.registry.getAll().entrySet()) {
            final String domain = entry.getKey();
            final AetherDataFixer fixer = entry.getValue();

            try {
                domains.put(domain, new DomainSummary(
                        fixer.currentVersion().getVersion(),
                        "UP",
                        null
                ));
            } catch (final Exception e) {
                domains.put(domain, new DomainSummary(
                        -1,
                        "DOWN",
                        e.getMessage()
                ));
            }
        }

        return new DataFixersSummary(domains);
    }

    /**
     * Returns detailed information for a specific DataFixer domain.
     *
     * <p>This operation provides comprehensive details about a single domain,
     * identified by its name. If the domain is not registered, Spring Boot
     * returns a 404 Not Found response.</p>
     *
     * <p><b>Path Parameter</b></p>
     * <p>The {@code domain} parameter is extracted from the URL path using the
     * {@link Selector} annotation. For example, {@code /actuator/datafixers/game}
     * would query the "game" domain.</p>
     *
     * <p><b>Response Structure</b></p>
     * <ul>
     *   <li>{@code domain} - The domain name (echoed back for clarity)</li>
     *   <li>{@code currentVersion} - The current schema version (or -1 on error)</li>
     *   <li>{@code status} - "UP" if operational, or "DOWN" on failure</li>
     *   <li>{@code error} - The message of the failure, or {@code null}</li>
     *   <li>{@code lastDiagnostics} - Summary of the last migration with diagnostics, or {@code null}</li>
     * </ul>
     *
     * @param domain the domain name to retrieve details for
     * @return the domain details including version and status, or {@code null} if
     *         the domain is not registered (results in HTTP 404)
     */
    @ReadOperation
    @Nullable
    public DomainDetails domainDetails(@NotNull @Selector final String domain) {
        final AetherDataFixer fixer = this.registry.get(domain);
        if (fixer == null) {
            // Returning null from @ReadOperation with @Selector produces HTTP 404
            // (Spring Boot Actuator convention for missing resources)
            return null;
        }

        try {
            // Build field diagnostics summary if available
            final FieldDiagnosticsSummary fieldDiagnostics =
                    this.diagnosticReportStore != null
                            ? this.diagnosticReportStore.get(domain)
                                    .map(DataFixerEndpoint::buildFieldDiagnosticsSummary)
                                    .orElse(null)
                            : null;

            return new DomainDetails(
                    domain,
                    fixer.currentVersion().getVersion(),
                    "UP",
                    null,
                    fieldDiagnostics
            );
        } catch (final Exception e) {
            return new DomainDetails(
                    domain,
                    -1,
                    "DOWN",
                    e.getMessage(),
                    null
            );
        }
    }

    /**
     * Builds a field diagnostics summary from a migration report.
     *
     * @param report the migration report to summarize
     * @return the field diagnostics summary
     */
    @NotNull
    private static FieldDiagnosticsSummary buildFieldDiagnosticsSummary(@NotNull final MigrationReport report) {
        final List<FieldOperationSummary> operations = report.fixExecutions().stream()
                .flatMap(fix -> fix.allFieldOperations().stream()
                        .map(op -> new FieldOperationSummary(
                                op.operationType().name(),
                                op.fieldPathString(),
                                op.targetFieldName(),
                                op.description()
                        )))
                .toList();

        return new FieldDiagnosticsSummary(
                report.fromVersion().getVersion(),
                report.toVersion().getVersion(),
                report.totalDuration().toMillis(),
                report.fixCount(),
                report.totalFieldOperationCount(),
                operations
        );
    }

    /**
     * Response object containing summary information for all registered DataFixer domains.
     *
     * <p>This record represents the root response returned by the {@link #summary()}
     * operation. It wraps a map of domain names to their respective summary objects,
     * providing a complete overview of all registered DataFixers.</p>
     *
     * <p><b>JSON Serialization</b></p>
     * <p>When serialized to JSON, this record produces:</p>
     * <pre>{@code
     * {
     *   "domains": {
     *     "domain1": { "currentVersion": 100, "status": "UP", "error": null },
     *     "domain2": { "currentVersion": 200, "status": "UP", "error": null }
     *   }
     * }
     * }</pre>
     *
     * @param domains map of domain names to their summary information,
     *                preserves insertion order when using LinkedHashMap
     * @author Erik Pförtner
     * @since 0.4.0
     */
    public record DataFixersSummary(Map<String, DomainSummary> domains) {

        /**
         * Compact constructor that creates a defensive copy of the domains map.
         *
         * @param domains map of domain names to their summary information; may be {@code null}, in which case an empty
         *                map is used
         */
        public DataFixersSummary {
            domains = domains != null ? Map.copyOf(domains) : Map.of();
        }
    }

    /**
     * Summary information for a single DataFixer domain.
     *
     * <p>This record provides a concise overview of a domain's state, including
     * its current schema version and operational status. It is used as the value
     * type in the {@link DataFixersSummary#domains()} map.</p>
     *
     * <p><b>Status Values</b></p>
     * <ul>
     *   <li>{@code "UP"} - The DataFixer is operational and responding normally</li>
     *   <li>{@code "DOWN"} - The DataFixer failed; see {@code error} for details</li>
     * </ul>
     *
     * <p><b>Version Semantics</b></p>
     * <ul>
     *   <li>Positive values: Valid schema version</li>
     *   <li>{@code -1}: Indicates an error occurred while reading the version</li>
     * </ul>
     *
     * @param currentVersion the current schema version of the domain, or -1 on error
     * @param status         the operational status ("UP" or "DOWN")
     * @param error          the error message if status is "DOWN", or {@code null} if healthy
     * @author Erik Pförtner
     * @since 0.4.0
     */
    public record DomainSummary(int currentVersion, String status, @Nullable String error) {
    }

    /**
     * Detailed information for a single DataFixer domain.
     *
     * <p>This record provides comprehensive details about a specific domain,
     * returned by the {@link #domainDetails(String)} operation. It includes
     * the domain name for clarity, version, status information, and optionally
     * field-level diagnostics from the most recent diagnostic migration.</p>
     *
     * <p><b>JSON Serialization</b></p>
     * <p>When serialized to JSON, this record produces:</p>
     * <pre>{@code
     * {
     *   "domain": "game",
     *   "currentVersion": 150,
     *   "status": "UP",
     *   "error": null,
     *   "lastDiagnostics": {
     *     "fromVersion": 100,
     *     "toVersion": 150,
     *     "durationMs": 42,
     *     "fixCount": 1,
     *     "fieldOperationCount": 1,
     *     "fieldOperations": [
     *       { "type": "RENAME", "field": "playerName", "target": "name", "description": null }
     *     ]
     *   }
     * }
     * }</pre>
     *
     * @param domain          the domain name (echoed from the request path)
     * @param currentVersion  the current schema version of the domain, or -1 on error
     * @param status          the operational status ("UP" or "DOWN")
     * @param error           the error message if status is "DOWN", or {@code null} if healthy
     * @param lastDiagnostics summary of the most recent diagnostic migration, or {@code null}
     *                        if no diagnostic migration has been performed
     * @author Erik Pförtner
     * @since 0.4.0
     */
    public record DomainDetails(String domain,
                                int currentVersion,
                                String status,
                                @Nullable String error,
                                @Nullable FieldDiagnosticsSummary lastDiagnostics) {
    }

    /**
     * Summary of field-level diagnostics from the most recent diagnostic migration.
     *
     * <p>This record provides an overview of what field operations were performed
     * during the last migration that had diagnostics enabled.</p>
     *
     * @param fromVersion         the source version of the diagnostic migration
     * @param toVersion           the target version of the diagnostic migration
     * @param durationMs          the migration duration in milliseconds
     * @param fixCount            the number of fixes applied
     * @param fieldOperationCount the total number of field operations
     * @param fieldOperations     the individual field operation summaries
     * @author Erik Pförtner
     * @since 1.0.0
     */
    public record FieldDiagnosticsSummary(int fromVersion,
                                          int toVersion,
                                          long durationMs,
                                          int fixCount,
                                          int fieldOperationCount,
                                          List<FieldOperationSummary> fieldOperations) {

        /**
         * Compact constructor that creates a defensive copy of the field operations list.
         *
         * @param fromVersion         the source version of the diagnostic migration
         * @param toVersion           the target version of the diagnostic migration
         * @param durationMs          the migration duration in milliseconds
         * @param fixCount            the number of fixes applied
         * @param fieldOperationCount the total number of field operations
         * @param fieldOperations     the individual field operation summaries; may be {@code null}, in which case an
         *                            empty list is used
         */
        public FieldDiagnosticsSummary {
            fieldOperations = fieldOperations != null ? List.copyOf(fieldOperations) : List.of();
        }
    }

    /**
     * Summary of a single field-level operation.
     *
     * @param type        the operation type (e.g., "RENAME", "REMOVE", "ADD", "TRANSFORM")
     * @param field       the affected field path in dot-notation
     * @param target      the target field name for operations that have one, or {@code null}
     * @param description optional description providing additional context, or {@code null}
     * @author Erik Pförtner
     * @since 1.0.0
     */
    public record FieldOperationSummary(String type,
                                        String field,
                                        @Nullable String target,
                                        @Nullable String description) {
    }
}
