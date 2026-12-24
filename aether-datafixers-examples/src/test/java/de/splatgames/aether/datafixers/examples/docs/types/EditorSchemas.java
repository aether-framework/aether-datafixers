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

package de.splatgames.aether.datafixers.examples.docs.types;

import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.api.dsl.DSL;
import de.splatgames.aether.datafixers.api.schema.Schema;
import de.splatgames.aether.datafixers.api.schema.SchemaRegistry;
import de.splatgames.aether.datafixers.api.type.TypeRegistry;
import de.splatgames.aether.datafixers.core.type.SimpleTypeRegistry;

public final class EditorSchemas {

    private EditorSchemas() {
    }

    // @start region="howto-inherit-base"
    public abstract static class EditorSchema extends Schema {

        protected EditorSchema(int version, Schema previous) {
            super(version, previous);
        }

        @Override
        protected TypeRegistry createTypeRegistry() {
            return new SimpleTypeRegistry();
        }
    }
    // @end

    // @start region="howto-inherit-versions"
    public static final class Version1 extends EditorSchema {

        public Version1() {
            super(1, null);
        }

        @Override
        protected void registerTypes() {
            registerType(new TypeReference("settings"), DSL.remainder());
            registerType(new TypeReference("keymap"), DSL.remainder());
        }
    }

    public static final class Version2 extends EditorSchema {

        public Version2(Schema version1) {
            super(2, version1); // keeps "settings" and "keymap"
        }

        @Override
        protected void registerTypes() {
            registerType(new TypeReference("session"), DSL.remainder());
        }
    }
    // @end

    // @start region="howto-inherit-replace"
    public static final class Version3 extends EditorSchema {

        public Version3(Schema version2) {
            super(3, version2);
        }

        @Override
        protected void registerTypes() {
            registerType(new TypeReference("settings"), DSL.and(
                    DSL.field("theme", DSL.string()),
                    DSL.field("fontSize", DSL.intType())));
        }
    }
    // @end

    // @start region="howto-inherit-register"
    public static void register(SchemaRegistry schemas) {
        Schema version1 = new Version1();
        schemas.register(version1);
        schemas.register(new Version2(version1));
    }
    // @end
}
