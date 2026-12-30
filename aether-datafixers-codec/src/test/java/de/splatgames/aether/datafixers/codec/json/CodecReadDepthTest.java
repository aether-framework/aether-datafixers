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

package de.splatgames.aether.datafixers.codec.json;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import de.splatgames.aether.datafixers.api.codec.Codec;
import de.splatgames.aether.datafixers.api.codec.Codecs;
import de.splatgames.aether.datafixers.api.codec.Decoder;
import de.splatgames.aether.datafixers.api.codec.Encoder;
import de.splatgames.aether.datafixers.api.codec.RecordCodecBuilder;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.api.internal.ReadDepth;
import de.splatgames.aether.datafixers.api.internal.SharedReads;
import de.splatgames.aether.datafixers.api.result.DataResult;
import de.splatgames.aether.datafixers.api.util.Either;
import de.splatgames.aether.datafixers.api.util.Pair;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.codec.json.jackson.JacksonJsonOps;
import de.splatgames.aether.datafixers.codec.yaml.snakeyaml.SnakeYamlOps;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Checks that the codecs of this library refuse lists and maps nested deeper than they read, with an error result
 * instead of a {@link StackOverflowError}, for a codec of an application that refers to itself; that no alternative
 * reads past the refusal; and that the state of the thread is empty after the stack ran out.
 *
 * @author Erik Pförtner
 * @since 0.5.3
 */
@DisplayName("Depth of the reads of codecs")
class CodecReadDepthTest {

    private static final String TOO_DEEP = "Codecs read lists and maps nested deeper than 128 levels";

    private static final String NO_STACK =
            "Codecs read lists and maps nested deeper than the stack of the thread can hold";

    private record Folder(@NotNull String name, @NotNull List<Folder> children) {
    }

    /**
     * Refers to {@link Holder#CODEC}, as an application writes a codec of a tree.
     */
    private static final Codec<Folder> FOLDER = new Codec<>() {
        @NotNull
        @Override
        public <T> DataResult<T> encode(@NotNull final Folder input, @NotNull final DynamicOps<T> ops,
                                        @NotNull final T prefix) {
            return Holder.CODEC.encode(input, ops, prefix);
        }

        @NotNull
        @Override
        public <T> DataResult<Pair<Folder, T>> decode(@NotNull final DynamicOps<T> ops, @NotNull final T input) {
            return Holder.CODEC.decode(ops, input);
        }
    };

