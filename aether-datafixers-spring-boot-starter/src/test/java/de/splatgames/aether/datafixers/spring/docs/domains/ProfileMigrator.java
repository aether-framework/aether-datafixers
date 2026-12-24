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
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.TaggedDynamic;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.spring.service.MigrationResult;
import de.splatgames.aether.datafixers.spring.service.MigrationService;
import org.springframework.stereotype.Component;

// @start region="spring-use-domain"
@Component
public class ProfileMigrator {

    private final MigrationService migrations;

    public ProfileMigrator(MigrationService migrations) {
        this.migrations = migrations;
    }

    public MigrationResult migrate(JsonObject profile, int storedVersion) {
        TaggedDynamic old = new TaggedDynamic(ProfileMigrations.PROFILE,
                new Dynamic<>(GsonOps.INSTANCE, profile));
        return migrations.migrate(old)
                .usingDomain("profile")
                .from(storedVersion)
                .toLatest()
                .execute();
    }
}
// @end
