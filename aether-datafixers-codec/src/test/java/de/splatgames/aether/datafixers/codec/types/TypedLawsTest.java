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

package de.splatgames.aether.datafixers.codec.types;

import com.google.gson.JsonElement;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.optic.Finder;
import de.splatgames.aether.datafixers.api.result.DataResult;
import de.splatgames.aether.datafixers.api.type.Type;
import de.splatgames.aether.datafixers.api.type.Typed;
import de.splatgames.aether.datafixers.api.type.template.TypeFamily;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.List;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Laws of {@link Typed} for values read from data of generated schemas.
 *
 * <p>Taking the children of a typed value and putting them back changes nothing, at every level. Encoding a typed
 * value equals writing its value with its type, and updating along a finder equals updating the encoded data.</p>
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("Typed laws on generated schemas")
class TypedLawsTest {

    private static final String SEEDS = "de.splatgames.aether.datafixers.codec.types.Gen#seeds";
    private static final int CASES = 120;

    @NotNull
    @SuppressWarnings("unchecked")
    private static Typed<Object> typed(@NotNull final Gen gen) {
        final TypeShapes.Schema schema = TypeShapes.any(gen, 4);
        final Type<Object> type = (Type<Object>) schema.template().apply(TypeFamily.empty());
        final JsonElement data = schema.data().apply(gen);
        return type.readTyped(new Dynamic<>(GsonOps.INSTANCE, data)).result().orElseThrow();
    }

    /**
     * Checks that withChildren(children()) gives back the value, here and in every child, down to the leaves.
     */
    private static void assertChildrenRoundTrip(@NotNull final Typed<?> typed, final int depth) {
        final DataResult<List<Typed<?>>> children = typed.children(GsonOps.INSTANCE);
        assertThat(children.error()).as("children of %s", typed).isEmpty();
        final List<Typed<?>> list = children.result().orElseThrow();
        final DataResult<? extends Typed<?>> rebuilt = typed.withChildren(GsonOps.INSTANCE, list);
        assertThat(rebuilt.error()).as("withChildren of %s", typed).isEmpty();
        assertThat(rebuilt.result().orElseThrow()).as("withChildren(children()) of %s", typed).isEqualTo(typed);
        if (depth > 0) {
            list.forEach(child -> assertChildrenRoundTrip(child, depth - 1));
        }
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource(SEEDS)
    @DisplayName("withChildren(children()) gives back the same value at every level")
    void childrenRoundTrip(final long seed) {
        Gen.forAll(seed, CASES, (gen, i) -> assertChildrenRoundTrip(typed(gen), 12));
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource(SEEDS)
    @DisplayName("encode equals write, and an identity update changes nothing")
    void encodeAndIdentityUpdate(final long seed) {
        Gen.forAll(seed, CASES, (gen, i) -> {
            final Typed<Object> typed = typed(gen);
            final JsonElement written = typed.type().write(typed.value(), GsonOps.INSTANCE).result().orElseThrow()
                    .value();
            assertThat(typed.encode(GsonOps.INSTANCE).result().orElseThrow().value()).isEqualTo(written);
            assertThat(typed.encodeOrThrow(GsonOps.INSTANCE).value()).isEqualTo(written);
            assertThat(typed.update(Function.identity())).isEqualTo(typed);
            assertThat(typed.updateDynamic(GsonOps.INSTANCE, Function.identity()).result()).contains(typed);
            assertThat(typed.withValue(typed.value())).isEqualTo(typed).hasSameHashCodeAs(typed);
        });
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource(SEEDS)
    @DisplayName("getAt and updateAt with the identity finder see and keep the whole encoded value")
    void identityFinder(final long seed) {
        Gen.forAll(seed, CASES, (gen, i) -> {
            final Typed<Object> typed = typed(gen);
            final JsonElement encoded = typed.encode(GsonOps.INSTANCE).result().orElseThrow().value();
            assertThat(typed.getAt(GsonOps.INSTANCE, Finder.identity()).result().map(Dynamic::value))
                    .contains(encoded);
            assertThat(typed.updateAt(GsonOps.INSTANCE, Finder.identity(), d -> d).result()).contains(typed);
            assertThat(typed.getAt(GsonOps.INSTANCE, Finder.field("no_such_field_" + i)).error())
                    .contains("Path not found: field[no_such_field_" + i + "]");
        });
    }
}
