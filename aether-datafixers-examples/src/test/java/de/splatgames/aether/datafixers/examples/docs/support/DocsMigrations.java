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

package de.splatgames.aether.datafixers.examples.docs.support;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonParser;
import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.api.bootstrap.DataFixerBootstrap;
import de.splatgames.aether.datafixers.api.dsl.DSL;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.TaggedDynamic;
import de.splatgames.aether.datafixers.api.fix.DataFix;
import de.splatgames.aether.datafixers.api.fix.FixRegistrar;
import de.splatgames.aether.datafixers.api.schema.Schema;
import de.splatgames.aether.datafixers.api.schema.SchemaRegistry;
import de.splatgames.aether.datafixers.api.type.TypeRegistry;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.core.AetherDataFixer;
import de.splatgames.aether.datafixers.core.bootstrap.DataFixerRuntimeFactory;
import de.splatgames.aether.datafixers.core.type.SimpleTypeRegistry;

import java.util.function.Function;

/** Runs one fix from version 1 to 2 on a data file, the way an application does. */
public final class DocsMigrations {

    public static final TypeReference SETTINGS = new TypeReference("settings");
    public static final TypeReference PROFILE = new TypeReference("profile");

    private DocsMigrations() {
    }

    public static AetherDataFixer fixer(Function<SchemaRegistry, DataFix<?>> fix) {
        return new DataFixerRuntimeFactory().create(new DataVersion(2), new Bootstrap(fix));
    }

    public static String migrate(Function<SchemaRegistry, DataFix<?>> fix, String json) {
        TaggedDynamic old = new TaggedDynamic(SETTINGS,
                new Dynamic<>(GsonOps.INSTANCE, JsonParser.parseString(json)));
        TaggedDynamic updated = fixer(fix).update(old, new DataVersion(1), new DataVersion(2));
        Object current = updated.value().value();
        return new GsonBuilder().setPrettyPrinting().create().toJson(current) + "\n";
    }

    private static final class Bootstrap implements DataFixerBootstrap {

        private final Function<SchemaRegistry, DataFix<?>> fix;
        private SchemaRegistry schemas;

        private Bootstrap(Function<SchemaRegistry, DataFix<?>> fix) {
            this.fix = fix;
        }

        @Override
        public void registerSchemas(SchemaRegistry schemas) {
            this.schemas = schemas;
            schemas.register(new EditorSchema(1));
            schemas.register(new EditorSchema(2));
        }

        @Override
        public void registerFixes(FixRegistrar fixes) {
            fixes.register(SETTINGS, this.fix.apply(this.schemas));
        }
    }

    private static final class EditorSchema extends Schema {

        private EditorSchema(int version) {
            super(version, null);
        }

        @Override
        protected TypeRegistry createTypeRegistry() {
            return new SimpleTypeRegistry();
        }

        @Override
        protected void registerTypes() {
            registerType(SETTINGS, DSL.remainder());
            registerType(PROFILE, DSL.remainder());
        }
    }
}
