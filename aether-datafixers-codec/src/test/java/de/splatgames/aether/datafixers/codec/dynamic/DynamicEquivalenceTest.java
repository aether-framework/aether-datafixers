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

package de.splatgames.aether.datafixers.codec.dynamic;

import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.codec.testsupport.Format;
import de.splatgames.aether.datafixers.codec.testsupport.TreeGen;
import de.splatgames.aether.datafixers.codec.testsupport.Trees;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.fail;

/**
 * Two ways to do one thing: each method of {@link Dynamic} gives what its counterpart in {@link DynamicOps} gives,
 * for generated data of all six adapters.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("Dynamic and DynamicOps agree on generated data")
class DynamicEquivalenceTest {

    private static final int SEEDS = 300;

    @ParameterizedTest(name = "{0}")
    @EnumSource(Format.class)
    @DisplayName("get, has, set, remove and the readers of Dynamic match the methods of the ops")
    void dynamicMatchesOps(@NotNull final Format format) {
        final DynamicOps<Object> ops = format.ops();
        TreeGen.seeds(SEEDS).forEach(seed -> {
            final TreeGen gen = new TreeGen(seed, format.hasNull(), 3, 5);
            final Object tree = Trees.build(ops, gen.random().nextBoolean() ? gen.document() : gen.value());
            final Dynamic<Object> dynamic = new Dynamic<>(ops, tree);
            final List<String> keys = new ArrayList<>(List.of("a", gen.key()));
            if (Trees.read(ops, tree) instanceof Map<?, ?> map) {
                map.keySet().forEach(key -> keys.add((String) key));
            }
            final Object value = Trees.build(ops, Trees.expectedIn(format, gen.value()));
            for (final String key : keys) {
                final Object byOps = ops.get(tree, key);
                final Dynamic<Object> byDynamic = dynamic.get(key);
                check(seed, format, "get " + key, byOps == null ? null : Trees.read(ops, byOps),
                        byDynamic == null ? null : Trees.read(ops, byDynamic.value()));
                check(seed, format, "has " + key, ops.has(tree, key), dynamic.has(key));
                check(seed, format, "set " + key, Trees.read(ops, ops.set(tree, key, value)),
                        Trees.read(ops, dynamic.set(key, new Dynamic<>(ops, value)).value()));
                check(seed, format, "remove " + key, Trees.read(ops, ops.remove(tree, key)),
                        Trees.read(ops, dynamic.remove(key).value()));
            }
            final Optional<Number> number = ops.getNumberValue(tree).result();
            check(seed, format, "asInt", number.map(Number::intValue), dynamic.asInt().result());
            check(seed, format, "asLong", number.map(Number::longValue), dynamic.asLong().result());
            check(seed, format, "asShort", number.map(Number::shortValue), dynamic.asShort().result());
            check(seed, format, "asByte", number.map(Number::byteValue), dynamic.asByte().result());
            check(seed, format, "asDouble", number.map(Number::doubleValue), dynamic.asDouble().result());
            check(seed, format, "asFloat", number.map(Number::floatValue), dynamic.asFloat().result());
            check(seed, format, "asString", ops.getStringValue(tree).result(), dynamic.asString().result());
            check(seed, format, "asBoolean", ops.getBooleanValue(tree).result(), dynamic.asBoolean().result());
            check(seed, format, "isMap", ops.isMap(tree), dynamic.isMap());
            check(seed, format, "isList", ops.isList(tree), dynamic.isList());
            check(seed, format, "asListStream", ops.getList(tree).result().map(stream -> stream.toList().size()),
                    dynamic.asListStream().result().map(stream -> stream.toList().size()));
            check(seed, format, "asMapStream", ops.getMapEntries(tree).result().map(stream -> stream.toList().size()),
                    dynamic.asMapStream().result().map(stream -> stream.toList().size()));
        });
    }

    private static void check(final long seed, @NotNull final Format format, @NotNull final String what,
                              @Nullable final Object byOps,
                              @Nullable final Object byDynamic) {
        if (!Objects.equals(byOps, byDynamic) && (byOps == null || byDynamic == null
                || Trees.mismatch(byOps, byDynamic) != null)) {
            fail("seed " + seed + ", " + format + ", " + what + ": ops " + byOps + " but Dynamic " + byDynamic);
        }
    }
}
