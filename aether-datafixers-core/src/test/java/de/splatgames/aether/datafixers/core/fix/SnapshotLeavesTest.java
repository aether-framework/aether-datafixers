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



package de.splatgames.aether.datafixers.core.fix;

import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.codec.yaml.snakeyaml.SnakeYamlOps;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Checks how snapshots write values that are none of the kinds of JSON.
 */
@DisplayName("Snapshots of values that are no JSON")
class SnapshotLeavesTest {

    @Test
    @DisplayName("dates, binary values, sets, characters and enums of SnakeYAML data are written, not left out")
    void snakeYamlLeaves() {
        final Map<String, Object> data = new LinkedHashMap<>();
        data.put("date", new Date(0));
        data.put("bytes", new byte[]{1, 2, 3});
        data.put("set", new LinkedHashSet<>(List.of("a", "b")));
        data.put("char", 'c');
        data.put("day", DayOfWeek.MONDAY);
        final List<Object> pairs = new ArrayList<>();
        pairs.add(new Object[]{"k", 1});
        data.put("pairs", pairs);

        final String snapshot = SnapshotWriter.write(new Dynamic<>(SnakeYamlOps.INSTANCE, data), 10_000);

        assertThat(snapshot).isEqualTo("{\"date\":\"" + new Date(0) + "\",\"bytes\":\"AQID\",\"set\":[\"a\",\"b\"],"
                + "\"char\":\"c\",\"day\":\"MONDAY\",\"pairs\":[[\"k\",1]]}");
    }

    @Test
    @DisplayName("NaN and the infinities are written as texts, so that the snapshot stays JSON")
    void specialNumbers() {
        final JsonObject data = new JsonObject();
        data.addProperty("nan", Double.NaN);
        data.addProperty("inf", Double.POSITIVE_INFINITY);
        data.addProperty("neg", Float.NEGATIVE_INFINITY);

        assertThat(SnapshotWriter.write(new Dynamic<>(GsonOps.INSTANCE, data), 10_000))
                .isEqualTo("{\"nan\":\"NaN\",\"inf\":\"Infinity\",\"neg\":\"-Infinity\"}");
    }

    @Test
    @DisplayName("control characters and line separators are escaped as in JSON")
    void escapes() {
        final JsonObject data = new JsonObject();
        data.addProperty("t", "\b\f\u2028\u2029\u0001");

        assertThat(SnapshotWriter.write(new Dynamic<>(GsonOps.INSTANCE, data), 10_000))
                .isEqualTo("{\"t\":\"\\b\\f\\u2028\\u2029\\u0001\"}");
    }

    @Test
    @DisplayName("a missing node of Jackson is written as null, not as an empty text")
    void missingNode() {
        final com.fasterxml.jackson.databind.node.ArrayNode array =
                com.fasterxml.jackson.databind.node.JsonNodeFactory.instance.arrayNode();
        array.addNull();
        array.add(com.fasterxml.jackson.databind.node.MissingNode.getInstance());
        array.add("");

        assertThat(SnapshotWriter.write(new Dynamic<>(
                de.splatgames.aether.datafixers.codec.json.jackson.JacksonJsonOps.INSTANCE, array), 10_000))
                .isEqualTo("[null,null,\"\"]");
    }

    @Test
    @DisplayName("the empty value of the ops is written as null, not as a text")
    void emptyValues() {
        final Map<String, Object> snake = new LinkedHashMap<>();
        snake.put("n", SnakeYamlOps.INSTANCE.empty());
        snake.put("l", new ArrayList<>(List.of(SnakeYamlOps.INSTANCE.empty())));
        final JsonObject gson = new JsonObject();
        gson.add("n", JsonNull.INSTANCE);

        assertThat(SnapshotWriter.write(new Dynamic<>(SnakeYamlOps.INSTANCE, snake), 10_000))
                .isEqualTo("{\"n\":null,\"l\":[null]}");
        assertThat(SnapshotWriter.write(new Dynamic<>(GsonOps.INSTANCE, gson), 10_000)).isEqualTo("{\"n\":null}");
    }

    @Test
    @DisplayName("a set that contains itself ends at the limit")
    void setContainsItself() {
        final LinkedHashSet<Object> set = new LinkedHashSet<>();
        final List<Object> list = new ArrayList<>();
        list.add(set);
        set.add(list);

        assertThat(SnapshotWriter.write(new Dynamic<>(SnakeYamlOps.INSTANCE, (Object) set), 1000))
                .endsWith("... (truncated)");
    }
}
