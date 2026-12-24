/*
 * Copyright (c) 2026 Splatgames.de Software and Contributors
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

package de.splatgames.aether.datafixers.spring.docs;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import de.splatgames.aether.datafixers.api.diagnostic.DiagnosticOptions;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.TaggedDynamic;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.spring.AetherDataFixersAutoConfiguration;
import de.splatgames.aether.datafixers.spring.actuator.DataFixerEndpoint;
import de.splatgames.aether.datafixers.spring.docs.domains.ProfileMigrator;
import de.splatgames.aether.datafixers.spring.docs.domains.UserDataConfiguration;
import de.splatgames.aether.datafixers.spring.docs.settings.MigrationConfiguration;
import de.splatgames.aether.datafixers.spring.docs.settings.SettingsMigrations;
import de.splatgames.aether.datafixers.spring.docs.settings.SettingsRepository;
import de.splatgames.aether.datafixers.spring.docs.settings.SettingsService;
import de.splatgames.aether.datafixers.spring.docs.settings.StoredSettings;
import de.splatgames.aether.datafixers.spring.service.MigrationResult;
import de.splatgames.aether.datafixers.spring.service.MigrationService;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.actuate.autoconfigure.endpoint.EndpointAutoConfiguration;
import org.springframework.boot.actuate.autoconfigure.health.HealthEndpointAutoConfiguration;
import org.springframework.boot.actuate.health.HealthEndpoint;
import org.springframework.boot.actuate.info.Info;
import org.springframework.boot.actuate.info.InfoContributor;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

@DisplayName("Spring Boot samples of the documentation")
class SpringSamplesTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final ApplicationContextRunner base = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(
                    AetherDataFixersAutoConfiguration.class,
                    EndpointAutoConfiguration.class,
                    HealthEndpointAutoConfiguration.class))
            .withBean(SimpleMeterRegistry.class)
            .withPropertyValues(
                    "management.endpoints.web.exposure.include=health,info,datafixers",
                    "management.endpoint.health.show-details=always");

    private final ApplicationContextRunner oneDomain =
            base.withUserConfiguration(MigrationConfiguration.class);

    private final ApplicationContextRunner twoDomains = base
            .withUserConfiguration(UserDataConfiguration.class, ProfileMigrator.class);

    @Test
    @DisplayName("the service migrates a stored document once and saves it with its new version")
    void theServiceMigratesOnce() {
        final Rows rows = new Rows();
        final String before = read("settings-before.json");
        rows.save(new StoredSettings("42", 1, before));

        oneDomain.run(context -> {
            final SettingsService service =
                    new SettingsService(rows, context.getBean(MigrationService.class));

            final JsonObject loaded = service.load("42");

            assertThat(loaded).isEqualTo(JsonParser.parseString(read("settings-after.json")));
            assertThat(new ArrayList<>(loaded.keySet())).isEqualTo(new ArrayList<>(
                    JsonParser.parseString(read("settings-after.json")).getAsJsonObject().keySet()));
            assertThat(rows.find("42")).contains(new StoredSettings("42", 2, loaded.toString()));
            assertThat(rows.saves).isEqualTo(2);

            assertThat(service.load("42")).isEqualTo(loaded);
            assertThat(rows.saves).isEqualTo(2);
        });
    }

    @Test
    @DisplayName("a newer document fails and stays as it is")
    void aNewerDocumentStays() {
        final Rows rows = new Rows();
        final StoredSettings newer = new StoredSettings("42", 3, "{\"theme\":\"dark\"}");
        rows.save(newer);

        oneDomain.run(context -> {
            final SettingsService service =
                    new SettingsService(rows, context.getBean(MigrationService.class));

            assertThatIllegalStateException()
                    .isThrownBy(() -> service.load("42"))
                    .withMessage("Settings of user 42 stay at version 3")
                    .withCauseInstanceOf(IllegalArgumentException.class);
            assertThat(rows.find("42")).contains(newer);
        });
    }

    @Test
    @DisplayName("every domain has its own version")
    void domains() {
        twoDomains.run(context -> {
            final MigrationService migrations = context.getBean(MigrationService.class);

            assertThat(migrations.getAvailableDomains())
                    .containsExactlyInAnyOrder("settings", "profile");
            assertThat(migrations.getCurrentVersion("settings").getVersion()).isEqualTo(2);
            assertThat(migrations.getCurrentVersion("profile").getVersion()).isEqualTo(5);
            assertThatIllegalArgumentException().isThrownBy(migrations::getCurrentVersion);

            final MigrationResult result = context.getBean(ProfileMigrator.class).migrate(
                    JsonParser.parseString(read("profile-before.json")).getAsJsonObject(), 4);
            assertThat(result.getData().value().value())
                    .hasToString(JsonParser.parseString(read("profile-after.json")).toString());
        });
    }

    @Test
    @DisplayName("the endpoint, health, and info show the documented JSON")
    void actuatorJson() {
        oneDomain.run(context -> {
            final DataFixerEndpoint endpoint = context.getBean(DataFixerEndpoint.class);
            assertThat(json(endpoint.summary())).isEqualTo(json("endpoint.json"));
            assertThat(json(endpoint.domainDetails("default"))).isEqualTo(json("endpoint-domain.json"));

            context.getBean(MigrationService.class).migrate(settings())
                    .from(1).toLatest().withDiagnostics(DiagnosticOptions.defaults()).execute();
            final ObjectNode details = (ObjectNode) json(endpoint.domainDetails("default"));
            final ObjectNode expected = (ObjectNode) json("endpoint-diagnostics.json");
            ((ObjectNode) details.get("lastDiagnostics"))
                    .set("durationMs", expected.get("lastDiagnostics").get("durationMs"));
            assertThat(details).isEqualTo(expected);

            assertThat(json(context.getBean(HealthEndpoint.class).healthForPath("dataFixer")))
                    .isEqualTo(json("health.json"));

            final Info.Builder info = new Info.Builder();
            context.getBean("dataFixerInfoContributor", InfoContributor.class).contribute(info);
            assertThat(json(info.build())).isEqualTo(json("info.json"));
        });
    }

    @Test
    @DisplayName("success and failure are counted per domain")
    void meters() {
        oneDomain.run(context -> {
            final MigrationService migrations = context.getBean(MigrationService.class);
            final MeterRegistry meters = context.getBean(MeterRegistry.class);
            migrations.migrate(settings()).from(1).toLatest().execute();
            migrations.migrate(settings()).from(3).toLatest().execute();

            assertThat(meters.get("aether.datafixers.migrations.success")
                    .tag("domain", "default").counter().count()).isEqualTo(1);
            assertThat(meters.get("aether.datafixers.migrations.failure")
                    .tag("domain", "default").tag("error_type", "unknown_error")
                    .counter().count()).isEqualTo(1);
            assertThat(meters.get("aether.datafixers.migrations.duration")
                    .timer().count()).isEqualTo(2);
            assertThat(meters.get("aether.datafixers.migrations.version.span")
                    .summary().count()).isEqualTo(2);
        });
    }

    private static TaggedDynamic settings() {
        return new TaggedDynamic(SettingsMigrations.SETTINGS, new Dynamic<>(
                GsonOps.INSTANCE, JsonParser.parseString(read("settings-before.json"))));
    }

    private static JsonNode json(final Object value) {
        return value instanceof String name
                ? parse(read(name))
                : parse(write(value));
    }

    private static String write(final Object value) {
        try {
            return JSON.writeValueAsString(value);
        } catch (final IOException e) {
            throw new AssertionError(e);
        }
    }

    private static JsonNode parse(final String text) {
        try {
            return JSON.readTree(text);
        } catch (final IOException e) {
            throw new AssertionError(e);
        }
    }

    private static String read(final String name) {
        try (InputStream in = SpringSamplesTest.class.getResourceAsStream("/docs/spring/" + name)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (final IOException e) {
            throw new AssertionError(e);
        }
    }

    private static final class Rows implements SettingsRepository {

        private final Map<String, StoredSettings> rows = new HashMap<>();
        private int saves;

        @Override
        public Optional<StoredSettings> find(final String userId) {
            return Optional.ofNullable(rows.get(userId));
        }

        @Override
        public void save(final StoredSettings settings) {
            rows.put(settings.userId(), settings);
            saves++;
        }
    }
}
