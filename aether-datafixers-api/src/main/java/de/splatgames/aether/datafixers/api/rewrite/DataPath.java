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
     * The most paths that the cache keeps: {@value}. Paths of rules are few and fixed, so this is far more than a
     * fixer needs, and the cache stays small also when paths are built from data.
     */
    static final int MAX_CACHED_PATHS = 1_024;

    /**
     * The longest path that the cache keeps: {@value} characters. A longer path is parsed each time.
     */
    static final int MAX_CACHED_LENGTH = 256;

    /**
     * Cache for parsed paths, because a fix can create its rules again for every migration. It holds at most
     * {@link #MAX_CACHED_PATHS} paths of at most {@link #MAX_CACHED_LENGTH} characters; when it is full, it is
     * emptied and fills again with the paths in use. Lookups need no lock; a new path is added under the lock of the
     * cache, so that threads that add paths at once cannot take it beyond its size.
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
        final DataPath cached = CACHE.get(path);
        if (cached != null) {
            return cached;
        }
        final DataPath parsed = parseUncached(path);
        if (path.length() > MAX_CACHED_LENGTH) {
            return parsed;
        }
        synchronized (CACHE) {
            if (CACHE.size() >= MAX_CACHED_PATHS) {
                CACHE.clear();
            }
            final DataPath earlier = CACHE.putIfAbsent(path, parsed);
            return earlier != null ? earlier : parsed;
        }
    }

    /**
     * Returns the number of paths in the cache, for tests.
     *
     * @return the number of cached paths
     */
    static int cachedPaths() {
        return CACHE.size();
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
        return this.set((Dynamic<Object>) root, 0, (Dynamic<Object>) newValue, false);
    }

    /**
     * Copies a value that goes into a list as an entry.
     *
     * <p>A list is built from the given values themselves, so the entry has to be a copy. {@link Dynamic#convert}
     * returns a value with the same ops as it is, therefore the copy comes from
     * {@link de.splatgames.aether.datafixers.api.dynamic.DynamicOps#convertTo}.</p>
     *
     * @param list  the list, must not be {@code null}
     * @param value the value, must not be {@code null}
     * @return a copy of the value with the ops of the list, never {@code null}
     */
    @NotNull
    private static Dynamic<Object> copy(@NotNull final Dynamic<Object> list,
                                        @NotNull final Dynamic<Object> value) {
        return new Dynamic<>(list.ops(), list.ops().convertTo(value.ops(), value.value()));
    }

    /**
     * Writes a value below one of the parents of this path.
     *
     * @param current the parent, must not be {@code null}
     * @param index   the position of the segment to resolve in the parent
     * @param value   the value to write, must not be {@code null}
     * @param insert  whether the value goes into the list at the last segment as a new entry, so that the entries
     *                from that index on move one place back, instead of replacing the entry there
     * @return the parent with the value, never {@code null}
     */
    @NotNull
    private Dynamic<Object> set(@NotNull final Dynamic<Object> current,
                                final int index,
                                @NotNull final Dynamic<Object> value,
                                final boolean insert) {
        final String segment = this.segments.get(index);
        final boolean last = index == this.segments.size() - 1;

        if (current.isList()) {
            final List<Dynamic<Object>> entries = entries(current);
            final int position = position(segment);
            final boolean adds = last && insert;
            // A new entry may also go behind the last one; every other write needs an existing entry
            if (position < 0 || position > entries.size() || (position == entries.size() && !adds)) {
                return current;
            }
            if (adds) {
                entries.add(position, copy(current, value));
            } else {
                entries.set(position, last
                        ? copy(current, value)
                        : this.set(entries.get(position), index + 1, value, insert));
            }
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
        return object.set(segment, this.set(child == null ? object.emptyMap() : child, index + 1, value, insert));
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
     * <p>The value is taken out first, and the target describes the data after that, so the value always ends at the
     * target. If both paths name an entry of the same list, the value is put in as a new entry at the target index
     * of the shortened list: {@code [1, 2, 3]} becomes {@code [2, 1, 3]} for {@code 0} to {@code 1}, and nothing is
     * replaced. If the target goes on into a later entry of the list the source comes from, that entry has moved one
     * index forward by then. If the target cannot be written, the value stays where it is.</p>
     *
     * @param ruleName the name of the rule for warnings, must not be {@code null}
     * @param root     the data to change, must not be {@code null}
     * @param target   the new path, must not be {@code null}
     * @return the data with the moved value, never {@code null}
     */
    @NotNull
    @SuppressWarnings("unchecked")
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

        if (this.isSiblingEntry(root, target)) {
            // "l.0" to "l.1": the entry changes its place in the list. Every index up to the last one of the list
            // before the move is a place for it, the same entries that the target can name in the data before
            if (!target.accepts(ruleName, root)) {
                return root;
            }
            return target.set((Dynamic<Object>) this.remove(root), 0, (Dynamic<Object>) value, true);
        }

        final Dynamic<?> rest = this.remove(root);
        if (!target.accepts(ruleName, rest)) {
            return root;
        }
        FieldWrites.warnIfReplaced(ruleName, target.toString(), target.get(rest), value);
        return target.set(rest, value);
    }

    /**
     * Returns whether this path and another one name two entries of the same list in the data.
     *
     * @param root  the data, must not be {@code null}
     * @param other the other path, must not be {@code null}
     * @return {@code true} if both paths have the same parent and that parent is a list
     */
    private boolean isSiblingEntry(@NotNull final Dynamic<?> root,
                                   @NotNull final DataPath other) {
        final int size = this.segments.size();
        if (other.segments.size() != size || !this.segments.subList(0, size - 1).equals(
                other.segments.subList(0, size - 1))) {
            return false;
        }
        if (size == 1) {
            return root.isList();
        }
        final Dynamic<?> parent = new DataPath(this.segments.subList(0, size - 1)).get(root);
        return parent != null && parent.isList();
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
