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

package de.splatgames.aether.datafixers.api.contract;

import de.splatgames.aether.datafixers.api.codec.Codec;
import de.splatgames.aether.datafixers.api.codec.Codecs;
import de.splatgames.aether.datafixers.api.codec.Decoder;
import de.splatgames.aether.datafixers.api.codec.Encoder;
import de.splatgames.aether.datafixers.api.codec.MapCodec;
import de.splatgames.aether.datafixers.api.codec.RecordCodecBuilder;
import de.splatgames.aether.datafixers.api.dsl.DSL;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.api.optic.Affine;
import de.splatgames.aether.datafixers.api.optic.Finder;
import de.splatgames.aether.datafixers.api.optic.Getter;
import de.splatgames.aether.datafixers.api.optic.Iso;
import de.splatgames.aether.datafixers.api.optic.Lens;
import de.splatgames.aether.datafixers.api.optic.Optic;
import de.splatgames.aether.datafixers.api.optic.Prism;
import de.splatgames.aether.datafixers.api.optic.TestOps;
import de.splatgames.aether.datafixers.api.optic.Traversal;
import de.splatgames.aether.datafixers.api.result.DataResult;
import de.splatgames.aether.datafixers.api.type.Type;
import de.splatgames.aether.datafixers.api.type.Typed;
import de.splatgames.aether.datafixers.api.type.template.TypeFamily;
import de.splatgames.aether.datafixers.api.type.template.TypeTemplate;
import de.splatgames.aether.datafixers.api.util.Either;
import de.splatgames.aether.datafixers.api.util.Pair;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Parameter;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