    /**
     * Holds the record codec, which refers to {@link #FOLDER}.
     */
    private static final class Holder {
        static final Codec<Folder> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codecs.STRING.fieldOf("name").forGetter(Folder::name),
                Codecs.list(FOLDER).fieldOf("children").forGetter(Folder::children)
        ).apply(instance, Folder::new));
    }

    /**
     * Returns a chain of folders of Gson, each the only child of the one above; each folder is two levels of reads.
     */
    @NotNull
    private static JsonElement gson(final int folders) {
        JsonObject node = new JsonObject();
        node.addProperty("name", "leaf");
        node.add("children", new JsonArray());
        for (int i = 0; i < folders; i++) {
            final JsonObject up = new JsonObject();
            up.addProperty("name", "n");
            final JsonArray children = new JsonArray();
            children.add(node);
            up.add("children", children);
            node = up;
        }
        return node;
    }

    /**
     * Returns the same chain as {@link #gson(int)} in Jackson.
     */
    @NotNull
    private static JsonNode jackson(final int folders) {
        final JsonNodeFactory factory = JsonNodeFactory.instance;
        ObjectNode node = factory.objectNode();
        node.put("name", "leaf");
        node.set("children", factory.arrayNode());
        for (int i = 0; i < folders; i++) {
            final ObjectNode up = factory.objectNode();
            up.put("name", "n");
            up.set("children", factory.arrayNode().add(node));
            node = up;
        }
        return node;
    }

    /**
     * Refers to {@link #NESTED}, as an application writes a codec that refers to itself.
     */
    private static final Codec<Integer> LAZY = Codec.of(new Encoder<>() {
        @NotNull
        @Override
        public <T> DataResult<T> encode(@NotNull final Integer input, @NotNull final DynamicOps<T> ops,
                                        @NotNull final T prefix) {
            return DataResult.success(prefix);
        }
    }, new Decoder<>() {
        @NotNull
        @Override
        public <T> DataResult<Pair<Integer, T>> decode(@NotNull final DynamicOps<T> ops, @NotNull final T input) {
            return Nested.CODEC.decode(ops, input);
        }
    });

    /**
     * Holds the codec of the review of 0.5.3: the depth of nested lists, or of nested fields {@code c} as the
     * alternative. A list of lists of 0.5.3 before this fix fell back to the alternative when the stack ran out and
     * read the wrong value 0.
     */
    private static final class Nested {
        static final Codec<Integer> CODEC = Codecs.either(
                Codecs.list(LAZY).xmap(l -> l.isEmpty() ? 0 : l.get(0) + 1, i -> List.of()),
                LAZY.optionalFieldOf("c").codec().xmap(o -> o.map(i -> i + 1).orElse(0), i -> Optional.empty())
        ).xmap(e -> e.fold(x -> x, x -> x), Either::left);
    }

    /**
     * The codec of {@link Nested}.
     */
    private static final Codec<Integer> NESTED = LAZY;

    /**
     * Returns {@code levels} lists of Gson, each the only element of the one above.
     */
    @NotNull
    private static JsonElement gsonLists(final int levels) {
        JsonArray list = new JsonArray();
        for (int i = 1; i < levels; i++) {
            final JsonArray up = new JsonArray();
            up.add(list);
            list = up;
        }
        return list;
    }

    /**
     * Returns the same lists as {@link #gsonLists(int)} in Jackson.
     */
    @NotNull
    private static JsonNode jacksonLists(final int levels) {
        ArrayNode list = JsonNodeFactory.instance.arrayNode();
        for (int i = 1; i < levels; i++) {
            list = JsonNodeFactory.instance.arrayNode().add(list);
        }
        return list;
    }

    /**
     * Returns the same chain as {@link #gson(int)} as SnakeYAML loads it, with {@link SnakeYamlOps#wrap(Object)}.
     */
    @NotNull
    private static Object yaml(final int folders) {
        Map<String, Object> node = new LinkedHashMap<>();
        node.put("name", "leaf");
        node.put("children", new ArrayList<>());
        for (int i = 0; i < folders; i++) {
            final Map<String, Object> up = new LinkedHashMap<>();
            up.put("name", "n");
            up.put("children", new ArrayList<>(List.of(node)));
            node = up;
        }
        return SnakeYamlOps.wrap(node);
    }

    /**
     * Runs a task on a new thread with a stack of the given size and returns its outcome: its result, or what it
     * threw.
     */
    private static Object onThread(final long stackSize, @NotNull final Callable<Object> task)
            throws InterruptedException {
        final AtomicReference<Object> outcome = new AtomicReference<>();
        final Thread thread = new Thread(null, () -> {
            try {
                outcome.set(task.call());
            } catch (final Throwable e) {
                outcome.set(e);
            }
        }, "read-depth", stackSize);
        thread.start();
        thread.join();
        return outcome.get();
    }

    @Test
    @DisplayName("a chain of 63 folders, 128 levels of reads, is read")
    void withinDepthRead() {
        assertThat(FOLDER.parse(GsonOps.INSTANCE, gson(63)).isSuccess()).isTrue();
        assertThat(FOLDER.decode(JacksonJsonOps.INSTANCE, jackson(63)).isSuccess()).isTrue();
    }

    @Test
    @DisplayName("a chain of 1000 folders, and one of 64, is refused with an error result by parse and by decode")
    void deeperRefused() {
        assertThat(FOLDER.parse(GsonOps.INSTANCE, gson(1_000)).error().orElseThrow()).endsWith(TOO_DEEP);
        assertThat(FOLDER.decode(JacksonJsonOps.INSTANCE, jackson(1_000)).error().orElseThrow()).endsWith(TOO_DEEP);
        assertThat(FOLDER.parse(GsonOps.INSTANCE, gson(64)).error().orElseThrow()).endsWith(TOO_DEEP);
    }

    @Test
    @DisplayName("on a thread with a stack of 1 MB, either reads 128 levels of lists with the right value")
    void eitherShapeAtTheLimit() throws InterruptedException {
        final Object outcome = onThread(1024 * 1024, () -> List.of(
                NESTED.parse(GsonOps.INSTANCE, gsonLists(ReadDepth.MAX_DEPTH)),
                NESTED.parse(JacksonJsonOps.INSTANCE, jacksonLists(ReadDepth.MAX_DEPTH))));

        assertThat(ReadDepth.MAX_DEPTH).isEqualTo(128);
        assertThat(outcome).isInstanceOf(List.class);
        for (final Object result : (List<?>) outcome) {
            assertThat(((DataResult<?>) result).result().orElse(null)).isEqualTo(127);
        }
    }

    @Test
    @DisplayName("either returns the depth error for 129 and for 1000 levels, never the value of its alternative")
    void eitherShapeAboveTheLimit() throws InterruptedException {
        final Object outcome = onThread(1024 * 1024, () -> List.of(
                NESTED.parse(GsonOps.INSTANCE, gsonLists(ReadDepth.MAX_DEPTH + 1)),
                NESTED.parse(JacksonJsonOps.INSTANCE, jacksonLists(ReadDepth.MAX_DEPTH + 1)),
                NESTED.parse(GsonOps.INSTANCE, gsonLists(1_000)),
                NESTED.parse(JacksonJsonOps.INSTANCE, jacksonLists(1_000))));

        assertThat(outcome).isInstanceOf(List.class);
        for (final Object result : (List<?>) outcome) {
            assertThat(((DataResult<?>) result).result()).isEmpty();
            assertThat(((DataResult<?>) result).error().orElseThrow()).isEqualTo(TOO_DEEP);
        }
    }

    @Test
    @DisplayName("orElse and optional return the depth error instead of their alternative")
    void alternativesKeepTheRefusal() {
        final Codec<List<Integer>> deep = Codecs.list(NESTED);
        final JsonElement tooDeep = gsonLists(ReadDepth.MAX_DEPTH + 2);

        final DataResult<List<Integer>> orElse = deep.orElse(Codec.unit(List.of(-1))).parse(GsonOps.INSTANCE, tooDeep);
        final DataResult<Optional<List<Integer>>> optional = Codecs.optional(deep).parse(GsonOps.INSTANCE, tooDeep);

        assertThat(orElse.error().orElseThrow()).endsWith(TOO_DEEP);
        assertThat(optional.error().orElseThrow()).endsWith(TOO_DEEP);
        assertThat(deep.orElse(Codec.unit(List.of(-1))).parse(GsonOps.INSTANCE, gsonLists(3)).result())
                .contains(List.of(1));
        assertThat(ReadDepth.idle()).isTrue();
    }

    @Test
    @DisplayName("on a thread whose stack ends before the depth, the read returns an error result")
    void smallStackRefused() throws InterruptedException {
        final JsonElement data = gson(60);

        final Object outcome = onThread(64 * 1024, () -> FOLDER.parse(GsonOps.INSTANCE, data).error().orElse("read"));

        assertThat(outcome).asString().endsWith(NO_STACK);
    }

    @Test
    @DisplayName("on a stack that ends within the depth, either returns the error and no value of its right codec")
    void eitherShapeOnASmallStack() throws InterruptedException {
        final Object outcome = onThread(64 * 1024, () -> List.of(
                NESTED.parse(JacksonJsonOps.INSTANCE, jacksonLists(ReadDepth.MAX_DEPTH)),
                NESTED.parse(JacksonJsonOps.INSTANCE, jacksonLists(3))));

        assertThat(outcome).isInstanceOf(List.class);
        final List<?> results = (List<?>) outcome;
        assertThat(((DataResult<?>) results.get(0)).result()).isEmpty();
        assertThat(((DataResult<?>) results.get(0)).error().orElseThrow()).isEqualTo(NO_STACK);
        assertThat(((DataResult<?>) results.get(1)).result().orElse(null)).as("the next read").isEqualTo(2);
    }

    /**
     * Calls an action below {@code frames} frames of this method, so that the stack ends at another point of the read.
     */
    private static Object padded(final int frames, @NotNull final Callable<Object> action) throws Exception {
        return frames == 0 ? action.call() : padded(frames - 1, action);
    }

    @Test
    @DisplayName("after the stack ended at many points of a read, the thread has no depth and no scope left, and the "
            + "next reads count")
    void stateAfterOverflow() throws InterruptedException {
        List<Object> lists = new ArrayList<>(); // SnakeYAML data, so that each read opens a scope
        for (int i = 1; i < ReadDepth.MAX_DEPTH; i++) {
            final List<Object> outer = new ArrayList<>();
            outer.add(lists);
            lists = outer;
        }
        final Object deepLists = lists;
        final Object outcome = onThread(160 * 1024, () -> {
            final List<String> left = new ArrayList<>();
            int refused = 0;
            for (int frames = 0; frames < 600; frames += 3) {
                final Object result;
                try {
                    result = padded(frames, () -> NESTED.parse(SnakeYamlOps.INSTANCE, deepLists));
                } catch (final StackOverflowError e) {
                    continue; // The padding of this test ended the stack, outside of the read
                }
                if (((DataResult<?>) result).isError()) {
                    refused++;
                }
                if (!ReadDepth.idle()) {
                    left.add(frames + " frames: state left behind");
                }
            }
            return List.of(left, refused);
        });

        assertThat(outcome).isInstanceOf(List.class);
        assertThat(((List<?>) outcome).get(0)).as("state left after a read").isEqualTo(List.of());
        assertThat((Integer) ((List<?>) outcome).get(1)).as("reads that the stack ended").isPositive();
    }

    @Test
    @DisplayName("either and orElse return the refusal of SnakeYAML data with aliases instead of their alternative")
    void aliasRefusalNotRecoverable() {
        final StringBuilder yaml = new StringBuilder("a0: &a0 [1, 1]\n");
        for (int i = 1; i <= 24; i++) {
            yaml.append('a').append(i).append(": &a").append(i).append(" [*a").append(i - 1).append(", *a")
                    .append(i - 1).append("]\n");
        }
        final Object aliases = ((Map<?, ?>) new Yaml().load(yaml.toString())).get("a24");
        final Codec<Integer> lists = Codecs.list(NESTED).xmap(List::size, i -> List.of());

        final DataResult<Either<Integer, Integer>> either = Codecs.either(lists, Codec.unit(-1))
                .parse(SnakeYamlOps.INSTANCE, aliases);
        final DataResult<Integer> orElse = lists.orElse(Codec.unit(-1)).parse(SnakeYamlOps.INSTANCE, aliases);

        assertThat(either.result()).isEmpty();
        assertThat(either.error().orElseThrow()).startsWith("Lists and maps that occur more than once would make ");
        assertThat(orElse.result()).isEmpty();
        assertThat(orElse.error().orElseThrow()).startsWith("Lists and maps that occur more than once would make ");
        assertThat(ReadDepth.idle()).isTrue();
    }

    @Test
    @DisplayName("after the stack ran out, the state of the thread is empty and the next reads count and read again")
    void stateEmptyAfterOverflow() throws InterruptedException {
        // The stack can run out anywhere, also in a finally block of an inner read; several depths try several places
        final StringBuilder yaml = new StringBuilder("l0: &l0 {name: leaf, children: []}\n");
        for (int i = 1; i <= 23; i++) {
            yaml.append('l').append(i).append(": &l").append(i).append(" {name: n, children: [*l").append(i - 1)
                    .append(", *l").append(i - 1).append("]}\n");
        }
        final Object bomb = ((Map<?, ?>) new Yaml().load(yaml.toString())).get("l23");

        final Object outcome = onThread(96 * 1024, () -> {
            final List<String> wrong = new ArrayList<>();
            int read = 0;
            int overflowed = 0;
            for (int folders = 1; folders <= 63; folders++) {
                final DataResult<Folder> result = FOLDER.parse(SnakeYamlOps.INSTANCE, yaml(folders));
                if (!ReadDepth.idle()) {
                    wrong.add(folders + " folders: state left behind");
                }
                if (result.isSuccess()) {
                    read++;
                } else if (result.error().orElseThrow().endsWith(NO_STACK)) {
                    overflowed++;
                } else {
                    wrong.add(folders + " folders: " + result.error().orElseThrow());
                }
            }
            final DataResult<Folder> honest = FOLDER.parse(SnakeYamlOps.INSTANCE, yaml(2));
            final DataResult<Folder> refused = FOLDER.parse(SnakeYamlOps.INSTANCE, bomb);
            return List.of(wrong, read > 0 && overflowed > 0, honest.isSuccess(), refused.error().orElse("read"),
                    ReadDepth.idle());
        });

        assertThat(outcome).isInstanceOf(List.class);
        final List<?> results = (List<?>) outcome;
        assertThat((List<?>) results.get(0)).isEmpty();
        assertThat(results.get(1)).as("some chains read, some overflowed").isEqualTo(true);
        assertThat(results.get(2)).isEqualTo(true);
        assertThat(results.get(3)).asString().startsWith("Lists and maps that occur more than once would make ");
        assertThat(results.get(4)).isEqualTo(true);
    }

    @Test
    @DisplayName("after the stack ran out in a finally block of an inner read, the outermost read empties the state")
    void stateRestoredAfterLeftBehind() throws InterruptedException {
        // Stands for an inner read whose leave, release and end of scope never ran, as the stack ran out in them
        final Codec<Integer> leftBehind = Codec.of(new Encoder<>() {
            @NotNull
            @Override
            public <T> DataResult<T> encode(@NotNull final Integer input, @NotNull final DynamicOps<T> ops,
                                            @NotNull final T prefix) {
                return DataResult.success(prefix);
            }
        }, new Decoder<>() {
            @NotNull
            @Override
            public <T> DataResult<Pair<Integer, T>> decode(@NotNull final DynamicOps<T> ops, @NotNull final T input) {
                SharedReads.parse(ops);
                ReadDepth.enter();
                SharedReads.parse(ops);
                throw new StackOverflowError();
            }
        });
        final Codec<List<Integer>> codec = Codecs.list(leftBehind).fieldOf("x").codec();

        final Object outcome = onThread(1024 * 1024, () -> {
            final DataResult<List<Integer>> yaml = codec.parse(SnakeYamlOps.INSTANCE,
                    SnakeYamlOps.wrap(Map.of("x", List.of(1))));
            final boolean idleAfterYaml = ReadDepth.idle();
            final DataResult<List<Integer>> gson = codec.parse(GsonOps.INSTANCE,
                    com.google.gson.JsonParser.parseString("{\"x\": [1]}"));
            return List.of(yaml.error().orElse("read"), idleAfterYaml, gson.error().orElse("read"), ReadDepth.idle(),
                    FOLDER.parse(SnakeYamlOps.INSTANCE, yaml(2)).isSuccess());
        });

        assertThat(outcome).isEqualTo(List.of(NO_STACK, true, NO_STACK, true, true));
    }

    @Test
    @DisplayName("after a refusal, the later fields of a record are not read")
    void laterFieldsNotRead() {
        final AtomicInteger reads = new AtomicInteger();
        final Codec<Integer> counted = Codecs.INT.xmap(i -> {
            reads.incrementAndGet();
            return i;
        }, i -> i);
        final Codec<Pair<List<Integer>, List<Integer>>> record = RecordCodecBuilder.create(instance -> instance.group(
                Codecs.list(NESTED).fieldOf("deep").forGetter(Pair::first),
                Codecs.list(counted).fieldOf("later").forGetter(Pair::second)
        ).apply(instance, Pair::of));
        final JsonObject data = new JsonObject();
        data.add("deep", gsonLists(ReadDepth.MAX_DEPTH + 5));
        final JsonArray later = new JsonArray();
        later.add(1);
        later.add(2);
        data.add("later", later);

        final DataResult<Pair<List<Integer>, List<Integer>>> result = record.parse(GsonOps.INSTANCE, data);

        assertThat(result.error().orElseThrow()).contains(TOO_DEEP);
        assertThat(reads).hasValue(0);
        assertThat(ReadDepth.idle()).isTrue();
    }

    @Test
    @DisplayName("a read that could not end does not count against the depth of the next field")
    void depthSetBackByTheOuterRead() {
        // Stands for an inner read that could not end, as an application caught the error of its stack in it
        final Codec<Integer> notEnded = Codec.of(new Encoder<>() {
            @NotNull
            @Override
            public <T> DataResult<T> encode(@NotNull final Integer input, @NotNull final DynamicOps<T> ops,
                                            @NotNull final T prefix) {
                return DataResult.success(prefix);
            }
        }, new Decoder<>() {
            @NotNull
            @Override
            public <T> DataResult<Pair<Integer, T>> decode(@NotNull final DynamicOps<T> ops, @NotNull final T input) {
                ReadDepth.enter();
                ReadDepth.enter();
                return DataResult.success(Pair.of(0, input));
            }
        });
        final Codec<Pair<List<Integer>, Integer>> record = RecordCodecBuilder.create(instance -> instance.group(
                Codecs.list(notEnded).fieldOf("first").forGetter(Pair::first),
                NESTED.fieldOf("second").forGetter(Pair::second)
        ).apply(instance, Pair::of));
        final JsonObject data = new JsonObject();
        final JsonArray first = new JsonArray();
        first.add(1);
        data.add("first", first);
        data.add("second", gsonLists(ReadDepth.MAX_DEPTH - 1)); // With its field, at the limit

        final DataResult<Pair<List<Integer>, Integer>> result = record.parse(GsonOps.INSTANCE, data);

        assertThat(result.result().map(Pair::second)).contains(ReadDepth.MAX_DEPTH - 2);
        assertThat(ReadDepth.idle()).isTrue();
    }

    /**
     * The honest document of the review of 0.5.3: a list of two lists of numbers.
     */
    private static final Codec<List<List<Integer>>> HONEST = Codecs.list(Codecs.list(Codecs.INT));

    /**
     * Reads the honest document, a refused one of 200 levels, the honest one again and one of 100 levels that fits,
     * and returns what each read returned.
     */
    @NotNull
    private static List<String> readsAfterwards() {
        final JsonElement honest = com.google.gson.JsonParser.parseString("[[1,2],[3]]");
        return List.of(
                HONEST.parse(GsonOps.INSTANCE, honest).error().orElse("read"),
                NESTED.parse(GsonOps.INSTANCE, gsonLists(200)).error().orElse("read"),
                HONEST.parse(GsonOps.INSTANCE, honest).error().orElse("read"),
                NESTED.parse(GsonOps.INSTANCE, gsonLists(100)).error().orElse("read"));
    }

    @Test
    @DisplayName("a read whose outermost cleanup could not run leaves no refusal that sticks to the thread")
    void outermostCleanupThatCouldNotRun() throws InterruptedException {
        final Object outcome = onThread(1024 * 1024, () -> {
            // What an escaped StackOverflowError leaves when the leave of the outermost scope overflows as well: the
            // codec marked its scope as ended, but no cleanup ran, and a refusal and a depth are left
            final SharedReads outermost = SharedReads.parse(GsonOps.INSTANCE);
            ReadDepth.enter();
            ReadDepth.refuse(TOO_DEEP);
            outermost.ended = true;
            final boolean idleBefore = ReadDepth.idle();
            final List<String> reads = readsAfterwards();
            return List.of(idleBefore, reads, ReadDepth.idle());
        });

        assertThat(outcome).isEqualTo(List.of(false, List.of("read", TOO_DEEP, "read", "read"), true));
    }

    /**
     * The stack sizes of the threads on which {@link #escapedOverflowsDoNotPoisonTheThread()} scans the padded stack,
     * one fresh thread each, until enough overflows escaped the read. Where the stack ends depends on what the
     * compiler made of the frames at that moment; another thread with another size ends at other points of the read.
     */
    private static final long[] SCAN_STACKS =
            {1024 * 1024, 768 * 1024, 512 * 1024, 1536 * 1024, 384 * 1024, 2048 * 1024};

    /**
     * The overflows that escaped the read after which the scans stop.
     */
    private static final int ENOUGH_ESCAPES = 20;

    /**
     * The frames in a row in which the padding alone overflowed, before the read began, after which a scan has passed
     * the end of the stack.
     */
    private static final int PAST_THE_END = 200;

    /**
     * What one scan of a padded stack found.
     *
     * @param wrong   the wrong reads, each with the frames of padding after which it happened
     * @param escaped the overflows that escaped the read after it began
     * @param end     the frames of padding at which the stack ended when the scan began
     * @param last    the frames of padding of the last step of the scan
     */
    private record Scan(@NotNull List<String> wrong, int escaped, int end, int last) {
    }

    @Test
    @DisplayName("after overflows that escape the outermost read at each point of a padded stack, a refused read "
            + "does not make the thread refuse the next honest read")
    void escapedOverflowsDoNotPoisonTheThread() throws InterruptedException {
        final List<String> wrong = new ArrayList<>();
        final List<String> scans = new ArrayList<>();
        int escaped = 0;
        for (int attempt = 0; attempt < SCAN_STACKS.length && escaped < ENOUGH_ESCAPES; attempt++) {
            final long stack = SCAN_STACKS[attempt];
            final int needed = ENOUGH_ESCAPES - escaped;
            final Object outcome = onThread(stack, () -> scanPaddedStack(needed));
            assertThat(outcome).isInstanceOf(Scan.class);
            final Scan scan = (Scan) outcome;
            wrong.addAll(scan.wrong());
            escaped += scan.escaped();
            scans.add(stack / 1024 + " KB: end " + scan.end() + ", scanned to " + scan.last() + ", "
                    + scan.escaped() + " escaped");
        }

        assertThat(wrong).as("reads after an escaped overflow (%s)", scans).isEqualTo(List.of());
        // The deterministic outermostCleanupThatCouldNotRun covers the same state without the compiler
        Assumptions.assumeTrue(escaped > 0, "No StackOverflowError escaped a read on "
                + System.getProperty("java.vm.name") + " " + System.getProperty("java.vm.version") + ": " + scans);
    }

    /**
     * Reads the honest document below each number of frames of padding from shortly before the end of the stack of
     * this thread up to the point where the padding alone overflows, and after each read checks the reads that
     * follow. Stops when {@code needed} overflows escaped the read, when the padding alone overflowed
     * {@link #PAST_THE_END} times in a row, or at four times the end of the stack and 10000 frames, whatever the
     * compiler makes of the frames meanwhile.
     */
    @NotNull
    private static Scan scanPaddedStack(final int needed) throws Exception {
        final JsonElement honest = com.google.gson.JsonParser.parseString("[[1,2],[3]]");
        final int end = stackEnd();
        final int last = 4 * end + 10_000;
        // 1 once the read began, 2 once it returned; a store in an array calls no method, so cannot overflow
        final int[] stage = new int[1];
        final List<String> wrong = new ArrayList<>();
        int escaped = 0;
        int padding = 0;
        int frames = Math.max(0, end - 3_000);
        for (; frames <= last && escaped < needed && padding < PAST_THE_END; frames++) {
            stage[0] = 0;
            try {
                final Object padded = padded(frames, () -> {
                    stage[0] = 1;
                    final DataResult<List<List<Integer>>> result = HONEST.parse(GsonOps.INSTANCE, honest);
                    stage[0] = 2;
                    return result.error().orElse("read");
                });
                if (!"read".equals(padded) && !NO_STACK.equals(padded)) { // Where the stack ends in the read
                    wrong.add(frames + " frames: the honest read returned " + padded);
                }
                padding = 0;
            } catch (final StackOverflowError e) {
                if (stage[0] == 1) {
                    escaped++;
                }
                padding = stage[0] == 0 ? padding + 1 : 0;
            }
            final List<String> reads = readsAfterwards();
            if (!reads.equals(List.of("read", TOO_DEEP, "read", "read"))) {
                wrong.add(frames + " frames: " + reads);
            }
        }
        return new Scan(wrong, escaped, end, frames - 1);
    }

    /**
     * Returns the smallest number of frames of {@link #padded(int, Callable)} that the stack of this thread does not
     * hold at this moment.
     */
    private static int stackEnd() {
        int end = 1;
        while (stackHolds(end)) {
            end *= 2;
        }
        int low = end / 2;
        while (end - low > 1) {
            final int middle = (low + end) / 2;
            if (stackHolds(middle)) {
                low = middle;
            } else {
                end = middle;
            }
        }
        return end;
    }

    /**
     * Tells whether the stack of the thread holds the given number of frames of {@link #padded(int, Callable)}.
     */
    private static boolean stackHolds(final int frames) {
        try {
            padded(frames, () -> null);
            return true;
        } catch (final StackOverflowError e) {
            return false;
        } catch (final Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
