/*
 * Copyright (c) 2026 Splatgames.de Software and Contributors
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

package de.splatgames.aether.datafixers.examples.docs.howto.ops;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import de.splatgames.aether.datafixers.api.codec.Codec;
import de.splatgames.aether.datafixers.api.codec.Codecs;
import de.splatgames.aether.datafixers.api.result.DataResult;
import de.splatgames.aether.datafixers.api.util.Either;
import de.splatgames.aether.datafixers.api.util.Pair;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/** The tables of the page "Built-in codecs". */
class BuiltInCodecsTest {

    @Test
    void basicCodecsReadOnlyTheirOwnType() {
        assertThat(read(Codecs.STRING, "'dark'").result()).contains("dark");
        assertThat(read(Codecs.BOOL, "true").result()).contains(true);
        assertThat(read(Codecs.INT, "14").result()).contains(14);
        assertThat(read(Codecs.LONG, "3000000000").result()).contains(3_000_000_000L);
        assertThat(read(Codecs.SHORT, "14").result()).contains((short) 14);
        assertThat(read(Codecs.BYTE, "14").result()).contains((byte) 14);
        assertThat(read(Codecs.DOUBLE, "1").result()).contains(1.0);
        assertThat(read(Codecs.FLOAT, "0.1").result()).contains(0.1f);

        assertThat(List.of(Codecs.STRING, Codecs.BOOL, Codecs.INT, Codecs.LONG, Codecs.SHORT,
                Codecs.BYTE, Codecs.DOUBLE, Codecs.FLOAT)).allSatisfy(codec -> {
                    assertThat(read(codec, "null").isError()).isTrue();
                    assertThat(read(codec, "{}").isError()).isTrue();
                });
        assertThat(read(Codecs.STRING, "14").isError()).isTrue();
        assertThat(read(Codecs.INT, "'14'").isError()).isTrue();
        assertThat(read(Codecs.INT, "3.0").result()).contains(3);
        assertThat(List.of(Codecs.INT, Codecs.LONG, Codecs.SHORT, Codecs.BYTE)).allSatisfy(codec -> {
            assertThat(read(codec, "3.9").isError()).isTrue();
            assertThat(read(codec, "99999999999999999999").isError()).isTrue();
        });
        assertThat(read(Codecs.INT, "5000000000").isError()).isTrue();
        assertThat(read(Codecs.BYTE, "300").isError()).isTrue();
        assertThat(read(Codecs.FLOAT, "1e300").result()).contains(Float.POSITIVE_INFINITY);
        assertThat(read(Codecs.BOOL, "'true'").isError()).isTrue();
    }

    @Test
    void rangesIncludeBothEnds() {
        Codec<Integer> size = Codecs.intRange(6, 72);

        assertThat(read(size, "6").result()).contains(6);
        assertThat(read(size, "72").result()).contains(72);
        assertThat(read(size, "73").error()).contains("Value 73 outside of range [6, 72]");
        assertThat(write(size, 73).isError()).isTrue();
        assertThat(read(Codecs.doubleRange(0.5, 2), "2.5").isError()).isTrue();
        assertThat(read(Codecs.floatRange(0.5f, 2), "2.5").isError()).isTrue();
        assertThat(Codecs.doubleRange(0.5, 2).parse(GsonOps.INSTANCE, new JsonPrimitive(Double.NaN)).isError()).isTrue();
        assertThat(Codecs.floatRange(0.5f, 2).parse(GsonOps.INSTANCE, new JsonPrimitive(Float.NaN)).isError()).isTrue();
        assertThat(write(Codecs.doubleRange(0.5, 2), Double.NaN).isError()).isTrue();
        assertThat(read(Codecs.nonEmptyString(), "''").error()).contains("String cannot be empty");
        assertThat(write(Codecs.nonEmptyString(), "").isError()).isTrue();
        assertThat(read(Codecs.nonEmptyString(), "' '").result()).contains(" ");
    }

    @Test
    void lists() {
        Codec<List<Integer>> sizes = Codecs.INT.listOf();

        assertThat(read(sizes, "[1,2]").result()).contains(List.of(1, 2));
        assertThat(read(sizes, "[]").result()).contains(List.of());
        assertThat(read(sizes, "1").isError()).isTrue();
        assertThat(read(sizes, "[1,'a',3,'b']").error())
                .contains("Errors decoding list: Not a number: string, Not a number: string");
        assertThat(read(sizes, "[1,'a',3,'b']").partialResult()).contains(List.of(1, 3));
    }

    @Test
    void optionalReadsNullAsEmptyAndAWrongValueAsAnError() {
        Codec<Optional<Integer>> size = Codecs.INT.optionalOf();

        assertThat(read(size, "14").result()).contains(Optional.of(14));
        assertThat(read(size, "null").result()).contains(Optional.empty());
        assertThat(read(size, "'large'").error()).contains("Not a number: string");
        assertThat(write(size, Optional.empty()).result()).contains(json("null"));
    }

    @Test
    void eitherTriesLeftFirst() {
        Codec<Either<Integer, Double>> size = Codecs.either(Codecs.INT, Codecs.DOUBLE);

        assertThat(read(size, "1").result()).contains(Either.left(1));
        assertThat(read(size, "'a'").isError()).isTrue();
        assertThat(read(Codecs.either(Codecs.STRING, Codecs.INT), "1").result())
                .contains(Either.right(1));
    }

