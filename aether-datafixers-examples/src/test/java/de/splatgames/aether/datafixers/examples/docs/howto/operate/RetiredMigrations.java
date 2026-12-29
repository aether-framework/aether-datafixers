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

package de.splatgames.aether.datafixers.examples.docs.howto.operate;

import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.api.bootstrap.DataFixerBootstrap;
import de.splatgames.aether.datafixers.api.fix.FixRegistrar;
import de.splatgames.aether.datafixers.api.schema.Schema;
import de.splatgames.aether.datafixers.api.schema.SchemaRegistry;
import de.splatgames.aether.datafixers.examples.docs.tutorial.part4.SettingsSchema;
import de.splatgames.aether.datafixers.examples.docs.tutorial.part4.SettingsV2ToV3;
import de.splatgames.aether.datafixers.examples.docs.tutorial.part4.SettingsV3ToV4;

/** The migrations of the editor after version 1 was retired. */
// @start region="operate-retired-migrations"
public final class RetiredMigrations implements DataFixerBootstrap {

    public static final TypeReference SETTINGS = new TypeReference("settings");
    public static final DataVersion OLDEST = new DataVersion(2);
    public static final DataVersion CURRENT = new DataVersion(4);

    private SchemaRegistry schemas;

    @Override
    public void registerSchemas(SchemaRegistry schemas) {
        this.schemas = schemas;
        Schema version2 = new SettingsSchema(2, null); // the first one left
        Schema version3 = new SettingsSchema(3, version2);
        Schema version4 = new SettingsSchema(4, version3);
        schemas.register(version2);
        schemas.register(version3);
        schemas.register(version4);
    }

    @Override
    public void registerFixes(FixRegistrar fixes) {
        fixes.register(SETTINGS, new SettingsV2ToV3(schemas));
        fixes.register(SETTINGS, new SettingsV3ToV4(schemas));
    }
}
// @end
