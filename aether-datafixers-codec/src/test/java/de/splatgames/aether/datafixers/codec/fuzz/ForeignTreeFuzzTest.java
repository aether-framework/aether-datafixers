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

package de.splatgames.aether.datafixers.codec.fuzz;

import com.code_intelligence.jazzer.api.FuzzedDataProvider;
import com.code_intelligence.jazzer.junit.FuzzTest;
import com.fasterxml.jackson.core.JacksonException;
import com.google.gson.JsonParseException;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.codec.testsupport.Format;
import de.splatgames.aether.datafixers.codec.testsupport.TextFormats;
import de.splatgames.aether.datafixers.codec.testsupport.Trees;
import de.splatgames.aether.datafixers.codec.xml.jackson.JacksonXmlOps;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.yaml.snakeyaml.error.YAMLException;

import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.fail;

/**
 * Parses random text with the library of each format, as the documentation of the format shows it, and hands the
 * foreign tree to the adapters.
 *
 * <p>Whatever the library makes of the text, the adapter of the format reads it with its own methods without an
 * exception; {@code convertTo} into each of the six formats gives the same data, as far as the target format
 * holds it, and throws an {@link IllegalArgumentException} only for null in a list of TOML and for a number with
 * an exponent that no decimal can hold; and {@code get}, {@code set}, {@code remove} and
 * {@code has} work on every key of a map.</p>
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("Foreign trees from random text")
class ForeignTreeFuzzTest {

    /** Longer text would only test the known limits of recursion. */
    private static final int MAX_LENGTH = 600;

    @FuzzTest(maxDuration = "30s")
    @DisplayName("Gson")
    void gson(@NotNull final FuzzedDataProvider data) {
        check(Format.GSON, data);
    }

    @FuzzTest(maxDuration = "30s")
    @DisplayName("Jackson JSON")
    void jacksonJson(@NotNull final FuzzedDataProvider data) {
        check(Format.JACKSON_JSON, data);
    }

    @FuzzTest(maxDuration = "30s")
    @DisplayName("Jackson YAML")
    void jacksonYaml(@NotNull final FuzzedDataProvider data) {
        check(Format.JACKSON_YAML, data);
    }

    @FuzzTest(maxDuration = "30s")
    @DisplayName("Jackson TOML")
    void jacksonToml(@NotNull final FuzzedDataProvider data) {
        check(Format.JACKSON_TOML, data);
    }

    @FuzzTest(maxDuration = "30s")
    @DisplayName("Jackson XML")
    void jacksonXml(@NotNull final FuzzedDataProvider data) {
        check(Format.JACKSON_XML, data);
    }

    @FuzzTest(maxDuration = "30s")
    @DisplayName("SnakeYAML")
    void snakeYaml(@NotNull final FuzzedDataProvider data) {
        check(Format.SNAKE_YAML, data);
    }

    private static void check(@NotNull final Format format, @NotNull final FuzzedDataProvider data) {
        final String text = data.consumeString(MAX_LENGTH);
        final Object tree = parse(format, text);
        if (tree == null) {
            return;
        }
        final DynamicOps<Object> ops = format.ops();
        final Object model = Trees.read(ops, tree);
        for (final Format target : Format.values()) {
            convert(format, target, tree, model, text);
        }
        if (model instanceof Map<?, ?> map) {
            final Dynamic<Object> dynamic = new Dynamic<>(ops, tree);
            for (final Object key : new ArrayList<>(map.keySet())) {
                final String name = (String) key;
                if (!dynamic.has(name) || dynamic.get(name) == null) {
                    fail(format + ": the key \"" + name + "\" of the entries is missing for has/get in " + text);
                }
                final Dynamic<Object> removed = dynamic.remove(name);
                final Dynamic<Object> set = dynamic.set(name, dynamic.createString("x"));
                if (removed.has(name) || !set.has(name) || !keys(set).equals(keys(dynamic))) {
                    fail(format + ": set/remove of \"" + name + "\" break the map in " + text);
                }
            }
        }
    }

    @NotNull
    private static List<String> keys(@NotNull final Dynamic<Object> dynamic) {
        return dynamic.asMapStream().result().orElseThrow()
                .map(pair -> Objects.requireNonNull(pair.first()).asString().result().orElseThrow()).toList();
    }

    private static void convert(@NotNull final Format source, @NotNull final Format target,
                                @NotNull final Object tree, @NotNull final Object model, @NotNull final String text) {
        final Object expected = Trees.expectedIn(target, model);
        final Object converted;
        try {
            converted = target.ops().convertTo(source.ops(), tree);
        } catch (final IllegalArgumentException e) {
            final boolean sameFormat = source == target && source != Format.JACKSON_TOML;
            final boolean rejected = !target.hasNull() && Trees.hasNullInList(model)
                    || !sameFormat && Trees.hasNumberWithoutDecimal(model);
            if (!rejected) {
                fail(source + " -> " + target + ": " + e + " for " + model + " from " + text, e);
            }
            return;
        }
        if (!target.hasNull() && Trees.hasNullInList(model)) {
            fail(source + " -> " + target + ": null in a list was accepted: " + model);
        }
        final String mismatch = Trees.mismatch(expected, Trees.read(target.ops(), converted));
        if (mismatch != null) {
            fail(source + " -> " + target + ": " + mismatch + " from " + text);
        }
    }

    /** Returns the tree, or {@code null} if the library rejects the text. */
    @Nullable
    private static Object parse(@NotNull final Format format, @NotNull final String text) {
        try {
            if (format == Format.JACKSON_XML) {
                return JacksonXmlOps.INSTANCE.mapper().readTree(text);
            }
            return TextFormats.read(format, text);
        } catch (final UncheckedIOException | JacksonException | JsonParseException | YAMLException
                       | IllegalStateException e) {
            return null; // The library rejects the text, or reads no node
        } catch (final IllegalArgumentException e) {
            if (format == Format.SNAKE_YAML) {
                return null; // wrap: two keys of a map become the same string, as documented
            }
            throw e;
        }
    }
}
