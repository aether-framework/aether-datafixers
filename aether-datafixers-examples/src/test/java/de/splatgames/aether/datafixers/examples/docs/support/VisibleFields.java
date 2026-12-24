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

import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.api.bootstrap.DataFixerBootstrap;
import de.splatgames.aether.datafixers.api.codec.Codec;
import de.splatgames.aether.datafixers.api.fix.FixRegistrar;
import de.splatgames.aether.datafixers.api.schema.Schema;
import de.splatgames.aether.datafixers.api.schema.SchemaRegistry;
import de.splatgames.aether.datafixers.api.type.Type;
import de.splatgames.aether.datafixers.core.schema.SimpleSchemaRegistry;
import de.splatgames.aether.datafixers.core.type.SimpleTypeRegistry;

import java.util.List;

/**
 * Lets the schema tools see the fields of a type registered with a template.
 *
 * <p>Needed until issue 370 is fixed. Without this class the tests must stay green after the fix.
 */
public final class VisibleFields {

    private VisibleFields() {
    }

    public static Schema of(Schema schema) {
        SimpleTypeRegistry types = new SimpleTypeRegistry();
        for (TypeReference reference : schema.types().references()) {
            Type<?> type = schema.require(reference);
            types.register(type.children().isEmpty() ? visible(type) : type);
        }
        return new Schema(schema.version(), types);
    }

    public static DataFixerBootstrap of(DataFixerBootstrap bootstrap) {
        return new DataFixerBootstrap() {
            @Override
            public void registerSchemas(SchemaRegistry schemas) {
                SimpleSchemaRegistry original = new SimpleSchemaRegistry();
                bootstrap.registerSchemas(original);
                original.stream().map(VisibleFields::of).forEach(schemas::register);
            }

            @Override
            public void registerFixes(FixRegistrar fixes) {
                bootstrap.registerFixes(fixes);
            }
        };
    }

    private static Type<?> visible(Type<?> type) {
        try {
            var field = type.getClass().getDeclaredField("delegate");
            field.setAccessible(true);
            return new VisibleType<>(type, (Type<?>) field.get(type));
        } catch (ReflectiveOperationException e) {
            return type;
        }
    }

    private record VisibleType<A>(Type<A> type, Type<?> content) implements Type<A> {

        @Override
        public TypeReference reference() {
            return type.reference();
        }

        @Override
        public Codec<A> codec() {
            return type.codec();
        }

        @Override
        public List<Type<?>> children() {
            return List.of(content);
        }
    }
}
