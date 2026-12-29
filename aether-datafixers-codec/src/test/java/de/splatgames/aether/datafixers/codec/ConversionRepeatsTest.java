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
package de.splatgames.aether.datafixers.codec;

import com.google.gson.JsonArray;
import com.fasterxml.jackson.databind.JsonNode;
import com.google.gson.JsonElement;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.codec.internal.Conversions;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.codec.json.jackson.JacksonJsonOps;
import de.splatgames.aether.datafixers.codec.yaml.snakeyaml.SnakeYamlOps;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.yaml.snakeyaml.Yaml;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Checks that a conversion between formats converts a list or map that occurs more than once in its input once: into
 * SnakeYAML the result takes all its places, into Gson and Jackson each further place gets a copy, whose values are
 * counted. A list or map that contains itself is refused.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("Repeated lists and maps in conversions")
class ConversionRepeatsTest {

    private static final String REPEATS = "Lists, maps or sets that occur more than once would make more than "
            + Conversions.MAX_REPEATED_VALUES + " values again";

    /**
     * Returns a list of 100,001 numbers.
     */
    private static List<Integer> longList() {
        return IntStream.rangeClosed(0, 100_000).boxed().collect(Collectors.toCollection(ArrayList::new));
    }

    @Test
    @DisplayName("YAML aliases that were not passed through wrap are counted")
    void yamlWithoutWrap() {
        final Object loaded = new Yaml().load("a: &a [1, 2]\nb: [*a, *a]\n");

        final JsonElement converted = new Dynamic<>(SnakeYamlOps.INSTANCE, loaded).convert(GsonOps.INSTANCE).value();

        assertThat(converted.toString()).isEqualTo("{\"a\":[1,2],\"b\":[[1,2],[1,2]]}");
    }

    @Test
    @DisplayName("a long list of SnakeYAML used twice is converted into Gson with a copy for each place")
    void repeatedSnakeYamlList() {
        final List<Integer> list = longList();

        final JsonArray inList = GsonOps.INSTANCE.convertTo(SnakeYamlOps.INSTANCE, List.of(list, list))
                .getAsJsonArray();
        final JsonElement inMap = GsonOps.INSTANCE.convertTo(SnakeYamlOps.INSTANCE, Map.of("a", list, "b", list));

        assertThat(inList.get(1)).isEqualTo(inList.get(0)).isNotSameAs(inList.get(0));
        assertThat(inList.get(1).getAsJsonArray()).hasSize(100_001);
        assertThat(inMap.getAsJsonObject().get("b")).isEqualTo(inList.get(0))
                .isNotSameAs(inMap.getAsJsonObject().get("a"));
    }

    @Test
    @DisplayName("a long list of SnakeYAML used twice is converted into SnakeYAML once, and both places hold it")
    void repeatedSnakeYamlListIntoSnakeYaml() {
        final List<Integer> list = longList();

        final List<?> twice = (List<?>) Conversions.convert(SnakeYamlOps.INSTANCE, List.of(list, list),
                SnakeYamlOps.INSTANCE);

        assertThat(twice.get(0)).isEqualTo(list).isNotSameAs(list).isSameAs(twice.get(1));
    }

    @Test
    @DisplayName("lists that refer to each other many times are refused by a conversion into Gson or Jackson")
    void nestedReferences() {
        Object list = List.of(1, 2);
        for (int i = 0; i < 24; i++) {
            list = List.of(list, list);
        }
        final Object nested = list;

        assertThatThrownBy(() -> GsonOps.INSTANCE.convertTo(SnakeYamlOps.INSTANCE, nested))
                .isInstanceOf(IllegalArgumentException.class).hasMessage(REPEATS);
        assertThatThrownBy(() -> JacksonJsonOps.INSTANCE.convertTo(SnakeYamlOps.INSTANCE, nested))
                .isInstanceOf(IllegalArgumentException.class).hasMessage(REPEATS);
        final List<?> copy = (List<?>) Conversions.convert(SnakeYamlOps.INSTANCE, nested, SnakeYamlOps.INSTANCE);
        assertThat(copy.get(0)).isSameAs(copy.get(1));
    }

    @Test
    @DisplayName("a default map in each of many entries is converted into Gson, as it adds a few values per entry")
    void defaultInManyEntries() {
        final Map<String, Object> defaults = new LinkedHashMap<>();
        for (int i = 0; i < 10; i++) {
            defaults.put("f" + i, i);
        }
        final List<Object> entries = new ArrayList<>();
        for (int i = 0; i < 200_000; i++) {
            final Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("id", i);
            entry.put("pos", defaults);
            entries.add(entry);
        }

        final JsonArray converted = GsonOps.INSTANCE.convertTo(SnakeYamlOps.INSTANCE, entries).getAsJsonArray();

        assertThat(converted).hasSize(200_000);
        final JsonElement last = converted.get(199_999).getAsJsonObject().get("pos");
        assertThat(last.getAsJsonObject().size()).isEqualTo(10);
        assertThat(last).isNotSameAs(converted.get(0).getAsJsonObject().get("pos"));
    }

