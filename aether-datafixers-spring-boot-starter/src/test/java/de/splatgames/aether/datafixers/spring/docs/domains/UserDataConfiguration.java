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

import de.splatgames.aether.datafixers.core.AetherDataFixer;
import de.splatgames.aether.datafixers.spring.AetherDataFixersProperties;
import de.splatgames.aether.datafixers.spring.autoconfigure.DataFixerRegistry;
import de.splatgames.aether.datafixers.spring.docs.settings.SettingsMigrations;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import static de.splatgames.aether.datafixers.spring.autoconfigure.DataFixerAutoConfiguration.createQualifiedFixer;

// @start region="spring-domains"
@Configuration
public class UserDataConfiguration {

    @Bean
    SettingsMigrations settingsMigrations() {
        return new SettingsMigrations();
    }

    @Bean
    ProfileMigrations profileMigrations() {
        return new ProfileMigrations();
    }

    @Bean
    AetherDataFixer settingsFixer(SettingsMigrations bootstrap,
                                  AetherDataFixersProperties properties,
                                  DataFixerRegistry registry) {
        return createQualifiedFixer(
                bootstrap, "settings", properties, registry);
    }

    @Bean
    AetherDataFixer profileFixer(ProfileMigrations bootstrap,
                                 AetherDataFixersProperties properties,
                                 DataFixerRegistry registry) {
        return createQualifiedFixer(
                bootstrap, "profile", properties, registry);
    }
}
// @end
