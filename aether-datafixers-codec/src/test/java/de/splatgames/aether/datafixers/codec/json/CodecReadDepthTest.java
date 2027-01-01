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
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import de.splatgames.aether.datafixers.api.codec.Codec;
import de.splatgames.aether.datafixers.api.codec.Codecs;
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
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Checks that the codecs of this library refuse lists and maps nested deeper than they read, with an error result
 * instead of a {@link StackOverflowError}, for a codec of an application that refers to itself.
 *
 * @author Erik Pförtner
 * @since 0.5.3
 */
@DisplayName("Depth of the reads of codecs")
class CodecReadDepthTest {

    private static final String TOO_DEEP = "Codecs read lists and maps nested deeper than 128 levels";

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

    @Test
    @DisplayName("a chain of 63 folders below the root, 128 levels of reads, is read")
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
    @DisplayName("1000 levels of JSON, 500 folders, are refused with an error result on a thread with a stack of 1 MB")
    void thousandLevelsOnOneMegabyte() throws InterruptedException {
        final AtomicReference<Object> jackson = new AtomicReference<>();
        final AtomicReference<Object> gson = new AtomicReference<>();
        final JsonNode jacksonData = jackson(500);
        final JsonElement gsonData = gson(500);
        final Thread thread = new Thread(null, () -> {
            try {
                jackson.set(FOLDER.parse(JacksonJsonOps.INSTANCE, jacksonData).error().orElse("read"));
                gson.set(FOLDER.decode(GsonOps.INSTANCE, gsonData).error().orElse("read"));
            } catch (final Throwable e) {
                jackson.compareAndSet(null, e);
                gson.set(e);
            }
        }, "one-megabyte-stack", 1024 * 1024);

        thread.start();
        thread.join();

        assertThat(jackson.get()).asString().endsWith(TOO_DEEP);
        assertThat(gson.get()).asString().endsWith(TOO_DEEP);
    }

    /**
     * A codec of nested lists that refers to itself through {@code either}, {@code xmap} and an optional field, and
     * decodes to the number of lists inside the outermost one. A wrong fallback to the right codec decodes to 0.
     */
    private static Codec<Integer> eitherShape(final boolean heavy) {
        final AtomicReference<Codec<Integer>> self = new AtomicReference<>();
        final Codec<Integer> lazy = new Codec<>() {
            @NotNull
            @Override
            public <T> DataResult<T> encode(@NotNull final Integer input, @NotNull final DynamicOps<T> ops,
                                            @NotNull final T prefix) {
                return DataResult.success(prefix);
            }

            @NotNull
            @Override
            public <T> DataResult<Pair<Integer, T>> decode(@NotNull final DynamicOps<T> ops, @NotNull final T input) {
                return self.get().decode(ops, input);
            }
        };
        final Codec<Integer> list = heavy
                ? Codecs.list(lazy.withErrorContext("element")).withErrorContext("list").flatXmap(
                        l -> DataResult.success(l.isEmpty() ? 0 : l.get(0) + 1), i -> DataResult.success(List.of()))
                : Codecs.list(lazy).xmap(l -> l.isEmpty() ? 0 : l.get(0) + 1, i -> List.of());
        final Codec<Integer> field = lazy.optionalFieldOf("c").codec()
                .xmap(o -> o.map(i -> i + 1).orElse(0), i -> Optional.empty());
        final Codec<Integer> either = Codecs.either(list, field).xmap(e -> e.fold(x -> x, x -> x), Either::left);
        self.set(heavy ? either.orElse(Codecs.INT).withErrorContext("value") : either);
        return lazy;
    }

    /**
     * Returns {@code levels} lists of Jackson, each the only element of the one above.
     */
    @NotNull
    private static JsonNode jacksonLists(final int levels) {
        JsonNode node = JsonNodeFactory.instance.arrayNode();
        for (int i = 1; i < levels; i++) {
            node = JsonNodeFactory.instance.arrayNode().add(node);
        }
        return node;
    }

