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

package de.splatgames.aether.datafixers.spring.testsupport;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.TaggedDynamic;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.core.AetherDataFixer;
import de.splatgames.aether.datafixers.core.schema.SimpleSchemaRegistry;
import org.jetbrains.annotations.NotNull;

/**
 * Real {@link AetherDataFixer} instances and real tagged data for the starter's unit tests.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
public final class TestFixers {

    private TestFixers() {
    }

    /**
     * Creates a real fixer at the given version whose migrations return their input unchanged.
     *
     * @param currentVersion the current version of the fixer
     * @return a new fixer, a distinct instance on every call
     */
    @NotNull
    public static AetherDataFixer fixer(final int currentVersion) {
        return fixer(new ScriptedDataFixer(currentVersion));
    }

    /**
     * Creates a real fixer that delegates its migrations to the given scripted fixer.
     *
     * @param inner the fake that answers and records the migrations
     * @return a new fixer at the version of {@code inner}
     */
    @NotNull
    public static AetherDataFixer fixer(@NotNull final ScriptedDataFixer inner) {
        return new AetherDataFixer(inner.currentVersion(), new SimpleSchemaRegistry(), inner);
    }

    /**
     * Creates a Gson-backed dynamic holding an object with one string field.
     *
     * @param field the field name
     * @param value the field value
     * @return the dynamic
     */
    @NotNull
    public static Dynamic<JsonElement> json(@NotNull final String field, @NotNull final String value) {
        final JsonObject object = new JsonObject();
        object.addProperty(field, value);
        return new Dynamic<>(GsonOps.INSTANCE, object);
    }

    /**
     * Creates tagged data of the given type holding an object with one string field.
     *
     * @param type  the type id
     * @param field the field name
     * @param value the field value
     * @return the tagged data
     */
    @NotNull
    public static TaggedDynamic tagged(@NotNull final String type,
                                       @NotNull final String field,
                                       @NotNull final String value) {
        return new TaggedDynamic(new TypeReference(type), json(field, value));
    }

    /**
     * Returns a data version, for brevity.
     *
     * @param version the version number
     * @return the data version
     */
    @NotNull
    public static DataVersion version(final int version) {
        return new DataVersion(version);
    }
}
