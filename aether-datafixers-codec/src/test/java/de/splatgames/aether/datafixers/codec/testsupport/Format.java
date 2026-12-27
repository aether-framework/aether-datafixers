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
 * The {@link DynamicOps} of this module, including the deprecated adapters of the old packages, for tests that run
 * once per format.
 */
@SuppressWarnings("removal") // The deprecated adapters are tested as long as they exist
public enum Format {

    /** {@link GsonOps}. */
    GSON(GsonOps.INSTANCE, "object", "array"),

    /** {@link JacksonJsonOps}. */
    JACKSON_JSON(JacksonJsonOps.INSTANCE, "object", "array"),

    /** {@link JacksonYamlOps}. */
    JACKSON_YAML(JacksonYamlOps.INSTANCE, "object", "array"),

    /** {@link SnakeYamlOps}. */
    SNAKE_YAML(SnakeYamlOps.INSTANCE, "map", "list"),

    /** {@link JacksonTomlOps}. */
    JACKSON_TOML(JacksonTomlOps.INSTANCE, "object", "array"),

    /** {@link JacksonXmlOps}. */
    JACKSON_XML(JacksonXmlOps.INSTANCE, "object", "array"),

    /** The deprecated {@link de.splatgames.aether.datafixers.codec.gson.GsonOps}. */
    LEGACY_GSON(de.splatgames.aether.datafixers.codec.gson.GsonOps.INSTANCE, "object", "array"),

    /** The deprecated {@link de.splatgames.aether.datafixers.codec.jackson.JacksonOps}. */
    LEGACY_JACKSON(de.splatgames.aether.datafixers.codec.jackson.JacksonOps.INSTANCE, "object", "array");

    private final DynamicOps<?> ops;
    private final String mapKind;
    private final String listKind;

    Format(@NotNull final DynamicOps<?> ops, @NotNull final String mapKind, @NotNull final String listKind) {
        this.ops = ops;
        this.mapKind = mapKind;
        this.listKind = listKind;
    }

    /**
     * Returns the ops of this format, typed for tests that do not care about the type of the values.
     *
     * @return the ops; never {@code null}
     */
    @NotNull
    @SuppressWarnings("unchecked")
    public DynamicOps<Object> ops() {
        return (DynamicOps<Object>) this.ops;
    }

    /**
     * Returns the word that error messages of this format use for a map.
     *
     * @return {@code "object"} or {@code "map"}; never {@code null}
     */
    @NotNull
    public String mapKind() {
        return this.mapKind;
    }

    /**
     * Returns the word that error messages of this format use for a list.
     *
     * @return {@code "array"} or {@code "list"}; never {@code null}
     */
    @NotNull
    public String listKind() {
        return this.listKind;
    }
}
