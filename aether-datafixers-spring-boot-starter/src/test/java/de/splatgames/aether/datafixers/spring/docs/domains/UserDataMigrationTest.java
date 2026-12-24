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

package de.splatgames.aether.datafixers.spring.docs.domains;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import de.splatgames.aether.datafixers.spring.service.MigrationResult;
import de.splatgames.aether.datafixers.spring.service.MigrationService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.assertj.core.api.Assertions.assertThat;

// @start region="spring-domains-test"
@SpringBootTest
class UserDataMigrationTest {

    @Autowired
    private MigrationService migrations;

    @Autowired
    private ProfileMigrator profiles;

    @Test
    void migratesAnOldProfile() {
        assertThat(migrations.getAvailableDomains())
                .containsExactlyInAnyOrder("settings", "profile");
        assertThat(migrations.getCurrentVersion("settings").getVersion())
                .isEqualTo(2);
        assertThat(migrations.getCurrentVersion("profile").getVersion())
                .isEqualTo(5);

        JsonObject old = JsonParser.parseString("""
                {"name":"Ada","mail":"ada@example.com"}
                """).getAsJsonObject();
        MigrationResult result = profiles.migrate(old, 4);

        assertThat(result.getData().value().value())
                .hasToString("""
                        {"name":"Ada","email":"ada@example.com"}""");
    }
}
// @end