    /**
     * Runs an action on a new thread with the given stack size and returns what it returned or threw.
     */
    private static Object onThread(final long stackSize, final java.util.function.Supplier<Object> action)
            throws InterruptedException {
        final AtomicReference<Object> outcome = new AtomicReference<>();
        final Thread thread = new Thread(null, () -> {
            try {
                outcome.set(action.get());
            } catch (final Throwable e) {
                outcome.set(e);
            }
        }, "read-depth", stackSize);
        thread.start();
        thread.join();
        return outcome.get();
    }

    @Test
    @DisplayName("a codec that refers to itself through either reads 128 lists on a stack of 1 MB to the right value")
    void eitherShapeAtTheLimit() throws InterruptedException {
        final JsonNode data = jacksonLists(128);

        for (final boolean heavy : new boolean[]{false, true}) {
            final Codec<Integer> codec = eitherShape(heavy);
            assertThat(onThread(1024 * 1024, () -> codec.parse(JacksonJsonOps.INSTANCE, data)))
                    .as("heavy: %s", heavy).isEqualTo(DataResult.success(127));
        }
    }

    @Test
    @DisplayName("one list more is the error of the depth, and the right codec of either does not decode it to 0")
    void eitherShapeAboveTheLimit() throws InterruptedException {
        final JsonNode data = jacksonLists(129);

        for (final boolean heavy : new boolean[]{false, true}) {
            final Codec<Integer> codec = eitherShape(heavy);
            final Object outcome = onThread(1024 * 1024, () -> codec.parse(JacksonJsonOps.INSTANCE, data));
            assertThat(outcome).as("heavy: %s", heavy).isInstanceOfSatisfying(DataResult.class,
                    result -> assertThat(result.error()).hasValueSatisfying(message ->
                            assertThat((String) message).endsWith(TOO_DEEP)));
        }
    }

    @Test
    @DisplayName("on a stack that ends within the depth, either returns the error and no value of its right codec")
    void eitherShapeOnASmallStack() throws InterruptedException {
        final JsonNode data = jacksonLists(128);
        final Codec<Integer> codec = eitherShape(false);

        final Object outcome = onThread(64 * 1024, () -> codec.parse(JacksonJsonOps.INSTANCE, data));

        assertThat(outcome).isInstanceOfSatisfying(DataResult.class, result -> assertThat(result.error())
                .hasValueSatisfying(message -> assertThat((String) message)
                        .endsWith("Codecs read lists and maps nested deeper than the stack of the thread can hold")));
        assertThat(codec.parse(JacksonJsonOps.INSTANCE, jacksonLists(3)).result()).as("the next read").hasValue(2);
    }

    /**
     * Calls an action below {@code frames} frames of this method, so that the stack ends at another point of the read.
     */
    private static Object padded(final int frames, final java.util.function.Supplier<Object> action) {
        return frames == 0 ? action.get() : padded(frames - 1, action);
    }

    @Test
    @DisplayName("after the stack ended at many points of a read, the thread has no depth and no scope left, and the "
            + "next reads count")
    void stateAfterOverflow() throws InterruptedException {
        List<Object> deep = new ArrayList<>(); // SnakeYAML data, so that each read opens a scope
        for (int i = 1; i < 128; i++) {
            final List<Object> outer = new ArrayList<>();
            outer.add(deep);
            deep = outer;
        }
        final Object data = deep;
        final StringBuilder text = new StringBuilder("a0: &a0 [1,1]\n");
        for (int i = 1; i <= 24; i++) {
            text.append('a').append(i).append(": &a").append(i).append(" [*a").append(i - 1).append(",*a")
                    .append(i - 1).append("]\n");
        }
        final Object aliases = ((java.util.Map<?, ?>) new Yaml().load(text.toString())).get("a24");
        final Codec<Integer> codec = eitherShape(false);

        final Object outcome = onThread(160 * 1024, () -> {
            final List<String> left = new ArrayList<>();
            int refused = 0;
            for (int frames = 0; frames < 600; frames += 3) {
                final Object result;
                try {
                    result = padded(frames, () -> codec.parse(SnakeYamlOps.INSTANCE, data));
                } catch (final StackOverflowError e) {
                    continue; // The padding of this test ended the stack, outside of the read
                }
                if (((DataResult<?>) result).isError()) {
                    refused++;
                }
                if (!ReadDepth.idle()) {
                    left.add(frames + ": scope " + SharedReads.active() + ", refusal " + ReadDepth.refusal());
                }
            }
            return List.of(left, refused, codec.parse(SnakeYamlOps.INSTANCE, List.of(List.of(List.of()))),
                    Codecs.list(Codecs.list(Codecs.list(Codecs.INT))).parse(SnakeYamlOps.INSTANCE, aliases).error()
                            .orElse("read"),
                    ReadDepth.idle());
        });

        assertThat(outcome).isInstanceOf(List.class);
        final List<?> results = (List<?>) outcome;
        assertThat(results.get(0)).as("state left after a read").isEqualTo(List.of());
        assertThat((Integer) results.get(1)).as("reads that the stack ended").isPositive();
        assertThat(results.get(2)).as("the next honest read").isEqualTo(DataResult.success(2));
        assertThat(results.get(3)).as("the next read of aliases").isEqualTo(
                "Lists, maps or sets that occur more than once would make more than 10000000 values again");
        assertThat(results.get(4)).as("the state after the reads").isEqualTo(true);
    }

