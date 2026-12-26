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
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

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
        if (existing == null || isNull(existing) || existing.value().equals(arriving.value())) {
            return;
        }
        RuleWarnings.warn(ruleName + ": '" + target + "' already had another value, which was replaced and is lost");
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
