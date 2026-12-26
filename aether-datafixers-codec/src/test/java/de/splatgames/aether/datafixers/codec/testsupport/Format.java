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

package de.splatgames.aether.datafixers.codec.testsupport;

import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.codec.json.jackson.JacksonJsonOps;
import de.splatgames.aether.datafixers.codec.toml.jackson.JacksonTomlOps;
import de.splatgames.aether.datafixers.codec.xml.jackson.JacksonXmlOps;
import de.splatgames.aether.datafixers.codec.yaml.jackson.JacksonYamlOps;
import de.splatgames.aether.datafixers.codec.yaml.snakeyaml.SnakeYamlOps;
import org.jetbrains.annotations.NotNull;

/**
 * The six {@link DynamicOps} of the codec module, so that one test can run over all of them and over every pair.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
public enum Format {

    /** JSON as Gson {@code JsonElement}. */
    GSON(GsonOps.INSTANCE),

    /** JSON as Jackson {@code JsonNode}. */
    JACKSON_JSON(JacksonJsonOps.INSTANCE),

    /** YAML as Jackson {@code JsonNode}. */
    JACKSON_YAML(JacksonYamlOps.INSTANCE),

    /** TOML as Jackson {@code JsonNode}; it has no null. */
    JACKSON_TOML(JacksonTomlOps.INSTANCE),

    /** XML as Jackson {@code JsonNode}. */
    JACKSON_XML(JacksonXmlOps.INSTANCE),

    /** YAML as the Java objects of SnakeYAML. */
    SNAKE_YAML(SnakeYamlOps.INSTANCE);

    @NotNull
    private final DynamicOps<?> ops;

    Format(@NotNull final DynamicOps<?> ops) {
        this.ops = ops;
    }

    /**
     * Returns the shared instance of the adapter, typed loosely so that generic test code can pass any tree.
     *
     * @return the adapter, never {@code null}
     */
    @NotNull
    @SuppressWarnings("unchecked")
    public DynamicOps<Object> ops() {
        return (DynamicOps<Object>) this.ops;
    }

    /**
     * Tells whether the format can hold a null value in a map or a list.
     *
     * @return {@code false} for TOML only
     */
    public boolean hasNull() {
        return this != JACKSON_TOML;
    }

    @NotNull
    @Override
    public String toString() {
        return this.ops.toString();
    }
}
