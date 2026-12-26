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

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import de.splatgames.aether.datafixers.codec.json.jackson.JacksonJsonOps;
import de.splatgames.aether.datafixers.codec.toml.jackson.JacksonTomlOps;
import de.splatgames.aether.datafixers.codec.yaml.jackson.JacksonYamlOps;
import de.splatgames.aether.datafixers.codec.yaml.snakeyaml.SnakeYamlOps;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.yaml.snakeyaml.DumperOptions;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.representer.Representer;

import java.io.UncheckedIOException;

/**
 * Writes a tree of a format as text and reads it back, set up the way the documentation of each format shows it.
 *
 * <p>Gson uses {@code serializeNulls} and {@code disableHtmlEscaping}; SnakeYAML a {@code SafeConstructor} with
 * {@code wrap} after reading and {@code unwrap} before writing, and escapes for characters that YAML cannot hold
 * as they are (without them, SnakeYAML writes such text as binary, which reads back as Base64 text); the Jackson
 * formats the mapper of their {@code INSTANCE}.</p>
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
public final class TextFormats {

    @NotNull
    private static final Gson GSON = new GsonBuilder().serializeNulls().disableHtmlEscaping().setPrettyPrinting()
            .create();

    private TextFormats() {
        // Static methods only
    }

    /**
     * Writes a tree of the format as text.
     *
     * @param format the format; not XML, which needs a root name
     * @param tree   the tree of the format
     * @return the text, never {@code null}
     */
    @NotNull
    public static String write(@NotNull final Format format, @NotNull final Object tree) {
        try {
            return switch (format) {
                case GSON -> GSON.toJson((JsonElement) tree);
                case JACKSON_JSON -> JacksonJsonOps.INSTANCE.mapper().writeValueAsString(tree);
                case JACKSON_YAML -> JacksonYamlOps.INSTANCE.mapper().writeValueAsString(tree);
                case JACKSON_TOML -> JacksonTomlOps.INSTANCE.mapper().writeValueAsString(tree);
                case SNAKE_YAML -> yamlWithEscapes().dump(SnakeYamlOps.unwrap(tree));
                case JACKSON_XML -> throw new IllegalArgumentException("XML needs a root name");
            };
        } catch (final JsonProcessingException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Reads text into a tree of the format.
     *
     * @param format the format; not XML
     * @param text   the text
     * @return the tree, never {@code null}
     */
    @NotNull
    public static Object read(@NotNull final Format format, @NotNull final String text) {
        try {
            return switch (format) {
                case GSON -> JsonParser.parseString(text);
                case JACKSON_JSON -> nonNull(JacksonJsonOps.INSTANCE.mapper().readTree(text));
                case JACKSON_YAML -> nonNull(JacksonYamlOps.INSTANCE.mapper().readTree(text));
                case JACKSON_TOML -> nonNull(JacksonTomlOps.INSTANCE.mapper().readTree(text));
                case SNAKE_YAML -> SnakeYamlOps.wrap(yamlWithEscapes().load(text));
                case JACKSON_XML -> throw new IllegalArgumentException("XML is read with its own test");
            };
        } catch (final JsonProcessingException e) {
            throw new UncheckedIOException(e);
        }
    }

    @NotNull
    private static JsonNode nonNull(@Nullable final JsonNode node) {
        if (node == null) {
            throw new IllegalStateException("The mapper read no node");
        }
        return node;
    }

    /**
     * Creates a SnakeYAML object as the documentation does, a new one for each call.
     *
     * @return the object, never {@code null}
     */
    @NotNull
    public static Yaml yaml() {
        final DumperOptions style = new DumperOptions();
        style.setDefaultFlowStyle(DumperOptions.FlowStyle.BLOCK);
        return new Yaml(new SafeConstructor(new LoaderOptions()), new Representer(style), style);
    }

    /**
     * Creates a SnakeYAML object as {@link #yaml()} does, but that writes characters which YAML cannot hold as they
     * are with an escape instead of as binary.
     *
     * @return the object, never {@code null}
     */
    @NotNull
    public static Yaml yamlWithEscapes() {
        final DumperOptions style = new DumperOptions();
        style.setDefaultFlowStyle(DumperOptions.FlowStyle.BLOCK);
        style.setNonPrintableStyle(DumperOptions.NonPrintableStyle.ESCAPE);
        return new Yaml(new SafeConstructor(new LoaderOptions()), new Representer(style), style);
    }
}
