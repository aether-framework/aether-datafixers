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
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * Prints data over several lines for the snapshots of a migration report.
 *
 * <p>The printer reads the data only through {@link DynamicOps}. The output has the form of JSON, whatever format
 * the data comes from. It is meant for people and is not a replacement for the writer of the format.</p>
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
     * Private constructor to prevent instantiation.
     */
    private SnapshotPrinter() {
        // private constructor to prevent instantiation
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
        Preconditions.checkNotNull(dynamic, "dynamic must not be null");
        final StringBuilder out = new StringBuilder();
        print(dynamic.ops(), dynamic.value(), 0, maxLength > 0 ? maxLength : Integer.MAX_VALUE, out);
        return out.toString();
    }

    /**
     * Prints a value at a nesting level.
     *
     * @param ops   the operations for the format of the value, must not be {@code null}
     * @param value the value to print; {@code null} is printed as {@code null}
     * @param depth the number of objects and lists around the value
     * @param limit the length after which nothing more is printed
     * @param out   receives the text, must not be {@code null}
     * @param <T>   the type of the underlying value
     */
    private static <T> void print(@NotNull final DynamicOps<T> ops,
                                  @Nullable final T value,
                                  final int depth,
                                  final int limit,
                                  @NotNull final StringBuilder out) {
        if (value == null) {
            out.append("null");
        } else if (depth < MAX_DEPTH && ops.isMap(value)) {
            final List<Pair<T, T>> entries = ops.getMapEntries(value).result().orElseGet(Stream::empty).toList();
            printBlock('{', '}', entries, depth, limit, out, entry -> {
                final T key = entry.first();
                printText(key == null ? "null" : ops.getStringValue(key).result()
                        .orElseGet(() -> ValueText.of(key)), out);
                out.append(": ");
                print(ops, entry.second(), depth + 1, limit, out);
            });
        } else if (depth < MAX_DEPTH && ops.isList(value)) {
            final List<T> elements = ops.getList(value).result().orElseGet(Stream::empty).toList();
            printBlock('[', ']', elements, depth, limit, out,
                    element -> print(ops, element, depth + 1, limit, out));
        } else if (ops.isString(value)) {
            printText(ops.getStringValue(value).result().orElseGet(() -> ValueText.of(value)), out);
        } else {
            out.append(ValueText.of(value));
        }
    }

    /**
     * Prints the parts of an object or a list, each on its own line.
     *
     * @param open    the opening bracket
     * @param close   the closing bracket
     * @param parts   the parts to print, must not be {@code null}
     * @param depth   the number of objects and lists around the block
     * @param limit   the length after which nothing more is printed
     * @param out     receives the text, must not be {@code null}
     * @param printer prints a single part, must not be {@code null}
     * @param <E>     the type of a part
     */
    private static <E> void printBlock(final char open,
                                       final char close,
                                       @NotNull final List<E> parts,
                                       final int depth,
                                       final int limit,
                                       @NotNull final StringBuilder out,
                                       @NotNull final Consumer<E> printer) {
        out.append(open);
        final Iterator<E> iterator = parts.iterator();
        while (iterator.hasNext() && out.length() <= limit) {
            out.append('\n').append(INDENT.repeat(depth + 1));
            printer.accept(iterator.next());
            if (iterator.hasNext()) {
                out.append(',');
            }
        }
        if (!parts.isEmpty()) {
            out.append('\n').append(INDENT.repeat(depth));
        }
        out.append(close);
    }

    /**
     * Prints a text in quotes and escapes the characters that would break its line.
     *
     * @param text the text to print, must not be {@code null}
     * @param out  receives the text, must not be {@code null}
     */
    private static void printText(@NotNull final String text, @NotNull final StringBuilder out) {
        out.append('"');
        for (int i = 0; i < text.length(); i++) {
            final char c = text.charAt(i);
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < ' ') {
                        out.append(String.format("\\u%04x", (int) c));
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        out.append('"');
    }
}
