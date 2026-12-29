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

package de.splatgames.aether.datafixers.cli.util;

import com.code_intelligence.jazzer.api.FuzzedDataProvider;
import com.code_intelligence.jazzer.junit.FuzzTest;
import com.fasterxml.jackson.databind.JsonNode;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.cli.format.FormatParseException;
import de.splatgames.aether.datafixers.cli.format.JsonGsonFormatHandler;
import de.splatgames.aether.datafixers.cli.format.JsonJacksonFormatHandler;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.codec.json.jackson.JacksonJsonOps;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;

import java.math.BigDecimal;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Feeds the reading and writing of the version field with random documents and paths.
 *
 * <p>The oracle is written from the documented rules, not from the code: a path is names joined by dots; the
 * version is a whole number from 0 to 2,147,483,647, or text of digits only; everything else is an
 * {@link IllegalArgumentException}. Gson and Jackson trees of the same text must give the same answer, and
 * the version that {@link VersionWriter} wrote is the one read back.</p>
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("Version field with random documents and paths")
class VersionFieldFuzzTest {

    private static final Pattern DIGITS = Pattern.compile("[0-9]+");

    private static final JsonGsonFormatHandler GSON = new JsonGsonFormatHandler();

    private static final JsonJacksonFormatHandler JACKSON = new JsonJacksonFormatHandler();

    @FuzzTest(maxDuration = "30s")
    @DisplayName("reading follows the documented rules, the same for Gson and Jackson")
    void reading(@NotNull final FuzzedDataProvider data) {
        final String path = data.consumeString(20);
        final String text = data.consumeRemainingAsString();
        final JsonElement gson;
        final JsonNode jackson;
        try {
            gson = GSON.parse(text);
            jackson = JACKSON.parse(text);
        } catch (final FormatParseException notJson) {
            return;
        }

        final Integer expected = expectedVersion(gson, path);
        final Integer fromGson = read(gson, GsonOps.INSTANCE, path);
        final Integer fromJackson = read(jackson, JacksonJsonOps.INSTANCE, path);

        assertThat(fromGson).as("Gson, path %s in %s", path, text).isEqualTo(expected);
        assertThat(fromJackson).as("Jackson, path %s in %s", path, text).isEqualTo(expected);
    }

    @FuzzTest(maxDuration = "30s")
    @DisplayName("the written version is read back, in the form the field had")
    void writing(@NotNull final FuzzedDataProvider data) {
        final String path = data.consumeString(20);
        final int version = data.consumeInt(0, Integer.MAX_VALUE);
        final boolean asString = data.consumeBoolean();
        final String text = data.consumeRemainingAsString();
        final JsonElement tree;
        try {
            tree = GSON.parse(text);
        } catch (final FormatParseException notJson) {
            return;
        }
        final Dynamic<JsonElement> before = new Dynamic<>(GsonOps.INSTANCE, tree);
        final Dynamic<JsonElement> written;
        try {
            written = VersionWriter.write(before, path, new DataVersion(version), asString);
        } catch (final IllegalArgumentException refused) {
            if (walkable(path)) {
                assertThat(refused).hasMessageStartingWith("Cannot write the version to " + path);
            } else {
                assertThat(refused).hasMessage(path.isEmpty()
                        ? "Field path cannot be empty" : "Invalid field path format: " + path);
            }
            return;
        }
        assertThat(walkable(path)).as("a path %s that VersionExtractor refuses is refused", path).isTrue();

        assertThat(VersionExtractor.extract(written.value(), GsonOps.INSTANCE, path).getVersion())
                .as("path %s in %s", path, text).isEqualTo(version);
        final JsonElement old = walk(tree, path);
        final boolean wasText = old instanceof JsonPrimitive primitive ? primitive.isString() : asString;
        assertThat(VersionExtractor.isString(written.value(), GsonOps.INSTANCE, path))
                .as("form of path %s in %s", path, text).isEqualTo(wasText);
    }

    @Nullable
    private static <T> Integer read(@NotNull final T tree,
                                    @NotNull final de.splatgames.aether.datafixers.api.dynamic.DynamicOps<T> ops,
                                    @NotNull final String path) {
        try {
            return VersionExtractor.extract(tree, ops, path).getVersion();
        } catch (final IllegalArgumentException refused) {
            assertThat(refused.getMessage()).as("a message for people").isNotBlank();
            return null;
        }
    }

    /**
     * The documented rules, applied to a Gson tree by hand.
     *
     * @return the version, or {@code null} for an error
     */
    @Nullable
    private static Integer expectedVersion(@NotNull final JsonElement tree, @NotNull final String path) {
        final JsonElement value = walk(tree, path);
        if (!(value instanceof JsonPrimitive primitive)) {
            return null;
        }
        if (primitive.isString()) {
            final String text = primitive.getAsString();
            if (!DIGITS.matcher(text).matches()) {
                return null;
            }
            final BigDecimal number = new BigDecimal(text);
            return number.compareTo(BigDecimal.valueOf(Integer.MAX_VALUE)) <= 0 ? number.intValue() : null;
        }
        if (!primitive.isNumber()) {
            return null;
        }
        final BigDecimal number;
        try {
            number = new BigDecimal(primitive.getAsNumber().toString());
        } catch (final NumberFormatException notFinite) {
            return null;
        }
        final boolean whole = number.signum() == 0 || number.stripTrailingZeros().scale() <= 0;
        return whole && number.signum() >= 0 && number.compareTo(BigDecimal.valueOf(Integer.MAX_VALUE)) <= 0
                ? number.intValueExact() : null;
    }

    /**
     * Follows a path of names joined by dots.
     *
     * @return the value, or {@code null} if the path is not valid or leads nowhere
     */
    @Nullable
    private static JsonElement walk(@NotNull final JsonElement tree, @NotNull final String path) {
        if (!walkable(path)) {
            return null;
        }
        JsonElement current = tree;
        for (final String name : path.split("\\.", -1)) {
            if (!(current instanceof JsonObject object) || !object.has(name)) {
                return null;
            }
            current = object.get(name);
        }
        return current;
    }

    private static boolean walkable(@NotNull final String path) {
        return !path.isEmpty() && !path.startsWith(".") && !path.endsWith(".") && !path.contains("..");
    }

    @FuzzTest(maxDuration = "30s")
    @DisplayName("a path that is not valid is refused before anything is read")
    void invalidPaths(@NotNull final FuzzedDataProvider data) {
        final String name = data.consumeString(8).replace(".", "");
        final String path = switch (data.consumeInt(0, 3)) {
            case 0 -> "";
            case 1 -> "." + name;
            case 2 -> name + ".";
            default -> name + ".." + name;
        };
        final JsonElement tree = new JsonObject();

        assertThatThrownBy(() -> VersionExtractor.extract(tree, GsonOps.INSTANCE, path))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(path.isEmpty() ? "Field path cannot be empty" : "Invalid field path format: " + path);
    }
}