    @Test
    @DisplayName("orElse and optional return the depth error instead of their alternative")
    void alternativesKeepTheRefusal() {
        final Codec<List<Integer>> deep = Codecs.list(eitherShape(false));
        final JsonNode tooDeep = jacksonLists(ReadDepth.MAX_DEPTH + 2);

        final DataResult<List<Integer>> orElse = deep.orElse(Codec.unit(List.of(-1)))
                .parse(JacksonJsonOps.INSTANCE, tooDeep);
        final DataResult<Optional<List<Integer>>> optional = Codecs.optional(deep)
                .parse(JacksonJsonOps.INSTANCE, tooDeep);
        final DataResult<Either<List<Integer>, List<Integer>>> either = Codecs.either(deep, Codec.unit(List.of(-1)))
                .decode(JacksonJsonOps.INSTANCE, tooDeep).map(Pair::first);

        assertThat(orElse.result()).isEmpty();
        assertThat(orElse.error().orElseThrow()).endsWith(TOO_DEEP);
        assertThat(optional.result()).isEmpty();
        assertThat(optional.error().orElseThrow()).endsWith(TOO_DEEP);
        assertThat(either.result()).isEmpty();
        assertThat(either.error().orElseThrow()).endsWith(TOO_DEEP);
        assertThat(deep.orElse(Codec.unit(List.of(-1))).parse(JacksonJsonOps.INSTANCE, jacksonLists(3)).result())
                .contains(List.of(1));
        assertThat(ReadDepth.idle()).isTrue();
    }

    @Test
    @DisplayName("after a refusal, the later fields of a record are not read")
    void laterFieldsNotRead() {
        final java.util.concurrent.atomic.AtomicInteger reads = new java.util.concurrent.atomic.AtomicInteger();
        final Codec<Integer> counted = Codecs.INT.xmap(i -> {
            reads.incrementAndGet();
            return i;
        }, i -> i);
        final Codec<Pair<List<Integer>, List<Integer>>> record = RecordCodecBuilder.create(instance -> instance.group(
                Codecs.list(eitherShape(false)).fieldOf("deep").forGetter(Pair::first),
                Codecs.list(counted).fieldOf("later").forGetter(Pair::second)
        ).apply(instance, Pair::of));
        final ObjectNode data = JsonNodeFactory.instance.objectNode();
        data.set("deep", jacksonLists(ReadDepth.MAX_DEPTH + 5));
        data.set("later", JsonNodeFactory.instance.arrayNode().add(1).add(2));

        final DataResult<Pair<List<Integer>, List<Integer>>> parsed = record.parse(JacksonJsonOps.INSTANCE, data);
        final DataResult<Pair<List<Integer>, List<Integer>>> decoded = record.decode(JacksonJsonOps.INSTANCE, data)
                .map(Pair::first);

        assertThat(parsed.error().orElseThrow()).contains(TOO_DEEP);
        assertThat(decoded.error().orElseThrow()).contains(TOO_DEEP);
        assertThat(reads).hasValue(0);
        assertThat(ReadDepth.idle()).isTrue();
    }