    @Test
    void aPairNeedsTwoCodecsThatWriteFields() {
        Codec<Pair<String, Integer>> pair = Codecs.pair(
                Codecs.STRING.fieldOf("name").codec(), Codecs.INT.fieldOf("age").codec());
        JsonElement stored = json("{'name':'Ada','age':36}");
        assertThat(write(pair, Pair.of("Ada", 36)).result()).contains(stored);
        assertThat(pair.parse(GsonOps.INSTANCE, stored).result()).contains(Pair.of("Ada", 36));
        assertThat(read(pair, "{'name':'Ada'}").isError()).isTrue();
        assertThat(write(Codecs.pair(Codecs.STRING, Codecs.INT), Pair.of("Ada", 36)).isError()).isTrue();
    }

    @Test
    void unitReadsAnythingAndWritesNothing() {
        assertThat(read(Codec.unit("fixed"), "7").result()).contains("fixed");
        assertThat(write(Codec.unit("fixed"), "fixed").result()).contains(json("null"));
    }

    @Test
    void fields() {
        Codec<Integer> required = Codecs.INT.fieldOf("size").codec();
        Codec<Optional<Integer>> optional = Codecs.INT.optionalFieldOf("size").codec();
        Codec<Integer> withDefault = Codecs.INT.optionalFieldOf("size", 12).codec();

        assertThat(read(required, "{}").error()).contains("Missing field: size");
        assertThat(read(optional, "{}").result()).contains(Optional.empty());
        assertThat(read(withDefault, "{}").result()).contains(12);
        assertThat(List.of(required, optional, withDefault)).allSatisfy(codec -> {
            assertThat(read(codec, "{'size':null}").isError()).isTrue();
            assertThat(read(codec, "{'size':'large'}").isError()).isTrue();
        });
        assertThat(write(required, 12).result()).contains(json("{'size':12}"));
        assertThat(write(optional, Optional.empty()).result()).contains(json("{}"));
        assertThat(write(withDefault, 12).result()).contains(json("{}"));
        assertThat(write(withDefault, 14).result()).contains(json("{'size':14}"));
        assertThat(List.of(required, optional, withDefault)).allSatisfy(codec -> {
            Map<String, String> kinds = Map.of("7", "a number", "null", "null", "'large'", "a string", "[1]", "a list");
            for (Map.Entry<String, String> noObject : kinds.entrySet()) {
                assertThat(read(codec, noObject.getKey()).error())
                        .contains("Expected an object, but found: " + noObject.getValue());
            }
        });
    }

    @Test
    void anOptionalFieldThatAcceptsNull() {
        Codec<Optional<Integer>> size =
                Codecs.INT.optionalOf().optionalFieldOf("size", Optional.empty()).codec();

        assertThat(read(size, "{}").result()).contains(Optional.empty());
        assertThat(read(size, "{'size':null}").result()).contains(Optional.empty());
        assertThat(read(size, "{'size':'large'}").error()).contains("Not a number: string");
        assertThat(read(size, "{'size':14}").result()).contains(Optional.of(14));
        assertThat(write(size, Optional.empty()).result()).contains(json("{}"));
    }

    @Test
    void changingACodec() {
        Codec<Integer> text = Codecs.STRING.comapFlatMap(
                value -> value.matches("[0-9]{1,3}")
                        ? DataResult.success(Integer.parseInt(value))
                        : DataResult.error("Not a size: " + value),
                String::valueOf);
        Codec<Integer> both = Codecs.INT.orElse(text);

        assertThat(read(both, "14").result()).contains(14);
        assertThat(read(both, "'14'").result()).contains(14);
        assertThat(read(both, "'large'").error()).contains("Not a size: large");
        assertThat(write(both, 14).result()).contains(json("14"));
        assertThat(read(text.withErrorContext("fontSize"), "'large'").error())
                .contains("fontSize: Not a size: large");
    }

    @Test
    void theConversionsRejectWhereTheyReturnAResult() {
        Codec<Integer> writeRejects = Codecs.INT.flatComapMap(
                value -> value, value -> value > 9 ? DataResult.error("large") : DataResult.success(value));
        Codec<Integer> bothReject = Codecs.INT.flatXmap(
                value -> value > 9 ? DataResult.error("large") : DataResult.success(value),
                value -> value > 9 ? DataResult.error("large") : DataResult.success(value));

        assertThat(read(writeRejects, "10").result()).contains(10);
        assertThat(write(writeRejects, 10).error()).contains("large");
        assertThat(read(bothReject, "10").error()).contains("large");
        assertThat(write(bothReject, 10).error()).contains("large");
    }

    private static <A> DataResult<A> read(Codec<A> codec, String json) {
        return codec.parse(GsonOps.INSTANCE, json(json));
    }

    private static <A> DataResult<JsonElement> write(Codec<A> codec, A value) {
        return codec.encodeStart(GsonOps.INSTANCE, value);
    }

    private static JsonElement json(String text) {
        return JsonParser.parseString(text);
    }
}
