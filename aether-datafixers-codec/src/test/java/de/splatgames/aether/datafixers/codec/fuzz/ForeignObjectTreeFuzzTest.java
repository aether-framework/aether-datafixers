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
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.MissingNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import de.splatgames.aether.datafixers.codec.testsupport.Format;
import de.splatgames.aether.datafixers.codec.testsupport.Trees;
import de.splatgames.aether.datafixers.codec.yaml.snakeyaml.SnakeYamlOps;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.fail;

/**
 * Builds foreign trees from random bytes, with the values that a parser can produce beyond the plain kinds:
 * dates, binary values, sets, keys that are no text and Java {@code null} for SnakeYAML; binary values, missing
 * nodes and every number node for Jackson.
 *
 * <p>The adapter reads every such tree with its own methods without an exception, and {@code convertTo} into each of
 * the six formats gives the same data, as far as the target holds it, or an {@link IllegalArgumentException} for
 * null in a TOML list. For SnakeYAML, {@code wrap} either gives text keys or, if two keys become the same text,
 * throws the documented {@link IllegalArgumentException}; {@code unwrap} of the wrapped tree has no sentinel left.</p>
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("Foreign object trees from random bytes")
class ForeignObjectTreeFuzzTest {

    private static final int MAX_DEPTH = 6;

    @FuzzTest(maxDuration = "30s")
    @DisplayName("SnakeYAML objects")
    void snakeYamlObjects(@NotNull final FuzzedDataProvider data) {
        final Object raw = snake(data, 0);
        final Object wrapped;
        try {
            wrapped = SnakeYamlOps.wrap(raw);
        } catch (final IllegalArgumentException e) {
            if (!String.valueOf(e.getMessage()).startsWith("Two keys of a YAML map become the same string")) {
                throw e;
            }
            return;
        }
        if (containsSentinel(SnakeYamlOps.unwrap(wrapped))) {
            fail("unwrap left the null sentinel in " + raw);
        }
        convertEverywhere(Format.SNAKE_YAML, wrapped);
    }

    @FuzzTest(maxDuration = "30s")
    @DisplayName("Jackson nodes")
    void jacksonNodes(@NotNull final FuzzedDataProvider data) {
        final JsonNode tree = jackson(data, 0);
        for (final Format source : List.of(Format.JACKSON_JSON, Format.JACKSON_YAML, Format.JACKSON_XML)) {
            convertEverywhere(source, tree);
        }
    }

    private static void convertEverywhere(@NotNull final Format source, @NotNull final Object tree) {
        final Object model = Trees.read(source.ops(), tree);
        for (final Format target : Format.values()) {
            final Object converted;
            try {
                converted = target.ops().convertTo(source.ops(), tree);
            } catch (final IllegalArgumentException e) {
                if (target.hasNull() || !Trees.hasNullInList(model)) {
                    throw new AssertionError(source + " -> " + target + ": " + e + " for " + model, e);
                }
                continue;
            }
            final String mismatch = Trees.mismatch(Trees.expectedIn(target, model),
                    Trees.read(target.ops(), converted));
            if (mismatch != null) {
                fail(source + " -> " + target + ": " + mismatch + " for " + model);
            }
        }
    }

    private static boolean containsSentinel(@Nullable final Object value) {
        if (SnakeYamlOps.isNull(value)) {
            return true;
        }
        if (value instanceof Map<?, ?> map) {
            return map.values().stream().anyMatch(ForeignObjectTreeFuzzTest::containsSentinel);
        }
        if (value instanceof Iterable<?> iterable) {
            for (final Object element : iterable) {
                if (containsSentinel(element)) {
                    return true;
                }
            }
        }
        return false;
    }

    @Nullable
    private static Object snake(@NotNull final FuzzedDataProvider data, final int depth) {
        final int kind = data.consumeInt(0, depth >= MAX_DEPTH ? 9 : 12);
        return switch (kind) {
            case 0 -> null;
            case 1 -> data.consumeBoolean();
            case 2 -> data.consumeString(20);
            case 3 -> data.consumeInt();
            case 4 -> data.consumeLong();
            case 5 -> data.consumeDouble();
            case 6 -> new BigInteger(1, data.consumeBytes(20)).subtract(BigInteger.TEN.pow(20));
            case 7 -> new Date(data.consumeLong(-62_135_596_800_000L, 253_402_300_799_999L));
            case 8 -> data.consumeBytes(10);
            case 9 -> {
                final List<Object> list = new ArrayList<>();
                final int size = data.consumeInt(0, 4);
                for (int i = 0; i < size; i++) {
                    list.add(snake(data, depth + 1));
                }
                yield list;
            }
            case 10 -> {
                final Set<Object> set = new LinkedHashSet<>();
                final int size = data.consumeInt(0, 4);
                for (int i = 0; i < size; i++) {
                    set.add(scalarKey(data));
                }
                yield set;
            }
            default -> {
                final Map<Object, Object> map = new LinkedHashMap<>();
                final int size = data.consumeInt(0, 4);
                for (int i = 0; i < size; i++) {
                    map.put(scalarKey(data), snake(data, depth + 1));
                }
                yield map;
            }
        };
    }

    /** A key as SnakeYAML can read it: text, a number, a boolean, a date, binary or null. */
    @Nullable
    private static Object scalarKey(@NotNull final FuzzedDataProvider data) {
        return switch (data.consumeInt(0, 6)) {
            case 0 -> null;
            case 1 -> data.consumeInt(-3, 3);
            case 2 -> data.consumeBoolean();
            case 3 -> new Date(data.consumeLong(0L, 4_102_444_800_000L));
            case 4 -> data.consumeBytes(4);
            case 5 -> data.consumeDouble();
            default -> data.consumeString(6);
        };
    }

    @NotNull
    private static JsonNode jackson(@NotNull final FuzzedDataProvider data, final int depth) {
        final JsonNodeFactory nodes = JsonNodeFactory.instance;
        final int kind = data.consumeInt(0, depth >= MAX_DEPTH ? 12 : 14);
        return switch (kind) {
            case 0 -> nodes.nullNode();
            case 1 -> MissingNode.getInstance();
            case 2 -> nodes.booleanNode(data.consumeBoolean());
            case 3 -> nodes.textNode(data.consumeString(20));
            case 4 -> nodes.numberNode(data.consumeInt());
            case 5 -> nodes.numberNode(data.consumeLong());
            case 6 -> nodes.numberNode(data.consumeShort());
            case 7 -> nodes.numberNode(data.consumeFloat());
            case 8 -> nodes.numberNode(data.consumeDouble());
            case 9 -> nodes.numberNode(new BigInteger(data.consumeLong()
                    + Integer.toUnsignedString(data.consumeInt())));
            case 10 -> nodes.numberNode(new BigDecimal(BigInteger.valueOf(data.consumeLong()), data.consumeInt(-50,
                    50)));
            case 11 -> nodes.binaryNode(data.consumeBytes(10));
            case 12 -> nodes.textNode("");
            case 13 -> {
                final var array = nodes.arrayNode();
                final int size = data.consumeInt(0, 4);
                for (int i = 0; i < size; i++) {
                    array.add(jackson(data, depth + 1));
                }
                yield array;
            }
            default -> {
                final ObjectNode object = nodes.objectNode();
                final int size = data.consumeInt(0, 4);
                for (int i = 0; i < size; i++) {
                    object.set(data.consumeString(6), jackson(data, depth + 1));
                }
                yield object;
            }
        };
    }
}