    @Test
    @DisplayName("either and orElse return the refusal of SnakeYAML data with aliases instead of their alternative")
    void aliasRefusalNotRecoverable() {
        final StringBuilder yaml = new StringBuilder("a0: &a0 [1, 1]\n");
        for (int i = 1; i <= 24; i++) {
            yaml.append('a').append(i).append(": &a").append(i).append(" [*a").append(i - 1).append(", *a")
                    .append(i - 1).append("]\n");
        }
        final Object aliases = ((java.util.Map<?, ?>) new Yaml().load(yaml.toString())).get("a24");
        final Codec<Integer> lists = Codecs.list(eitherShape(false)).xmap(List::size, i -> List.of());
        final String refusal =
                "Lists, maps or sets that occur more than once would make more than 10000000 values again";

        final DataResult<Either<Integer, Integer>> either = Codecs.either(lists, Codec.unit(-1))
                .parse(SnakeYamlOps.INSTANCE, aliases);
        final DataResult<Integer> orElse = lists.orElse(Codec.unit(-1)).parse(SnakeYamlOps.INSTANCE, aliases);
        final DataResult<Integer> orElseDecoded = lists.orElse(Codec.unit(-1)).decode(SnakeYamlOps.INSTANCE, aliases)
                .map(Pair::first);

        assertThat(either.result()).isEmpty();
        assertThat(either.error().orElseThrow()).isEqualTo(refusal);
        assertThat(orElse.result()).isEmpty();
        assertThat(orElse.error().orElseThrow()).isEqualTo(refusal);
        assertThat(orElseDecoded.result()).isEmpty();
        assertThat(orElseDecoded.error().orElseThrow()).isEqualTo(refusal);
        assertThat(ReadDepth.idle()).isTrue();
    }

    @Test
    @DisplayName("on a thread whose stack ends before the depth, the read returns an error result")
    void smallStackRefused() throws InterruptedException {
        final AtomicReference<Object> outcome = new AtomicReference<>();
        final JsonElement data = gson(63);
        final Thread thread = new Thread(null, () -> {
            try {
                outcome.set(FOLDER.parse(GsonOps.INSTANCE, data).error().orElse("read"));
            } catch (final Throwable e) {
                outcome.set(e);
            }
        }, "small-stack", 64 * 1024);

        thread.start();
        thread.join();

        assertThat(outcome.get()).asString()
                .endsWith("Codecs read lists and maps nested deeper than the stack of the thread can hold");
    }

    private static final String NO_STACK =
            "Codecs read lists and maps nested deeper than the stack of the thread can hold";

    private static final String ALIASES_REFUSED =
            "Lists, maps or sets that occur more than once would make more than 10000000 values again";

    /**
     * Returns SnakeYAML data whose aliases stand for more values than the codecs read.
     */
    @NotNull
    private static Object aliasData() {
        final StringBuilder yaml = new StringBuilder("a0: &a0 [1, 1]\n");
        for (int i = 1; i <= 24; i++) {
            yaml.append('a').append(i).append(": &a").append(i).append(" [*a").append(i - 1).append(", *a")
                    .append(i - 1).append("]\n");
        }
        return ((java.util.Map<?, ?>) new Yaml().load(yaml.toString())).get("a24");
    }

    /**
     * Returns "read" for a result that is no error, else the limit whose message ends the error, else the error.
     */
    @NotNull
    private static String outcome(@NotNull final DataResult<?> result) {
        final String error = result.error().orElse("read");
        for (final String limit : List.of(TOO_DEEP, NO_STACK, ALIASES_REFUSED)) {
            if (error.endsWith(limit)) {
                return limit;
            }
        }
        return error;
    }