    @Test
    @DisplayName("an array of Gson used twice is converted once per place, without a limit")
    void repeatedGsonArray() {
        final JsonArray array = new JsonArray();
        longList().forEach(array::add);
        final JsonArray twice = new JsonArray();
        twice.add(array);
        twice.add(array);

        final JsonNode converted = JacksonJsonOps.INSTANCE.convertTo(GsonOps.INSTANCE, twice);

        assertThat(converted.get(1)).hasSize(100_001).isNotSameAs(converted.get(0));
    }

    @Test
    @DisplayName("a list that contains itself is an IllegalArgumentException that says so")
    void listThatContainsItself() {
        final Object loaded = new Yaml().load("a: &a [*a]");

        assertThatThrownBy(() -> GsonOps.INSTANCE.convertTo(SnakeYamlOps.INSTANCE, loaded))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("A list, map or set contains itself");
    }

    /**
     * Returns a list that holds one list of 1000 numbers the given number of times, as YAML aliases do.
     */
    private static List<?> references(final int count) {
        final List<Integer> thousand = IntStream.range(0, 1_000).boxed().collect(Collectors.toList());
        return new ArrayList<>(Collections.nCopies(count, thousand));
    }

    /**
     * Returns a list that holds one list of the given number of empty maps the given number of times.
     */
    private static List<?> emptyMaps(final int maps, final int places) {
        final List<Map<String, Object>> list = new ArrayList<>(maps);
        for (int i = 0; i < maps; i++) {
            list.add(new LinkedHashMap<>());
        }
        return new ArrayList<>(Collections.nCopies(places, list));
    }

    @Test
    @Timeout(10)
    @DisplayName("a list of many empty maps in many places is refused before the conversion builds its copies")
    void refusedBeforeBuilding() {
        final List<?> input = emptyMaps(300_000, 49);

        for (final DynamicOps<?> target : List.of(GsonOps.INSTANCE, JacksonJsonOps.INSTANCE)) {
            assertThatThrownBy(() -> target.convertTo(SnakeYamlOps.INSTANCE, input))
                    .isInstanceOf(IllegalArgumentException.class).hasMessage(REPEATS);
        }
    }

    @Test
    @DisplayName("a conversion from other operations counts an entry of a map once, with its key")
    void mapEntriesFromOtherOperations() {
        // Operations of another class, which the count before a conversion does not know
        @SuppressWarnings("unchecked")
        final DynamicOps<Object> other = (DynamicOps<Object>) Proxy.newProxyInstance(
                DynamicOps.class.getClassLoader(), new Class<?>[] {DynamicOps.class}, (proxy, method, args) -> {
                    try {
                        return method.invoke(SnakeYamlOps.INSTANCE, args);
                    } catch (final InvocationTargetException e) {
                        throw e.getCause();
                    }
                });
        final Map<String, Object> shared = new LinkedHashMap<>();
        for (int i = 0; i < 1_000; i++) {
            shared.put("f" + i, 0);
        }
        // 5002 places copy 5,001,000 entries again, half of MAX_REPEATED_VALUES; counting each key as a value of
        // its own would make it 10,002,000
        final int places = Conversions.MAX_REPEATED_VALUES / 2_000 + 2;

        final JsonNode converted = Conversions.convert(other, Collections.nCopies(places, shared),
                JacksonJsonOps.INSTANCE);

        assertThat(converted).hasSize(places);
        assertThat(converted.get(places - 1)).hasSize(1_000);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("walks")
    @DisplayName("a copy within SnakeYAML puts one copy of a list into all its places")
    void sharedInSnakeYaml(final String name, final Function<List<?>, Object> walk) {
        final List<?> input = references(200_000);

        final List<?> copy = (List<?>) walk.apply(input);

        assertThat(copy).hasSize(200_000);
        assertThat(copy.get(0)).isEqualTo(input.get(0)).isNotSameAs(input.get(0));
        assertThat(copy).allSatisfy(element -> assertThat(element).isSameAs(copy.get(0)));
    }

    static Stream<Arguments> walks() {
        return Stream.of(
                Arguments.of("copy within the format", (Function<List<?>, Object>) data ->
                        SnakeYamlOps.INSTANCE.convertTo(SnakeYamlOps.INSTANCE, data)),
                Arguments.of("SnakeYAML wrap", (Function<List<?>, Object>) SnakeYamlOps::wrap),
                Arguments.of("SnakeYAML unwrap", (Function<List<?>, Object>) SnakeYamlOps::unwrap));
    }
}
