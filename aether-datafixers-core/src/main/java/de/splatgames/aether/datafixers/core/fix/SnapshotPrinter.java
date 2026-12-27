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

import java.util.Iterator;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * Prints data for the snapshots of a migration report, over several lines or in one line.
 *
 * <p>The printer reads the data only through {@link DynamicOps}. The output has the form of JSON, whatever format
 * the data comes from. It is meant for people and is not a replacement for the writer of the format.</p>
 *
 * <p>The printer stops soon after the given length, so that the snapshot of a large document costs no more than the
 * part that is kept. Lists and maps deeper than {@link #MAX_NESTING} levels are printed as {@code [...]} and
 * {@code {...}}.</p>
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
     * The number of levels that are printed at all. A deeper list or map is printed as {@code [...]} or
     * {@code {...}}, so that the printer needs a bounded stack.
     */
    private static final int MAX_NESTING = 256;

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
        printer.print(dynamic.ops(), dynamic.value(), 0);
        return printer.out.toString();
    }

    /**
     * Prints a value at a nesting level.
     *
     * @param ops   the operations for the format of the value, must not be {@code null}
     * @param value the value to print; {@code null} is printed as {@code null}
     * @param depth the number of objects and lists around the value
     * @param <T>   the type of the underlying value
     */
    private <T> void print(@NotNull final DynamicOps<T> ops, @Nullable final T value, final int depth) {
        if (value == null) {
            this.out.append("null");
        } else if (ops.isMap(value)) {
            if (depth >= MAX_NESTING) {
                this.out.append("{...}");
                return;
            }
            final Stream<Pair<T, T>> entries = ops.getMapEntries(value).result().orElseGet(Stream::empty);
            printBlock('{', '}', entries.iterator(), depth, entry -> {
                final T key = entry.first();
                printText(key == null ? "null" : ops.getStringValue(key).result()
                        .orElseGet(() -> ValueText.of(key)));
                this.out.append(isMultiline(depth) ? ": " : ":");
                print(ops, entry.second(), depth + 1);
            });
        } else if (ops.isList(value)) {
            if (depth >= MAX_NESTING) {
                this.out.append("[...]");
                return;
            }
            final Stream<T> elements = ops.getList(value).result().orElseGet(Stream::empty);
            printBlock('[', ']', elements.iterator(), depth, element -> print(ops, element, depth + 1));
        } else if (ops.isString(value)) {
            printText(ops.getStringValue(value).result().orElseGet(() -> ValueText.of(value)));
        } else {
            this.out.append(ValueText.of(value));
        }
    }

    /**
     * Tells whether the parts of a block at this level go on lines of their own.
     */
    private boolean isMultiline(final int depth) {
        return this.pretty && depth < MAX_DEPTH;
    }

    /**
     * Prints the parts of an object or a list, until the text is longer than the limit.
     *
     * @param open    the opening bracket
     * @param close   the closing bracket
     * @param parts   the parts to print, must not be {@code null}
     * @param depth   the number of objects and lists around the block
     * @param printer prints a single part, must not be {@code null}
     * @param <E>     the type of a part
     */
    private <E> void printBlock(final char open,
                                final char close,
                                @NotNull final Iterator<E> parts,
                                final int depth,
                                @NotNull final Consumer<E> printer) {
        final boolean multiline = isMultiline(depth);
        this.out.append(open);
        boolean any = false;
        while (parts.hasNext() && this.out.length() <= this.limit) {
            if (any) {
                this.out.append(',');
            }
            if (multiline) {
                this.out.append('\n').append(INDENT.repeat(depth + 1));
            }
            printer.accept(parts.next());
            any = true;
        }
        if (any && multiline) {
            this.out.append('\n').append(INDENT.repeat(depth));
        }
        this.out.append(close);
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
