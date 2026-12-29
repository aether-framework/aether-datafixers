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

package de.splatgames.aether.datafixers.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.api.bootstrap.DataFixerBootstrap;
import de.splatgames.aether.datafixers.api.dsl.DSL;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.TaggedDynamic;
import de.splatgames.aether.datafixers.api.fix.DataFix;
import de.splatgames.aether.datafixers.api.fix.DataFixer;
import de.splatgames.aether.datafixers.api.fix.DataFixerContext;
import de.splatgames.aether.datafixers.api.fix.FixRegistrar;
import de.splatgames.aether.datafixers.api.rewrite.Rules;
import de.splatgames.aether.datafixers.api.rewrite.TypeRewriteRule;
import de.splatgames.aether.datafixers.api.schema.Schema;
import de.splatgames.aether.datafixers.api.schema.SchemaRegistry;
import de.splatgames.aether.datafixers.api.type.TypeRegistry;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.core.bootstrap.DataFixerRuntimeFactory;
import de.splatgames.aether.datafixers.core.fix.DataFixerBuilder;
import de.splatgames.aether.datafixers.core.fix.SchemaDataFix;
import de.splatgames.aether.datafixers.core.schema.SimpleSchemaRegistry;
import de.splatgames.aether.datafixers.core.type.SimpleTypeRegistry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Compiles and runs the examples and statements in the JavaDoc of the fixer, bootstrap, and schema classes.
 */
@DisplayName("JavaDoc examples")
class JavadocExamplesTest {

    private static final TypeReference PLAYER = new TypeReference("player");

    @Test
    @DisplayName("core package: bootstrap, runtime factory, and update")
    void bootstrap() {
        final AetherDataFixer fixer = new DataFixerRuntimeFactory()
                .create(new DataVersion(200), new GameDataBootstrap());

        final TaggedDynamic updated = fixer.update(
                new TaggedDynamic(PLAYER, json("{\"playerName\":\"Ada\"}")),
                new DataVersion(100),
                fixer.currentVersion());

        assertThat(updated.value().value()).hasToString("{\"name\":\"Ada\"}");
    }

    @Test
    @DisplayName("DataFix: direct implementation; DataFixer: builder and version rules")
    void directFix() {
        final DataFix<JsonElement> renameFix = new DataFix<>() {
            @Override
            public String name() {
                return "rename_player_name";
            }

            @Override
            public DataVersion fromVersion() {
                return new DataVersion(1);
            }

            @Override
            public DataVersion toVersion() {
                return new DataVersion(2);
            }

            @Override
            public Dynamic<JsonElement> apply(final TypeReference type,
                                              final Dynamic<JsonElement> input,
                                              final DataFixerContext ctx) {
                final Dynamic<JsonElement> name = input.get("playerName");
                if (name == null) {
                    return input; // nothing to rename
                }
                return input.remove("playerName").set("name", name);
            }
        };
        final DataFixer fixer = new DataFixerBuilder(new DataVersion(2)).addFix(PLAYER, renameFix).build();
        final DataVersion v1 = new DataVersion(1);
        final DataVersion v2 = new DataVersion(2);

        assertThat(fixer.update(PLAYER, json("{\"playerName\":\"Ada\"}"), v1, v2).value())
                .hasToString("{\"name\":\"Ada\"}");
        assertThat(fixer.update(PLAYER, json("{\"x\":1}"), v1, v2).value()).hasToString("{\"x\":1}");
        assertThatThrownBy(() -> fixer.update(PLAYER, json("{}"), v2, v1))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> fixer.update(PLAYER, json("{}"), v1, new DataVersion(3)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("SchemaRegistry: lookup of versions without their own schema, and no aliases")
    void schemaRegistry() {
        final SchemaRegistry registry = new SimpleSchemaRegistry();
        final Schema schema = new Schema(new DataVersion(2), new SimpleTypeRegistry());
        registry.register(new DataVersion(2), schema);

        assertThat(registry.get(new DataVersion(3))).isSameAs(schema);
        assertThat(registry.require(new DataVersion(3))).isSameAs(schema);
        assertThat(registry.get(new DataVersion(1))).isNull();
        assertThatThrownBy(() -> registry.require(new DataVersion(1))).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> registry.register(new DataVersion(3), schema))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static Dynamic<JsonElement> json(final String json) {
        return new Dynamic<>(GsonOps.INSTANCE, JsonParser.parseString(json));
    }

    private static final class GameDataBootstrap implements DataFixerBootstrap {

        private SchemaRegistry schemas;

        @Override
        public void registerSchemas(final SchemaRegistry schemas) {
            this.schemas = schemas; // the fixes need it

            final Schema schema100 = new Schema100();
            schemas.register(schema100);
            schemas.register(new Schema200(schema100));
        }

        @Override
        public void registerFixes(final FixRegistrar fixes) {
            fixes.register(PLAYER, new PlayerV1ToV2Fix(this.schemas));
        }
    }

    private static final class PlayerV1ToV2Fix extends SchemaDataFix {

        private PlayerV1ToV2Fix(final SchemaRegistry schemas) {
            super("player_v1_to_v2", new DataVersion(100), new DataVersion(200), schemas);
        }

        @Override
        protected TypeRewriteRule makeRule(final Schema input, final Schema output) {
            return Rules.renameField(GsonOps.INSTANCE, "playerName", "name");
        }
    }

    private static class Schema100 extends Schema {

        private Schema100() {
            super(100, null);
        }

        @Override
        protected TypeRegistry createTypeRegistry() {
            return new SimpleTypeRegistry();
        }

        @Override
        protected void registerTypes() {
            registerType(PLAYER, DSL.and(
                    DSL.field("playerName", DSL.string()),
                    DSL.field("health", DSL.intType()),
                    DSL.remainder()));
        }
    }

    private static final class Schema200 extends Schema {

        private Schema200(final Schema parent) {
            super(200, parent); // inherits the types
        }

        @Override
        protected TypeRegistry createTypeRegistry() {
            return new SimpleTypeRegistry();
        }
    }
}