/**
 * Every {@code @NotNull} parameter of the public API of codecs, results, optics, types and the DSL rejects
 * {@code null} with a {@link NullPointerException} that names the parameter.
 *
 * <p>The test calls each public method once per reference parameter, with {@code null} in that place and a valid
 * value everywhere else. Parameters documented as {@code @Nullable} are listed in {@link #NULLABLE}.</p>
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("Null rejection of the public API")
class NullRejectionContractTest {

    /**
     * Parameters that accept {@code null} by contract, as {@code Class#method/parameter}.
     */
    private static final Set<String> NULLABLE = Set.of(
            "Success#orElse/defaultValue",
            "Error#orElse/defaultValue",
            "Success#equals/obj",
            "Error#equals/obj",
            "Typed#equals/obj"
    );

    private static final Map<Class<?>, Object> SAMPLES = new LinkedHashMap<>();

    static {
        final Lens<Object, Object, Object, Object> lens = Lens.of("l", o -> o, (o, v) -> v);
        final Iso<Object, Object, Object, Object> iso = Iso.of("i", o -> o, o -> o);
        SAMPLES.put(String.class, "x");
        SAMPLES.put(Object.class, "x");
        SAMPLES.put(Integer.class, 1);
        SAMPLES.put(Codec.class, Codecs.INT);
        SAMPLES.put(Encoder.class, Codecs.INT);
        SAMPLES.put(Decoder.class, Codecs.INT);
        SAMPLES.put(MapCodec.class, Codecs.INT.fieldOf("x"));
        SAMPLES.put(Type.class, Type.INT);
        SAMPLES.put(TypeTemplate.class, DSL.intType());
        SAMPLES.put(TypeTemplate[].class, new TypeTemplate[]{DSL.intType(), DSL.string()});
        SAMPLES.put(String[].class, new String[]{"x"});
        SAMPLES.put(Type[].class, new Type<?>[]{Type.INT});
        SAMPLES.put(TypeFamily.class, TypeFamily.of(Type.INT));
        SAMPLES.put(DynamicOps.class, TestOps.INSTANCE);
        SAMPLES.put(Dynamic.class, new Dynamic<>(TestOps.INSTANCE, 1));
        SAMPLES.put(DataResult.class, DataResult.success(1));
        SAMPLES.put(Function.class, Function.identity());
        SAMPLES.put(BiFunction.class, (BiFunction<Object, Object, Object>) (a, b) -> a);
        SAMPLES.put(Supplier.class, (Supplier<Object>) () -> "x");
        SAMPLES.put(Consumer.class, (Consumer<Object>) o -> { });
        SAMPLES.put(Map.class, Map.of("a", Type.INT));
        SAMPLES.put(List.class, List.of());
        SAMPLES.put(Optional.class, Optional.empty());
        SAMPLES.put(Pair.class, Pair.of(1, 2));
        SAMPLES.put(Either.class, Either.left(1));
        SAMPLES.put(Lens.class, lens);
        SAMPLES.put(Iso.class, iso);
        SAMPLES.put(Optic.class, iso);
        SAMPLES.put(Prism.class, iso);
        SAMPLES.put(Affine.class, Affine.fromLens(lens));
        SAMPLES.put(Traversal.class, Traversal.fromLens(lens));
        SAMPLES.put(Getter.class, Getter.of("g", o -> o));
        SAMPLES.put(Finder.class, Finder.identity());
        SAMPLES.put(Typed.class, new Typed<>(Type.INT, 1));
    }

    @Nullable
    private static Object sample(@NotNull final Class<?> type) {
        if (type == int.class || type == long.class || type == short.class || type == byte.class) {
            return castNumber(type);
        }
        if (type == float.class) {
            return 0.0f;
        }
        if (type == double.class) {
            return 0.0;
        }
        if (type == boolean.class) {
            return false;
        }
        if (type == char.class) {
            return 'x';
        }
        final Object sample = SAMPLES.get(type);
        if (sample != null) {
            return sample;
        }
        if (type.isInterface()) {
            // A functional interface such as Function3: a proxy that is never called before the null check
            return Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (p, m, a) -> null);
        }
        return null;
    }

    @NotNull
    private static Object castNumber(@NotNull final Class<?> type) {
        if (type == int.class) {
            return 0;
        }
        if (type == long.class) {
            return 0L;
        }
        return type == short.class ? (Object) (short) 0 : (Object) (byte) 0;
    }

    /**
     * Returns the receivers whose public methods are checked: classes for static methods, instances for the rest.
     */
    @NotNull
    private static List<Object[]> receivers() {
        final List<Object[]> receivers = new ArrayList<>();
        for (final Class<?> type : List.of(Codecs.class, Codec.class, MapCodec.class, RecordCodecBuilder.class,
                DataResult.class, DSL.class, Type.class, TypeFamily.class, Lens.class, Prism.class, Iso.class,
                Affine.class, Traversal.class, Getter.class, Finder.class, Optic.class)) {
            receivers.add(new Object[]{type, null});
        }
        receivers.add(new Object[]{Codec.class, Codecs.INT});
        receivers.add(new Object[]{Codec.class, Codecs.list(Codecs.STRING)});
        receivers.add(new Object[]{MapCodec.class, Codecs.INT.fieldOf("a")});
        receivers.add(new Object[]{DataResult.class, DataResult.success(1)});
        receivers.add(new Object[]{DataResult.class, DataResult.error("e", 1)});
        receivers.add(new Object[]{Type.class, Type.list(Type.INT)});
        receivers.add(new Object[]{Type.class, Type.field("a", Type.INT)});
        receivers.add(new Object[]{Typed.class, new Typed<>(Type.INT, 1)});
        receivers.add(new Object[]{Lens.class, SAMPLES.get(Lens.class)});
        receivers.add(new Object[]{Iso.class, SAMPLES.get(Iso.class)});
        receivers.add(new Object[]{Prism.class, Prism.of("p", Optional::of, o -> o)});
        receivers.add(new Object[]{Affine.class, SAMPLES.get(Affine.class)});
        receivers.add(new Object[]{Traversal.class, SAMPLES.get(Traversal.class)});
        receivers.add(new Object[]{Getter.class, SAMPLES.get(Getter.class)});
        receivers.add(new Object[]{Finder.class, Finder.field("a")});
        receivers.add(new Object[]{Finder.class, Finder.field("a").then(Finder.index(0))});
        return receivers;
    }

    @TestFactory
    @DisplayName("each reference parameter rejects null with a message that names it")
    @NotNull
    Stream<DynamicTest> nullIsRejected() {
        final List<DynamicTest> tests = new ArrayList<>();
        for (final Object[] receiver : receivers()) {
            final Class<?> api = (Class<?>) receiver[0];
            final Object instance = receiver[1];
            final Method[] methods = (instance == null ? api : instance.getClass()).getMethods();
            Arrays.sort(methods, Comparator.comparing(Method::toGenericString));
            for (final Method method : methods) {
                if (method.isSynthetic() || method.getDeclaringClass() == Object.class
                        || Modifier.isStatic(method.getModifiers()) != (instance == null)
                        || (instance == null && method.getDeclaringClass() != api)) {
                    continue;
                }
                final Parameter[] parameters = method.getParameters();
                for (int index = 0; index < parameters.length; index++) {
                    if (parameters[index].getType().isPrimitive()) {
                        continue;
                    }
                    final String owner = instance == null ? api.getSimpleName() : instance.getClass().getSimpleName();
                    final String key = owner + "#" + method.getName() + "/" + parameters[index].getName();
                    if (NULLABLE.contains(key)) {
                        continue;
                    }
                    final int nullIndex = index;
                    final String name = (instance == null ? api.getSimpleName() : api.getSimpleName() + "[" + owner
                            + "]") + "." + method.getName() + Arrays.stream(parameters).map(p -> p.getType()
                            .getSimpleName()).toList() + " null " + parameters[index].getName();
                    tests.add(DynamicTest.dynamicTest(name, () -> assertRejectsNull(method, instance, parameters,
                            nullIndex)));
                }
            }
        }
        return tests.stream();
    }

    private static void assertRejectsNull(@NotNull final Method method, @Nullable final Object instance,
                                          @NotNull final Parameter[] parameters, final int nullIndex)
            throws IllegalAccessException {
        final Object[] arguments = new Object[parameters.length];
        for (int i = 0; i < parameters.length; i++) {
            arguments[i] = i == nullIndex ? null : sample(parameters[i].getType());
            if (i != nullIndex && arguments[i] == null && !parameters[i].getType().isPrimitive()) {
                fail("No sample for " + parameters[i].getType());
            }
        }
        if (method.isVarArgs() && nullIndex == parameters.length - 1) {
            // A null array, not an array with one null element
            arguments[nullIndex] = null;
        }
        method.setAccessible(true);
        try {
            method.invoke(instance, arguments);
        } catch (final InvocationTargetException e) {
            assertThat(e.getCause()).as("exception of %s", method)
                    .isInstanceOf(NullPointerException.class)
                    .hasMessageContaining(parameters[nullIndex].getName());
            return;
        }
        fail(method + " accepted null for " + parameters[nullIndex].getName());
    }
}
