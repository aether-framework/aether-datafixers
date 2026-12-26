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

package de.splatgames.aether.datafixers.codec.contract;

import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.api.util.Pair;
import de.splatgames.aether.datafixers.codec.testsupport.Format;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.function.Executable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThatNullPointerException;

/**
 * Passes {@code null} to every parameter of every method of the six adapters.
 *
 * <p>Each parameter of {@code DynamicOps} is {@code @NotNull}; every adapter rejects {@code null} at once with a
 * {@link NullPointerException} whose message names the parameter, the same name in all six.</p>
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("Null arguments of all six adapters")
class OpsNullRejectionTest {

    @TestFactory
    @DisplayName("every parameter rejects null with its name")
    @NotNull
    @SuppressWarnings("NullAway") // Passes null on purpose
    Stream<DynamicTest> everyParameterRejectsNull() {
        final List<DynamicTest> tests = new ArrayList<>();
        for (final Format format : Format.values()) {
            final DynamicOps<Object> ops = format.ops();
            final Object x = ops.emptyMap();
            final Object k = ops.createString("k");
            final Map<String, Executable> calls = new LinkedHashMap<>();
            calls.put("isMap value", () -> ops.isMap(null));
            calls.put("isList value", () -> ops.isList(null));
            calls.put("isString value", () -> ops.isString(null));
            calls.put("isNumber value", () -> ops.isNumber(null));
            calls.put("isBoolean value", () -> ops.isBoolean(null));
            calls.put("createString value", () -> ops.createString(null));
            calls.put("createNumeric value", () -> ops.createNumeric(null));
            calls.put("getStringValue input", () -> ops.getStringValue(null));
            calls.put("getNumberValue input", () -> ops.getNumberValue(null));
            calls.put("getBooleanValue input", () -> ops.getBooleanValue(null));
            calls.put("createList values", () -> ops.createList(null));
            calls.put("getList input", () -> ops.getList(null));
            calls.put("mergeToList list", () -> ops.mergeToList(null, x));
            calls.put("mergeToList value", () -> ops.mergeToList(ops.emptyList(), null));
            calls.put("get input", () -> ops.get(null, "k"));
            calls.put("get key", () -> ops.get(x, null));
            calls.put("set input", () -> ops.set(null, "k", x));
            calls.put("set key", () -> ops.set(x, null, x));
            calls.put("set newValue", () -> ops.set(x, "k", null));
            calls.put("remove input", () -> ops.remove(null, "k"));
            calls.put("remove key", () -> ops.remove(x, null));
            calls.put("has input", () -> ops.has(null, "k"));
            calls.put("has key", () -> ops.has(x, null));
            calls.put("createMap entries", () -> ops.createMap((Stream<Pair<Object, Object>>) null));
            calls.put("createMap map", () -> ops.createMap((Map<Object, Object>) null));
            calls.put("getMapEntries input", () -> ops.getMapEntries(null));
            calls.put("mergeToMap map", () -> ops.mergeToMap(null, k, x));
            calls.put("mergeToMap key", () -> ops.mergeToMap(x, null, x));
            calls.put("mergeToMap value", () -> ops.mergeToMap(x, k, null));
            calls.put("mergeToMap(map, other) map", () -> ops.mergeToMap(null, x));
            calls.put("mergeToMap(map, other) other", () -> ops.mergeToMap(x, null));
            calls.put("convertTo sourceOps", () -> ops.convertTo(null, x));
            calls.put("convertTo input", () -> ops.convertTo(ops, null));
            calls.forEach((name, call) -> {
                final String parameter = name.substring(name.lastIndexOf(' ') + 1);
                tests.add(DynamicTest.dynamicTest(format + " " + name, () -> assertThatNullPointerException()
                        .isThrownBy(call::execute).withMessage(parameter + " must not be null")));
            });
        }
        return tests.stream();
    }
}