    /**
     * Reads an honest document, a document beyond the depth, the honest one again, a document within the depth and
     * SnakeYAML data with aliases, and returns "read" or the error of each.
     */
    @NotNull
    private static List<String> readsAfterwards() {
        final JsonElement honest = com.google.gson.JsonParser.parseString("[[1,2],[3]]");
        final Codec<List<List<Integer>>> lists = Codecs.list(Codecs.list(Codecs.INT));
        final Codec<Integer> nested = eitherShape(false);
        return List.of(
                outcome(lists.parse(GsonOps.INSTANCE, honest)),
                outcome(nested.parse(JacksonJsonOps.INSTANCE, jacksonLists(200))),
                outcome(lists.parse(GsonOps.INSTANCE, honest)),
                outcome(nested.parse(JacksonJsonOps.INSTANCE, jacksonLists(100))),
                outcome(Codecs.list(Codecs.list(Codecs.list(Codecs.INT))).parse(SnakeYamlOps.INSTANCE, aliasData())));
    }

    private static final List<String> READS_AFTERWARDS = List.of("read", TOO_DEEP, "read", "read", ALIASES_REFUSED);

    @Test
    @DisplayName("a read whose outermost cleanup could not run leaves no depth, refusal or scope that reaches the next "
            + "read")
    void outermostCleanupThatCouldNotRun() throws InterruptedException {
        final Object outcome = onThread(1024 * 1024, () -> {
            // What a StackOverflowError leaves when the cleanup of the outermost scope overflows as well: the codec
            // marked its scope as ended, but no cleanup ran, and a depth, a refusal and a counted scope are left
            final ReadDepth.Scope outermost = ReadDepth.hold();
            ReadDepth.enter();
            ReadDepth.enter();
            ReadDepth.refuse(TOO_DEEP);
            SharedReads.enter(SnakeYamlOps.INSTANCE, List.of(1));
            outermost.ended = true;
            final boolean idleBefore = ReadDepth.idle();
            final List<String> reads = readsAfterwards();
            return List.of(idleBefore, reads, ReadDepth.idle());
        });

        assertThat(outcome).isEqualTo(List.of(false, READS_AFTERWARDS, true));
    }

    @Test
    @DisplayName("a scope that is open and not ended keeps its refusal for the reads inside it")
    void openScopeKeepsTheRefusal() {
        final ReadDepth.Scope outermost = ReadDepth.hold();
        try {
            ReadDepth.refuse(TOO_DEEP);
            final String inner = outcome(Codecs.list(Codecs.INT).parse(GsonOps.INSTANCE,
                    com.google.gson.JsonParser.parseString("[1]")));
            assertThat(inner).isEqualTo(TOO_DEEP);
        } finally {
            outermost.ended = true;
            ReadDepth.release(outermost);
        }
        assertThat(ReadDepth.idle()).isTrue();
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
     * Reads an honest document below each number of frames of padding from shortly before the end of the stack of
     * this thread up to the point where the padding alone overflows, and after each read checks the reads that
     * follow. Stops when {@code needed} overflows escaped the read, when the padding alone overflowed
     * {@link #PAST_THE_END} times in a row, or at four times the end of the stack and 10000 frames, whatever the
     * compiler makes of the frames meanwhile.
     */
    @NotNull
    private static Scan scanPaddedStack(final int needed) {
        final JsonElement honest = com.google.gson.JsonParser.parseString("[[1,2],[3]]");
        final Codec<List<List<Integer>>> lists = Codecs.list(Codecs.list(Codecs.INT));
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
                    final DataResult<List<List<Integer>>> result = lists.parse(GsonOps.INSTANCE, honest);
                    stage[0] = 2;
                    return outcome(result);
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
            if (!reads.equals(READS_AFTERWARDS)) {
                wrong.add(frames + " frames: " + reads);
            }
        }
        return new Scan(wrong, escaped, end, frames - 1);
    }

    /**
     * Returns the smallest number of frames of {@link #padded(int, java.util.function.Supplier)} that the stack of
     * this thread does not hold at this moment.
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
     * Tells whether the stack of the thread holds the given number of frames of {@link #padded(int,
     * java.util.function.Supplier)}.
     */
    private static boolean stackHolds(final int frames) {
        try {
            padded(frames, () -> null);
            return true;
        } catch (final StackOverflowError e) {
            return false;
        }
    }
}
