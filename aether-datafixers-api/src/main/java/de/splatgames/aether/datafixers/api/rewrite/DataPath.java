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

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A path in dot notation, such as {@code "window.width"} or {@code "recent.0.file"}.
 *
 * <p>The data decides what a segment of digits means, in the same way for reading, writing, and removing: on a list it
 * is an index, on an object it is a field name. A parent that does not exist is created as an object, so the segments
 * after it are field names.</p>
 *
 * <p>Writing never replaces a parent that is neither an object nor {@code null}. In that case, and for an index
 * outside of a list, the data stays unchanged.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>Paths are immutable, and the cache behind {@link #parse(String)} is thread-safe.</p>
 *
 * @author Erik Pförtner
 * @see Rules
 * @since 1.0.0
 */
final class DataPath {

    /**
     * Cache for parsed paths, because a fix can create its rules again for every migration.
     */
    private static final Map<String, DataPath> CACHE = new ConcurrentHashMap<>();

    /**
     * The names or indices from the root to the value; at least one, and none of them empty.
     */
    private final List<String> segments;

    /**
     * Creates a path from its segments.
     *
     * @param segments the segments, must not be {@code null}
     */
    private DataPath(@NotNull final List<String> segments) {
        this.segments = List.copyOf(segments);
    }

    /**
     * Parses a path in dot notation.
     *
     * @param path the path, must not be {@code null}
     * @return the parsed path, never {@code null}
     * @throws NullPointerException     if {@code path} is {@code null}
     * @throws IllegalArgumentException if the path has an empty segment, such as {@code "a..b"} or {@code "a."}
     */
    @NotNull
    static DataPath parse(@NotNull final String path) {
        Preconditions.checkNotNull(path, "path must not be null");
        return CACHE.computeIfAbsent(path, DataPath::parseUncached);
    }

    /**
     * Splits a path at its dots without a regular expression.
     *
     * @param path the path, must not be {@code null}
     * @return the parsed path, never {@code null}
     */
    @NotNull
    private static DataPath parseUncached(@NotNull final String path) {
        final List<String> segments = new ArrayList<>();
        int start = 0;
        for (int i = 0; i <= path.length(); i++) {
            if (i == path.length() || path.charAt(i) == '.') {
                Preconditions.checkArgument(i > start, "path must not have an empty segment: '%s'", path);
                segments.add(path.substring(start, i));
                start = i + 1;
            }
        }
        return new DataPath(segments);
    }

    /**
     * Reads the value at this path.
     *
     * @param root the data to read from, must not be {@code null}
     * @return the value, or {@code null} if the path does not lead to one
     */
    @Nullable
    Dynamic<?> get(@NotNull final Dynamic<?> root) {
        Preconditions.checkNotNull(root, "root must not be null");
        Dynamic<?> current = root;
        for (final String segment : this.segments) {
            current = child(current, segment);
            if (current == null) {
                return null;
            }
        }
        return current;
    }

    /**
     * Returns whether {@link #set} can write a value at this path, and warns if not.
     *
     * @param ruleName the name of the rule for the warning, must not be {@code null}
     * @param root     the data to write to, must not be {@code null}
     * @return {@code true} if nothing on the way stops the rule from writing
     */
    boolean accepts(@NotNull final String ruleName,
                    @NotNull final Dynamic<?> root) {
        Preconditions.checkNotNull(ruleName, "ruleName must not be null");
        Preconditions.checkNotNull(root, "root must not be null");
        Dynamic<?> current = root;
        for (int i = 0; i < this.segments.size(); i++) {
            final String segment = this.segments.get(i);
            final boolean list = current.isList();
            if (!list && !current.isMap()) {
                if (FieldWrites.isNull(current)) {
                    return true;
                }
                RuleWarnings.warn(ruleName + ": nothing was changed, because " + this.describe(i) + " is "
                        + FieldWrites.kind(current) + " and not an object");
                return false;
            }
            final Dynamic<?> next = child(current, segment);
            if (next == null) {
                if (list) {
                    RuleWarnings.warn(ruleName + ": nothing was changed, because " + this.describe(i)
                            + " is a list and has no entry '" + segment + "'");
                }
                return !list;
            }
            current = next;
        }
        return true;
    }

    /**
     * Writes a value at this path and creates missing parents as objects.
     *
     * <p>If {@link #accepts} is {@code false} for the data, it is returned unchanged.</p>
     *
     * @param root     the data to write to, must not be {@code null}
     * @param newValue the value to write, must not be {@code null}
     * @return the data with the value, never {@code null}
     */
    @NotNull
    @SuppressWarnings("unchecked")
    Dynamic<?> set(@NotNull final Dynamic<?> root,
                   @NotNull final Dynamic<?> newValue) {
        Preconditions.checkNotNull(root, "root must not be null");
        Preconditions.checkNotNull(newValue, "newValue must not be null");
        return this.set((Dynamic<Object>) root, 0, (Dynamic<Object>) newValue);
    }

    /**
     * Writes a value below one of the parents of this path.
     *
     * @param current the parent, must not be {@code null}
     * @param index   the position of the segment to resolve in the parent
     * @param value   the value to write, must not be {@code null}
     * @return the parent with the value, never {@code null}
     */
    @NotNull
    private Dynamic<Object> set(@NotNull final Dynamic<Object> current,
                                final int index,
                                @NotNull final Dynamic<Object> value) {
        final String segment = this.segments.get(index);
        final boolean last = index == this.segments.size() - 1;

        if (current.isList()) {
            final List<Dynamic<Object>> entries = entries(current);
            final int position = position(segment);
            if (position < 0 || position >= entries.size()) {
                return current;
            }
            // A list is built from the given values themselves, so the new one has to be a copy
            entries.set(position, last ? value.convert(current.ops()) : this.set(entries.get(position), index + 1, value));
            return current.createList(entries.stream());
        }

        if (!current.isMap() && !FieldWrites.isNull(current)) {
            return current;
        }
        final Dynamic<Object> object = current.isMap() ? current : current.emptyMap();
        if (last) {
            return object.set(segment, value);
        }
        final Dynamic<Object> child = object.get(segment);
        return object.set(segment, this.set(child == null ? object.emptyMap() : child, index + 1, value));
    }

    /**
     * Removes the field or the list entry at this path.
     *
     * @param root the data to remove from, must not be {@code null}
     * @return the data without the value, or the same data if the path does not lead to one
     */
    @NotNull
    @SuppressWarnings("unchecked")
    Dynamic<?> remove(@NotNull final Dynamic<?> root) {
        Preconditions.checkNotNull(root, "root must not be null");
        return this.remove((Dynamic<Object>) root, 0);
    }

    /**
     * Removes the value below one of the parents of this path.
     *
     * @param current the parent, must not be {@code null}
     * @param index   the position of the segment to resolve in the parent
     * @return the parent without the value, never {@code null}
     */
    @NotNull
    private Dynamic<Object> remove(@NotNull final Dynamic<Object> current,
                                   final int index) {
        final String segment = this.segments.get(index);
        final boolean last = index == this.segments.size() - 1;

        if (current.isList()) {
            final List<Dynamic<Object>> entries = entries(current);
            final int position = position(segment);
            if (position < 0 || position >= entries.size()) {
                return current;
            }
            if (last) {
                entries.remove(position);
            } else {
                entries.set(position, this.remove(entries.get(position), index + 1));
            }
            return current.createList(entries.stream());
        }

        final Dynamic<Object> child = current.get(segment);
        if (child == null) {
            return current;
        }
        return last ? current.remove(segment) : current.set(segment, this.remove(child, index + 1));
    }

    /**
     * Moves the value at this path to another path.
     *
     * <p>Both paths describe the data as it is before the move. So an index in the target does not shift because an
     * entry before it moves away. If the target cannot be written, the value stays where it is.</p>
     *
     * @param ruleName the name of the rule for warnings, must not be {@code null}
     * @param root     the data to change, must not be {@code null}
     * @param target   the new path, must not be {@code null}
     * @return the data with the moved value, never {@code null}
     */
    @NotNull
    Dynamic<?> move(@NotNull final String ruleName,
                    @NotNull final Dynamic<?> root,
                    @NotNull final DataPath target) {
        Preconditions.checkNotNull(ruleName, "ruleName must not be null");
        Preconditions.checkNotNull(root, "root must not be null");
        Preconditions.checkNotNull(target, "target must not be null");
        final Dynamic<?> value = this.get(root);
        if (value == null || this.segments.equals(target.segments)) {
            return root;
        }

        if (target.isBelow(this)) {
            // "a" to "a.b": the value gets an object around it
            final DataPath inner = new DataPath(target.segments.subList(this.segments.size(), target.segments.size()));
            return this.set(root, inner.set(root.emptyMap(), value));
        }

        if (this.isBelow(target)) {
            // "a.b" to "a": the value takes the place of its parent, and the other fields of the parent are lost
            final Dynamic<?> rest = target.get(this.remove(root));
            if (rest != null && !isEmpty(rest)) {
                FieldWrites.warnIfReplaced(ruleName, target.toString(), rest, value);
            }
            return target.set(root, value);
        }

        if (!target.accepts(ruleName, root)) {
            return root;
        }
        FieldWrites.warnIfReplaced(ruleName, target.toString(), target.get(root), value);
        return this.remove(target.set(root, value));
    }

    /**
     * Returns whether this path leads into the value at another path.
     *
     * @param other the other path, must not be {@code null}
     * @return {@code true} if this path starts with all segments of the other one and is longer
     */
    private boolean isBelow(@NotNull final DataPath other) {
        return this.segments.size() > other.segments.size()
                && this.segments.subList(0, other.segments.size()).equals(other.segments);
    }

    /**
     * Names the parent in front of a segment for a message.
     *
     * @param index the position of the segment
     * @return the path of the parent in quotes, or "the data" for the root; never {@code null}
     */
    @NotNull
    private String describe(final int index) {
        return index == 0 ? "the data" : "'" + String.join(".", this.segments.subList(0, index)) + "'";
    }

    /**
     * Resolves one segment: as an index on a list, and as a field name on everything else.
     *
     * @param parent  the value to look into, must not be {@code null}
     * @param segment the segment, must not be {@code null}
     * @return the child, or {@code null} if there is none
     */
    @Nullable
    private static Dynamic<?> child(@NotNull final Dynamic<?> parent,
                                    @NotNull final String segment) {
        if (!parent.isList()) {
            return parent.get(segment);
        }
        final int position = position(segment);
        final List<? extends Dynamic<?>> entries = entries(parent);
        return position >= 0 && position < entries.size() ? entries.get(position) : null;
    }

    /**
     * Returns the entries of a list in a new list that can be changed.
     *
     * @param list the list, must not be {@code null}
     * @param <T>  the underlying data format type
     * @return the entries, never {@code null}
     */
    @NotNull
    private static <T> List<Dynamic<T>> entries(@NotNull final Dynamic<T> list) {
        final List<Dynamic<T>> entries = new ArrayList<>();
        list.asListStream().result().ifPresent(stream -> stream.forEach(entries::add));
        return entries;
    }

    /**
     * Returns the list index that a segment stands for.
     *
     * <p>Only the usual spelling counts, so that two different segments never mean the same entry: {@code "1"} is an
     * index, {@code "01"} is not.</p>
     *
     * @param segment the segment, must not be {@code null}
     * @return the index, or {@code -1} if the segment is none or does not fit into an {@code int}
     */
    private static int position(@NotNull final String segment) {
        if (segment.length() > 1 && segment.charAt(0) == '0') {
            return -1;
        }
        for (int i = 0; i < segment.length(); i++) {
            if (segment.charAt(i) < '0' || segment.charAt(i) > '9') {
                return -1;
            }
        }
        try {
            return Integer.parseInt(segment);
        } catch (final NumberFormatException e) {
            return -1; // larger than any list
        }
    }

    /**
     * Returns whether a value is an object or a list without entries.
     *
     * @param value the value to check, must not be {@code null}
     * @return {@code true} if the value holds nothing
     */
    private static boolean isEmpty(@NotNull final Dynamic<?> value) {
        if (value.isMap()) {
            return value.asMapStream().result().map(entries -> entries.findAny().isEmpty()).orElse(false);
        }
        return value.isList() && entries(value).isEmpty();
    }

    /**
     * Returns the path in dot notation.
     *
     * @return the path, never {@code null}
     */
    @Override
    @NotNull
    public String toString() {
        return String.join(".", this.segments);
    }
}
