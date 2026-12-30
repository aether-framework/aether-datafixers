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

package de.splatgames.aether.datafixers.api.rewrite;

import com.google.common.base.Preconditions;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.api.internal.ValueText;
import de.splatgames.aether.datafixers.api.result.DataResult;
import de.splatgames.aether.datafixers.api.util.Pair;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * The checks that all rules share before they write a field.
 *
 * <p>{@link Dynamic#set} starts from an empty object if the value is none, and it replaces a field that is already
 * there. A rule must do neither without a message, so {@link Rules} and {@link BatchTransform} write through this
 * class.</p>
 *
 * @author Erik Pförtner
 * @see RuleWarnings
 * @since 1.0.0
 */
final class FieldWrites {

    /**
     * Private constructor to prevent instantiation.
     */
    private FieldWrites() {
        // private constructor to prevent instantiation
    }

    /**
     * Returns whether fields can be written into a value without losing it, and warns if not.
     *
     * <p>An object takes fields. A {@code null} holds nothing that could get lost, so an object may take its place.
     * Every other value has to stay as it is.</p>
     *
     * @param ruleName the name of the rule for the warning, must not be {@code null}
     * @param target   the value that receives the field, must not be {@code null}
     * @return {@code true} if the rule may write
     */
    static boolean accepts(@NotNull final String ruleName,
                           @NotNull final Dynamic<?> target) {
        Preconditions.checkNotNull(ruleName, "ruleName must not be null");
        Preconditions.checkNotNull(target, "target must not be null");
        if (target.isMap() || isNull(target)) {
            return true;
        }
        RuleWarnings.warn(ruleName + ": nothing was changed, because the data is " + kind(target)
                + " and not an object");
        return false;
    }

    /**
     * Moves the value of a field to another name in the same object.
     *
     * <p>If the new name already holds another value, the renamed value takes its place, and a warning names the
     * field.</p>
     *
     * @param ruleName the name of the rule for the warning, must not be {@code null}
     * @param object   the object with the field, must not be {@code null}
     * @param from     the current field name, must not be {@code null}
     * @param to       the new field name, must not be {@code null}
     * @param <T>      the underlying data format type
     * @return the object with the renamed field, or the same object if it does not have the field
     */
    @NotNull
    static <T> Dynamic<T> rename(@NotNull final String ruleName,
                                 @NotNull final Dynamic<T> object,
                                 @NotNull final String from,
                                 @NotNull final String to) {
        Preconditions.checkNotNull(ruleName, "ruleName must not be null");
        Preconditions.checkNotNull(object, "object must not be null");
        Preconditions.checkNotNull(from, "from must not be null");
        Preconditions.checkNotNull(to, "to must not be null");
        final Dynamic<T> value = object.get(from);
        if (value == null) {
            return object;
        }
        final Dynamic<T> rest = object.remove(from);
        warnIfReplaced(ruleName, to, rest.get(to), value);
        return rest.set(to, value);
    }

    /**
     * Warns if a value is about to be replaced by a different one.
     *
     * <p>The two values are compared without recursion, so that deep data needs no more of the Java stack than flat
     * data, and at most {@link Rules#MAX_COMPARED_VALUES} of their values are compared; values beyond that count as
     * different, and the rule warns.</p>
     *
     * @param ruleName the name of the rule for the warning, must not be {@code null}
     * @param target   the name or path of the target, must not be {@code null}
     * @param existing the value that is stored there now, or {@code null} if there is none
     * @param arriving the value that takes its place, must not be {@code null}
     */
    static void warnIfReplaced(@NotNull final String ruleName,
                               @NotNull final String target,
                               @Nullable final Dynamic<?> existing,
                               @NotNull final Dynamic<?> arriving) {
        Preconditions.checkNotNull(ruleName, "ruleName must not be null");
        Preconditions.checkNotNull(target, "target must not be null");
        Preconditions.checkNotNull(arriving, "arriving must not be null");
        if (existing == null || isNull(existing) || same(existing, arriving)) {
            return;
        }
        // The target can be a key of the data (flattenField), and the warning can reach a log
        RuleWarnings.warn(ruleName + ": " + ValueText.quotedName(target)
                + " already had another value, which was replaced and is lost");
    }

    /**
     * Returns whether two values of a rule are equal, comparing at most {@link Rules#MAX_COMPARED_VALUES} values.
     *
     * @param first  the first value, must not be {@code null}
     * @param second the second value, must not be {@code null}
     * @return {@code true} if both are the same object, or equal within the limit
     */
    static boolean same(@NotNull final Dynamic<?> first, @NotNull final Dynamic<?> second) {
        if (first.value() == second.value()) {
            return true;
        }
        if (first.ops() != second.ops()) {
            return false;
        }
        return equal(first, second.value());
    }

    /**
     * Compares the value of a dynamic with another value of the same format, without recursion.
     */
    private static <T> boolean equal(@NotNull final Dynamic<T> first, @NotNull final Object other) {
        final DynamicOps<T> ops = first.ops();
        @SuppressWarnings("unchecked")
        final T second = (T) other;
        final Deque<T> pending = new ArrayDeque<>();
        pending.push(first.value());
        pending.push(second);
        int budget = Rules.MAX_COMPARED_VALUES;
        while (!pending.isEmpty()) {
            final T right = pending.pop();
            final T left = pending.pop();
            if (left == right) {
                continue;
            }
            if (--budget < 0) {
                return false;
            }
            final boolean map = ops.isMap(left);
            final boolean list = ops.isList(left);
            if (map != ops.isMap(right) || list != ops.isList(right)) {
                return false;
            }
            if (map) {
                final Map<String, T> leftFields = fields(ops, left, budget);
                final Map<String, T> rightFields = fields(ops, right, budget);
                if (leftFields == null || rightFields == null || leftFields.size() != rightFields.size()) {
                    return false;
                }
                for (final Map.Entry<String, T> field : leftFields.entrySet()) {
                    final T value = rightFields.get(field.getKey());
                    if (value == null) {
                        return false;
                    }
                    pending.push(field.getValue());
                    pending.push(value);
                }
            } else if (list) {
                final List<T> leftElements = elements(ops, left, budget);
                final List<T> rightElements = elements(ops, right, budget);
                if (leftElements == null || rightElements == null || leftElements.size() != rightElements.size()) {
                    return false;
                }
                for (int i = 0; i < leftElements.size(); i++) {
                    pending.push(leftElements.get(i));
                    pending.push(rightElements.get(i));
                }
            } else if (!left.equals(right)) { // Neither is a map or list, so equals does not recurse
                return false;
            }
        }
        return true;
    }

    /**
     * Returns the fields of a map, or {@code null} if it has more than a number of fields or a key that is no text.
     */
    @Nullable
    private static <T> Map<String, T> fields(@NotNull final DynamicOps<T> ops, @NotNull final T map, final int most) {
        final DataResult<Stream<Pair<T, T>>> entries = ops.getMapEntries(map);
        if (entries.isError()) {
            return null;
        }
        final Map<String, T> fields = new HashMap<>();
        final Iterator<Pair<T, T>> iterator = entries.result().orElseThrow().iterator();
        while (iterator.hasNext()) {
            final Pair<T, T> entry = iterator.next();
            if (fields.size() >= most || entry.first() == null || entry.second() == null) {
                return null;
            }
            final DataResult<String> key = ops.getStringValue(entry.first());
            if (key.isError()) {
                return null;
            }
            fields.put(key.result().orElseThrow(), entry.second());
        }
        return fields;
    }

    /**
     * Returns the elements of a list, or {@code null} if it has more than a number of elements.
     */
    @Nullable
    private static <T> List<T> elements(@NotNull final DynamicOps<T> ops, @NotNull final T list, final int most) {
        final DataResult<Stream<T>> elements = ops.getList(list);
        if (elements.isError()) {
            return null;
        }
        final List<T> result = new ArrayList<>();
        final Iterator<T> iterator = elements.result().orElseThrow().iterator();
        while (iterator.hasNext()) {
            final T element = iterator.next();
            if (result.size() >= most || element == null) {
                return null;
            }
            result.add(element);
        }
        return result;
    }

    /**
     * Returns whether a value is the {@code null} of its format.
     *
     * @param value the value to check, must not be {@code null}
     * @return {@code true} if the value is present but holds nothing
     */
    static boolean isNull(@NotNull final Dynamic<?> value) {
        Preconditions.checkNotNull(value, "value must not be null");
        return !value.isMap() && !value.isList() && value.value().equals(value.empty().value());
    }

    /**
     * Describes the kind of a value for a message, without its content.
     *
     * @param value the value to describe, must not be {@code null}
     * @return the kind with its article, never {@code null}
     */
    @NotNull
    static String kind(@NotNull final Dynamic<?> value) {
        Preconditions.checkNotNull(value, "value must not be null");
        if (value.isList()) {
            return "a list";
        }
        if (value.isString()) {
            return "a text";
        }
        if (value.isNumber()) {
            return "a number";
        }
        if (value.isBoolean()) {
            return "a boolean";
        }
        return "a single value";
    }
}
