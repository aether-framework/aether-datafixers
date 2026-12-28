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
import de.splatgames.aether.datafixers.api.internal.ValueText;
import de.splatgames.aether.datafixers.api.util.Pair;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Prints data for the snapshots of a migration report, over several lines or in one line.
 *
 * <p>The printer reads the data only through {@link DynamicOps}. The output has the form of JSON, whatever format
 * the data comes from. It is meant for people and is not a replacement for the writer of the format.</p>
 *
 * <p>The printer stops soon after the given length, so that the snapshot of a large document costs no more than the
 * part that is kept. It keeps the objects and lists that it prints on a stack of its own, so that deep data needs no
 * deep Java stack.</p>
 *
 * @author Erik Pförtner
 * @see DataFixerImpl
 * @since 1.0.0
 */
final class SnapshotPrinter {

    /**
     * The indentation for one level.
     */
    private static final String INDENT = "  ";

    /**
     * The number of levels that are printed over several lines. Deeper values are printed in one line, so that the
     * indentation of deeply nested data does not outgrow the data itself.
     */
    private static final int MAX_DEPTH = 64;

    /**
     * A number, boolean or null as JSON writes it.
     */
    private static final Pattern JSON_LITERAL =
            Pattern.compile("-?(?:0|[1-9][0-9]*)(?:\\.[0-9]+)?(?:[eE][+-]?[0-9]+)?|true|false|null");

    /**
     * The length after which nothing more is printed.
     */
    private final int limit;

    /**
     * Whether the first {@link #MAX_DEPTH} levels are printed over several lines.
     */
    private final boolean pretty;

    /**
     * Receives the text.
     */
    @NotNull
    private final StringBuilder out = new StringBuilder();

    /**
     * Creates a printer for one value.
     */
    private SnapshotPrinter(final int maxLength, final boolean pretty) {
        this.limit = maxLength > 0 ? maxLength : Integer.MAX_VALUE;
        this.pretty = pretty;
    }

    /**
     * Prints a value over several lines.
     *
     * @param dynamic   the value to print, must not be {@code null}
     * @param maxLength the length after which the printer may stop, or 0 to print everything
     * @param <T>       the type of the underlying value
     * @return the printed value; longer than {@code maxLength} if the printer stopped early, never {@code null}
     */
    @NotNull
    static <T> String print(@NotNull final Dynamic<T> dynamic, final int maxLength) {
        return print(dynamic, maxLength, true);
    }

    /**
     * Prints a value over several lines or in one line.
     *
     * @param dynamic   the value to print, must not be {@code null}
     * @param maxLength the length after which the printer may stop, or 0 to print everything
     * @param pretty    {@code true} for several lines with indentation, {@code false} for one line without spaces
     * @param <T>       the type of the underlying value
     * @return the printed value; longer than {@code maxLength} if the printer stopped early, never {@code null}
     */
    @NotNull
    static <T> String print(@NotNull final Dynamic<T> dynamic, final int maxLength, final boolean pretty) {
        Preconditions.checkNotNull(dynamic, "dynamic must not be null");
        final SnapshotPrinter printer = new SnapshotPrinter(maxLength, pretty);
        printer.print(dynamic.ops(), dynamic.value());
        return printer.out.toString();
    }

    /**
     * Prints a value without recursion: the objects and lists that are being printed wait on a stack of their own,
     * so that the printer needs the same small part of the Java stack for every depth.
     *
     * @param ops   the operations for the format of the value, must not be {@code null}
     * @param value the value to print; {@code null} is printed as {@code null}
     * @param <T>   the type of the underlying value
     */
    private <T> void print(@NotNull final DynamicOps<T> ops, @Nullable final T value) {
        final Deque<Block<T>> open = new ArrayDeque<>();
        start(ops, value, open);
        while (!open.isEmpty()) {
            final Block<T> block = open.peek();
            final int depth = open.size() - 1;
            final boolean multiline = isMultiline(depth);
            if (!block.parts.hasNext() || this.out.length() > this.limit) {
                if (block.any && multiline) {
                    this.out.append('\n').append(INDENT.repeat(depth));
                }
                this.out.append(block.close);
                open.pop();
                continue;
            }
            if (block.any) {
                this.out.append(',');
            }
            if (multiline) {
                this.out.append('\n').append(INDENT.repeat(depth + 1));
            }
            block.any = true;
            final Object part = block.parts.next();
            if (block.close == '}') {
                @SuppressWarnings("unchecked")
                final Pair<T, T> entry = (Pair<T, T>) part;
                final T key = entry.first();
                printText(key == null ? "null" : ops.getStringValue(key).result()
                        .orElseGet(() -> ValueText.of(key)));
                this.out.append(multiline ? ": " : ":");
                start(ops, entry.second(), open);
            } else {
                @SuppressWarnings("unchecked")
                final T element = (T) part;
                start(ops, element, open);
            }
        }
    }

    /**
     * Prints a value that is no object or list, or opens an object or list on top of the stack.
     */
    private <T> void start(@NotNull final DynamicOps<T> ops,
                           @Nullable final T value,
                           @NotNull final Deque<Block<T>> open) {
        if (value == null) {
            this.out.append("null");
        } else if (ops.isMap(value)) {
            this.out.append('{');
            open.push(new Block<>(ops.getMapEntries(value).result().orElseGet(Stream::empty).iterator(), '}'));
        } else if (ops.isList(value)) {
            this.out.append('[');
            open.push(new Block<>(ops.getList(value).result().orElseGet(Stream::empty).iterator(), ']'));
        } else if (ops.isString(value)) {
            printText(ops.getStringValue(value).result().orElseGet(() -> ValueText.of(value)));
        } else {
            final String text = ops.getNumberValue(value).result().map(ValueText::of)
                    .orElseGet(() -> ValueText.of(value));
            if (JSON_LITERAL.matcher(text).matches()) {
                this.out.append(text);
            } else {
                // Such as NaN, a date or binary data: as text, so that the snapshot stays JSON
                printText(ops.getStringValue(value).result().orElse(text));
            }
        }
    }

    /**
     * Tells whether the parts of a block at this level go on lines of their own.
     */
    private boolean isMultiline(final int depth) {
        return this.pretty && depth < MAX_DEPTH;
    }

    /**
     * An object or list whose parts are being printed.
     *
     * @param <T> the type of the underlying value
     */
    private static final class Block<T> {

        /**
         * The entries or elements that are left.
         */
        @NotNull
        private final Iterator<?> parts;

        /**
         * The closing bracket, {@code '}'} for an object.
         */
        private final char close;

        /**
         * Whether a part was printed.
         */
        private boolean any;

        Block(@NotNull final Iterator<?> parts, final char close) {
            this.parts = parts;
            this.close = close;
        }
    }

    /**
     * Prints a text in quotes, with the escapes of JSON, until the text is longer than the limit.
     *
     * @param text the text, must not be {@code null}
     */
    private void printText(@NotNull final String text) {
        this.out.append('"');
        for (int i = 0; i < text.length() && this.out.length() <= this.limit; i++) {
            final char c = text.charAt(i);
            switch (c) {
                case '"' -> this.out.append("\\\"");
                case '\\' -> this.out.append("\\\\");
                case '\n' -> this.out.append("\\n");
                case '\r' -> this.out.append("\\r");
                case '\t' -> this.out.append("\\t");
                default -> {
                    if (c < ' ') {
                        this.out.append(String.format("\\u%04x", (int) c));
                    } else {
                        this.out.append(c);
                    }
                }
            }
        }
        this.out.append('"');
    }
}
