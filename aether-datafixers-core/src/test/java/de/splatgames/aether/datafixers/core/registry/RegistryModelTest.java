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


package de.splatgames.aether.datafixers.core.registry;

import com.google.gson.JsonElement;
import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.api.codec.Codec;
import de.splatgames.aether.datafixers.api.codec.Codecs;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.fix.DataFix;
import de.splatgames.aether.datafixers.api.fix.DataFixerContext;
import de.splatgames.aether.datafixers.api.schema.Schema;
import de.splatgames.aether.datafixers.api.type.Type;
import de.splatgames.aether.datafixers.core.codec.SimpleCodecRegistry;
import de.splatgames.aether.datafixers.core.fix.DataFixRegistry;
import de.splatgames.aether.datafixers.core.schema.SimpleSchemaRegistry;
import de.splatgames.aether.datafixers.core.testsupport.JsonTrees;
import de.splatgames.aether.datafixers.core.type.SimpleTypeRegistry;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.TreeMap;
import java.util.stream.LongStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

/**
 * Random sequences of operations on the four registries of the core module against plain maps: registration,
 * lookup (with the next lower schema for a version without its own), replacement, freezing, and the documented
 * exceptions. Every step is checked, so a failure names the seed and the step.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("Registries against a model")
class RegistryModelTest {

    private static final int STEPS = 300;

    @NotNull
    static LongStream seeds() {
        return LongStream.of(JsonTrees.SEEDS);
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("SimpleSchemaRegistry: the floor schema of a version, replacement, and freezing")
    void schemaRegistry(final long seed) {
        final SplittableRandom random = new SplittableRandom(seed);
        final SimpleSchemaRegistry registry = new SimpleSchemaRegistry();
        final TreeMap<Integer, Schema> model = new TreeMap<>();
        boolean frozen = false;
        for (int step = 0; step < STEPS; step++) {
            final String label = "seed " + seed + " step " + step + " model " + model.keySet();
            final int version = random.nextInt(12);
            final DataVersion dataVersion = new DataVersion(version);
            switch (random.nextInt(8)) {
                case 0, 1 -> {
                    final Schema schema = new Schema(dataVersion, new SimpleTypeRegistry());
                    if (frozen) {
                        assertThatIllegalStateException().as(label).isThrownBy(() -> registry.register(schema))
                                .withMessage("Registry is frozen and cannot be modified");
                    } else {
                        registry.register(schema);
                        model.put(version, schema);
                    }
                }
                case 2 -> {
                    final int other = random.nextInt(12);
                    final Schema schema = new Schema(new DataVersion(other), new SimpleTypeRegistry());
                    if (frozen) {
                        assertThatIllegalStateException().as(label)
                                .isThrownBy(() -> registry.register(dataVersion, schema));
                    } else if (other != version) {
                        assertThatIllegalArgumentException().as(label)
                                .isThrownBy(() -> registry.register(dataVersion, schema))
                                .withMessageContaining("Version mismatch");
                    } else {
                        registry.register(dataVersion, schema);
                        model.put(version, schema);
                    }
                }
                case 3 -> {
                    final Map.Entry<Integer, Schema> floor = model.floorEntry(version);
                    assertThat(registry.get(dataVersion)).as(label).isSameAs(floor == null ? null : floor.getValue());
                    if (floor == null) {
                        assertThatIllegalStateException().as(label).isThrownBy(() -> registry.require(dataVersion))
                                .withMessage("No schema found for version: " + dataVersion);
                    } else {
                        assertThat(registry.require(dataVersion)).as(label).isSameAs(floor.getValue());
                    }
                }
                case 4 -> {
                    if (model.isEmpty()) {
                        assertThatIllegalStateException().as(label).isThrownBy(registry::latest)
                                .withMessage("No schemas registered");
                    } else {
                        assertThat(registry.latest()).as(label).isSameAs(model.lastEntry().getValue());
                    }
                }
                case 5 -> {
                    assertThat(registry.isEmpty()).as(label).isEqualTo(model.isEmpty());
                    assertThat(registry.versions()).as(label).containsExactlyInAnyOrderElementsOf(
                            model.keySet().stream().map(DataVersion::new).toList());
                    assertThat(registry.stream().toList()).as(label)
                            .containsExactlyInAnyOrderElementsOf(model.values());
                }
                case 6 -> {
                    if (random.nextInt(10) == 0) {
                        registry.freeze();
                        frozen = true;
                    }
                }
                default -> {
                    final var snapshot = registry.versions();
                    final int size = snapshot.size();
                    if (!frozen) {
                        registry.register(new Schema(new DataVersion(20 + step), new SimpleTypeRegistry()));
                        model.put(20 + step, registry.get(new DataVersion(20 + step)));
                    }
                    assertThat(snapshot).as("a snapshot of the versions does not change: " + label).hasSize(size);
                }
            }
            assertThat(registry.isFrozen()).as(label).isEqualTo(frozen);
        }
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("SimpleTypeRegistry and SimpleCodecRegistry: the last registration for a reference wins")
    void typeAndCodecRegistries(final long seed) {
        final SplittableRandom random = new SplittableRandom(seed);
        final SimpleTypeRegistry types = new SimpleTypeRegistry();
        final SimpleCodecRegistry codecs = new SimpleCodecRegistry();
        final Map<TypeReference, Type<?>> typeModel = new HashMap<>();
        final Map<TypeReference, Codec<?>> codecModel = new HashMap<>();
        boolean frozen = false;
        for (int step = 0; step < STEPS; step++) {
            final String label = "seed " + seed + " step " + step;
            final TypeReference ref = new TypeReference("t" + random.nextInt(6));
            switch (random.nextInt(5)) {
                case 0 -> {
                    final Type<?> type = random.nextBoolean() ? Type.named(ref.getId(), Type.INT)
                            : Type.named(ref.getId(), Type.STRING);
                    final Codec<?> codec = random.nextBoolean() ? Codecs.INT : Codecs.STRING;
                    if (frozen) {
                        assertThatIllegalStateException().as(label).isThrownBy(() -> types.register(type))
                                .withMessage("Registry is frozen and cannot be modified");
                        assertThatIllegalStateException().as(label).isThrownBy(() -> codecs.register(ref, codec))
                                .withMessage("Registry is frozen and cannot be modified");
                    } else {
                        types.register(type);
                        codecs.register(ref, codec);
                        typeModel.put(type.reference(), type);
                        codecModel.put(ref, codec);
                    }
                }
                case 1, 2 -> {
                    assertThat(types.get(ref)).as(label).isSameAs(typeModel.get(ref));
                    assertThat(types.has(ref)).as(label).isEqualTo(typeModel.containsKey(ref));
                    assertThat(codecs.get(ref)).as(label).isSameAs(codecModel.get(ref));
                    assertThat(codecs.has(ref)).as(label).isEqualTo(codecModel.containsKey(ref));
                }
                case 3 -> assertThat(types.references()).as(label)
                        .containsExactlyInAnyOrderElementsOf(typeModel.keySet());
                default -> {
                    if (random.nextInt(8) == 0) {
                        types.freeze();
                        codecs.freeze();
                        types.freeze();
                        frozen = true;
                    }
                }
            }
            assertThat(types.isFrozen()).as(label).isEqualTo(frozen);
            assertThat(codecs.isFrozen()).as(label).isEqualTo(frozen);
        }
    }

    /**
     * A fix that does nothing, known by its name.
     */
    private record NamedFix(@NotNull String name, @NotNull DataVersion fromVersion, @NotNull DataVersion toVersion)
            implements DataFix<JsonElement> {
        @NotNull
        @Override
        public Dynamic<JsonElement> apply(@NotNull final TypeReference type, @NotNull final Dynamic<JsonElement> input,
                                          @NotNull final DataFixerContext context) {
            return input;
        }
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("DataFixRegistry: fixes by start version, in the order of registration for the same start")
    void dataFixRegistry(final long seed) {
        final SplittableRandom random = new SplittableRandom(seed);
        final DataFixRegistry registry = new DataFixRegistry();
        final Map<TypeReference, List<NamedFix>> model = new HashMap<>();
        boolean frozen = false;
        for (int step = 0; step < STEPS; step++) {
            final TypeReference type = new TypeReference("t" + random.nextInt(3));
            final int a = random.nextInt(10);
            final int b = random.nextInt(10);
            final String label = "seed " + seed + " step " + step + " " + type.getId() + " " + a + ", " + b;
            final List<NamedFix> known = model.getOrDefault(type, List.of());
            switch (random.nextInt(6)) {
                case 0, 1 -> {
                    final NamedFix fix = new NamedFix("f" + step, new DataVersion(a), new DataVersion(b));
                    if (frozen) {
                        assertThatIllegalStateException().as(label).isThrownBy(() -> registry.register(type, fix))
                                .withMessage("Registry is frozen and cannot be modified");
                    } else if (a > b) {
                        assertThatIllegalArgumentException().as(label).isThrownBy(() -> registry.register(type, fix))
                                .withMessage("fix.fromVersion must be <= fix.toVersion for fix 'f" + step + "'");
                    } else {
                        registry.register(type, fix);
                        model.computeIfAbsent(type, k -> new ArrayList<>()).add(fix);
                    }
                }
                case 2 -> {
                    final List<NamedFix> expected = known.stream()
                            .sorted(Comparator.comparingInt(f -> f.fromVersion().getVersion()))
                            .filter(f -> f.fromVersion().getVersion() >= a && f.fromVersion().getVersion() <= b)
                            .toList();
                    assertThat(registry.getFixes(type, new DataVersion(a), new DataVersion(b))).as(label)
                            .containsExactlyElementsOf(expected);
                }
                case 3 -> assertThat(registry.getStepFixes(type, new DataVersion(a))).as(label)
                        .containsExactlyElementsOf(known.stream().filter(f -> f.fromVersion().getVersion() == a)
                                .toList());
                case 4 -> assertThat(registry.hasFixesInRange(type, new DataVersion(a), new DataVersion(b)))
                        .as(label).isEqualTo(known.stream().anyMatch(f -> f.fromVersion().getVersion() > a
                                && f.fromVersion().getVersion() <= b));
                default -> {
                    assertThat(registry.registeredTypes()).as(label)
                            .containsExactlyInAnyOrderElementsOf(model.keySet());
                    if (random.nextInt(10) == 0) {
                        registry.freeze();
                        frozen = true;
                    }
                }
            }
            assertThat(registry.isFrozen()).as(label).isEqualTo(frozen);
        }
    }
}
