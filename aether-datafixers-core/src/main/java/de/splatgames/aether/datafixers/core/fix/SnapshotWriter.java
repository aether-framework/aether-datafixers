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

import com.google.common.base.Preconditions;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.api.util.Pair;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collection;
import java.util.Deque;
import java.util.Iterator;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * Writes data as compact JSON text for the snapshots of a migration report.
 *
 * <p>The writer reads the data only through {@link DynamicOps}, so the text has the form of JSON whatever format the
 * data comes from. It writes while it walks the tree and stops as soon as the text is longer than its limit, so that
 * a snapshot of large data costs no more than the part that is kept, also when the same list, map or text occurs in
 * many places. It keeps its own list of the open lists and maps instead of the Java stack, so that it needs the same
 * small amount of stack for every depth. Lists and maps deeper than {@link #MAX_DEPTH} levels are written as
 * {@code ...}.</p>
 *
 * @author Erik Pförtner
 * @see DataFixerImpl
 * @since 0.5.1
 */
final class SnapshotWriter {

    /**
     * The length of a snapshot when no limit is set: 1,048,576 characters.
     */
    static final int LENGTH_WITHOUT_LIMIT = 1 << 20;

    /**
     * The deepest nesting of lists and maps that a snapshot writes out, the same as the {@code MAX_DEPTH} of the format
     * adapters.
     */
    static final int MAX_DEPTH = 65_536;

    /**
     * The class of the missing node of Jackson, which the core does not depend on.
     */
    private static final String MISSING_NODE = "com.fasterxml.jackson.databind.node.MissingNode";

    /**
     * The text that ends a snapshot that was cut.
     */
    static final String TRUNCATED = "... (truncated)";

    /**
     * The operations of the data.
     */
    private final DynamicOps<Object> ops;

    /**
     * The length after which writing stops.
     */
    private final int limit;

    /**
     * The text so far.
     */
    private final StringBuilder out = new StringBuilder();

    /**
     * The open lists and maps, the innermost one first.
     */
    private final Deque<Level> open = new ArrayDeque<>();

    /**
     * Creates a writer.
     */
    private SnapshotWriter(@NotNull final DynamicOps<Object> ops, final int limit) {
        this.ops = ops;
        this.limit = limit;
    }

    /**
     * Writes a value as compact JSON text.
     *
     * @param dynamic   the value; must not be {@code null}
     * @param maxLength the most characters of the text, or 0 for {@link #LENGTH_WITHOUT_LIMIT}
     * @param <T>       the type of the value
     * @return the text, cut after {@code maxLength} characters and then ended with {@link #TRUNCATED}; never
     *     {@code null}
     */
    @NotNull
    @SuppressWarnings("unchecked")
    static <T> String write(@NotNull final Dynamic<T> dynamic, final int maxLength) {
        Preconditions.checkNotNull(dynamic, "dynamic must not be null");
        final int limit = maxLength > 0 ? maxLength : LENGTH_WITHOUT_LIMIT;
        final SnapshotWriter writer = new SnapshotWriter((DynamicOps<Object>) dynamic.ops(), limit);
        writer.run(dynamic.value());
        final StringBuilder out = writer.out;
        if (out.length() > limit) {
            out.setLength(limit);
            if (Character.isHighSurrogate(out.charAt(limit - 1))) {
                out.setLength(limit - 1); // Do not split a character outside the Basic Multilingual Plane
            }
            out.append(TRUNCATED);
        }
        return out.toString();
    }

    /**
     * Writes the value and its children until the end or the limit.
     */
    private void run(@NotNull final Object value) {
        start(value);
        while (!this.open.isEmpty() && !full()) {
            final Level level = this.open.peek();
            if (level.valueNext) {
                level.valueNext = false;
                final Object entryValue = level.value;
                level.value = null;
                this.out.append(':');
                startOrNull(entryValue);
                continue;
            }
            if (!level.children.hasNext()) {
                this.open.pop();
                this.out.append(level.map ? '}' : ']');
                final Level parent = this.open.peek();
                if (parent != null && parent.keyOpen) {
                    parent.keyOpen = false;
                    parent.valueNext = true;
                }
                continue;
            }
            if (!level.first) {
                this.out.append(',');
            }
            level.first = false;
            if (!level.map) {
                startOrNull(level.children.next());
                continue;
            }
            @SuppressWarnings("unchecked")
            final Pair<Object, Object> entry = (Pair<Object, Object>) level.children.next();
            final Object key = entry.first();
            final Optional<String> name = key == null ? Optional.empty() : this.ops.getStringValue(key).result();
            if (name.isPresent() || key == null) {
                if (name.isPresent()) {
                    string(name.get());
                } else {
                    this.out.append("null");
                }
                this.out.append(':');
                startOrNull(entry.second());
                continue;
            }
            level.value = entry.second();
            if (start(key)) {
                level.keyOpen = true; // The value follows when the key, a list or map, is written
            } else {
                level.valueNext = true;
            }
        }
    }

    /**
     * Tells whether the text is longer than the limit.
     */
    private boolean full() {
        return this.out.length() > this.limit;
    }

    /**
     * Writes {@code null} for a missing value, or starts to write a value.
     */
    private void startOrNull(@Nullable final Object value) {
        if (value == null) {
            this.out.append("null");
        } else {
            start(value);
        }
    }

    /**
     * Writes a value that is no list or map, or opens a list or map.
     *
     * @return whether a list or map was opened
     */
    private boolean start(@NotNull final Object value) {
        final Optional<Boolean> bool = this.ops.getBooleanValue(value).result();
        if (bool.isPresent()) {
            this.out.append(bool.get());
            return false;
        }
        final Optional<Number> number = this.ops.getNumberValue(value).result();
        if (number.isPresent()) {
            final Number n = number.get();
            if (n instanceof Double d && (d.isNaN() || d.isInfinite())
                    || n instanceof Float f && (f.isNaN() || f.isInfinite())) {
                string(n.toString()); // JSON has no such numbers
            } else {
                this.out.append(n);
            }
            return false;
        }
        final Optional<String> string = this.ops.getStringValue(value).result();
        if (string.isPresent()) {
            string(string.get());
            return false;
        }
        final Optional<Stream<Object>> list = this.ops.getList(value).result();
        if (list.isPresent()) {
            return open(list.get().iterator(), false);
        }
        final Optional<Stream<Pair<Object, Object>>> map = this.ops.getMapEntries(value).result();
        if (map.isPresent()) {
            return open(map.get().iterator(), true);
        }
        if (value.equals(this.ops.empty())) {
            this.out.append("null"); // such as JsonNull, NullNode or the null marker of SnakeYamlOps
            return false;
        }
        return other(value);
    }

    /**
     * Writes a value that the ops read as none of the kinds of JSON, such as a date or a binary value.
     *
     * <p>A collection, such as the set of SnakeYAML for {@code !!set}, and an array of objects are written as a list
     * of their elements, a binary value as a text in Base64, a missing node of Jackson as {@code null}, as before,
     * and any other value as the text of {@link String#valueOf(Object)}. A text that is a JSON string already, as Jackson writes a binary or POJO node,
     * is written without its quotes.</p>
     *
     * @return whether a list was opened
     */
    private boolean other(@NotNull final Object value) {
        if (value instanceof Collection<?> collection) {
            return open(collection.iterator(), false);
        }
        if (value instanceof Object[] array) {
            return open(Arrays.asList(array).iterator(), false);
        }
        if (value instanceof byte[] bytes) {
            string(Base64.getEncoder().encodeToString(bytes));
            return false;
        }
        if (MISSING_NODE.equals(value.getClass().getName())) {
            this.out.append("null"); // A missing node of Jackson stands for no value, and its text is empty
            return false;
        }
        final String text = String.valueOf(value);
        if (text.length() >= 2 && text.charAt(0) == '"' && text.charAt(text.length() - 1) == '"') {
            string(text.substring(1, text.length() - 1));
        } else {
            string(text);
        }
        return false;
    }

    /**
     * Opens a list or map, or writes {@code ...} for one below {@link #MAX_DEPTH} levels.
     *
     * @return whether it was opened
     */
    private boolean open(@NotNull final Iterator<?> children, final boolean map) {
        if (this.open.size() >= MAX_DEPTH) {
            this.out.append("...");
            return false;
        }
        this.out.append(map ? '{' : '[');
        this.open.push(new Level(children, map));
        return true;
    }

    /**
     * Writes a text as a JSON string, and stops as soon as the snapshot is longer than the limit.
     */
    private void string(@NotNull final String text) {
        this.out.append('"');
        for (int i = 0; i < text.length() && !full(); i++) {
            final char c = text.charAt(i);
            switch (c) {
                case '"' -> this.out.append("\\\"");
                case '\\' -> this.out.append("\\\\");
                case '\n' -> this.out.append("\\n");
                case '\r' -> this.out.append("\\r");
                case '\t' -> this.out.append("\\t");
                case '\b' -> this.out.append("\\b");
                case '\f' -> this.out.append("\\f");
                case '\u2028' -> this.out.append("\\u2028");
                case '\u2029' -> this.out.append("\\u2029");
                default -> {
                    if (c < 0x20) {
                        this.out.append(String.format("\\u%04x", (int) c));
                    } else {
                        this.out.append(c);
                    }
                }
            }
        }
        this.out.append('"');
    }

    /**
     * A list or map whose children are being written.
     */
    private static final class Level {

        /**
         * The elements or entries that are left.
         */
        final Iterator<?> children;

        /**
         * Whether it is a map.
         */
        final boolean map;

        /**
         * Whether no child was written yet.
         */
        boolean first = true;

        /**
         * Whether the key of the current entry, a list or map, is being written.
         */
        boolean keyOpen;

        /**
         * Whether the value of the current entry is to be written next.
         */
        boolean valueNext;

        /**
         * The value of the current entry while its key is being written.
         */
        Object value;

        /**
         * Opens a level.
         */
        Level(@NotNull final Iterator<?> children, final boolean map) {
            this.children = children;
            this.map = map;
        }
    }
}
