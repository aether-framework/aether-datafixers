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

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import de.splatgames.aether.datafixers.spring.config.DataFixerDomainProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link AetherDataFixersProperties}.
 */
@DisplayName("AetherDataFixersProperties")
class AetherDataFixersPropertiesTest {

    private AetherDataFixersProperties properties;

    @BeforeEach
    void setUp() {
        properties = new AetherDataFixersProperties();
    }

    @Nested
    @DisplayName("Default Values")
    class DefaultValues {

        @Test
        @DisplayName("enabled defaults to true")
        void enabledDefaultsToTrue() {
            assertThat(properties.isEnabled()).isTrue();
        }

        @Test
        @DisplayName("defaultCurrentVersion defaults to null")
        void defaultCurrentVersionDefaultsToNull() {
            assertThat(properties.getDefaultCurrentVersion()).isNull();
        }

        @Test
        @DisplayName("domains defaults to empty map")
        void domainsDefaultsToEmptyMap() {
            assertThat(properties.getDomains()).isEmpty();
        }
    }

    @Nested
    @DisplayName("Setters and Getters")
    class SettersAndGetters {

        @Test
        @DisplayName("setEnabled works correctly")
        void setEnabledWorksCorrectly() {
            properties.setEnabled(false);

            assertThat(properties.isEnabled()).isFalse();
        }

        @Test
        @DisplayName("setDefaultCurrentVersion works correctly")
        void setDefaultCurrentVersionWorksCorrectly() {
            properties.setDefaultCurrentVersion(200);

            assertThat(properties.getDefaultCurrentVersion()).isEqualTo(200);
        }

        @Test
        @DisplayName("setDomains works correctly")
        void setDomainsWorksCorrectly() {
            DataFixerDomainProperties domain = new DataFixerDomainProperties();
            domain.setCurrentVersion(200);

            properties.setDomains(Map.of("game", domain));

            assertThat(properties.getDomains()).containsKey("game");
            assertThat(properties.getDomains().get("game").getCurrentVersion()).isEqualTo(200);
        }
    }

    @Test
    @DisplayName("the generated metadata lists exactly the documented properties")
    void metadataListsTheProperties() throws IOException {
        final File classes = new File(
                AetherDataFixersProperties.class.getProtectionDomain().getCodeSource().getLocation().getPath());
        final JsonNode metadata = new ObjectMapper()
                .readTree(new File(classes, "META-INF/spring-configuration-metadata.json"));

        assertThat(metadata.get("properties").findValuesAsText("name"))
                .filteredOn(name -> name.startsWith("aether.")).containsExactlyInAnyOrder(
                "aether.datafixers.enabled",
                "aether.datafixers.default-current-version",
                "aether.datafixers.domains");
        assertThat(DataFixerDomainProperties.class.getDeclaredFields())
                .filteredOn(field -> !field.isSynthetic())
                .extracting(Field::getName).containsExactly("currentVersion");
    }
}
