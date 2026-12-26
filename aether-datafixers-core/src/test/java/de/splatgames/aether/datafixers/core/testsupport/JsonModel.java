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


package de.splatgames.aether.datafixers.core.testsupport;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A plain model of what the field and path rules promise, written on mutable Gson trees without any class of the
 * library. Property tests compare each rule with it.
 *
 * <p>Every method works on a deep copy and leaves its argument alone. Warnings the documentation promises are
 * added to the list passed in, in the documented wording.</p>
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
public final class JsonModel {

    private final List<String> warnings = new ArrayList<>();

    /**
     * Returns the warnings collected so far.
     *
     * @return the warnings, in order
     */
    @NotNull
    public List<String> warnings() {
        return this.warnings;
    }

    // ------------------------------------------------------------------ reading

    /**
     * Returns the list index a segment names, or -1 if it names none.
     *
     * @param segment the segment
     * @return the index or -1
     */
    public static int index(@NotNull final String segment) {
        if (segment.isEmpty() || segment.length() > 9 || (segment.length() > 1 && segment.startsWith("0"))) {
            return -1;
        }
        for (final char c : segment.toCharArray()) {
            if (c < '0' || c > '9') {
                return -1;
            }
        }
        return Integer.parseInt(segment);
    }

    /**
     * Returns the child of a value for one segment, or {@code null}.
     *
     * @param parent  the parent
     * @param segment the segment
     * @return the child or {@code null}
     */
    @Nullable
    public static JsonElement child(@NotNull final JsonElement parent, @NotNull final String segment) {
        if (parent.isJsonObject()) {
            return parent.getAsJsonObject().get(segment);
        }
        if (parent.isJsonArray()) {
            final int index = index(segment);
            final JsonArray array = parent.getAsJsonArray();
            return index >= 0 && index < array.size() ? array.get(index) : null;
        }
        return null;
    }

    /**
     * Returns the value at a path, or {@code null} if a part of it is missing.
     *
     * @param root     the data
     * @param segments the path
     * @return the value or {@code null}
     */
    @Nullable
    public static JsonElement get(@NotNull final JsonElement root, @NotNull final List<String> segments) {
        JsonElement current = root;
        for (final String segment : segments) {
            current = child(current, segment);
            if (current == null) {
                return null;
            }
        }
        return current;
    }

    @NotNull
    private static String kind(@NotNull final JsonElement value) {
        if (value.isJsonArray()) {
            return "a list";
        }
        if (value.getAsJsonPrimitive().isString()) {
            return "a text";
        }
        if (value.getAsJsonPrimitive().isNumber()) {
            return "a number";
        }
        return "a boolean";
    }

    /**
     * Says whether a value may be written at a path: every existing parent is an object, a list or null, and a list
     * on the way has the entry. Adds the documented warning if not.
     *
     * @param rule     the name of the rule, as it appears in the warning
     * @param root     the data
     * @param segments the path
     * @return {@code true} if the path can take a value
     */
    public boolean accepts(@NotNull final String rule,
                           @NotNull final JsonElement root,
                           @NotNull final List<String> segments) {
        JsonElement current = root;
        for (int i = 0; i < segments.size(); i++) {
            final String where = i == 0 ? "the data" : "'" + String.join(".", segments.subList(0, i)) + "'";
            if (current.isJsonNull()) {
                return true;
            }
            if (!current.isJsonObject() && !current.isJsonArray()) {
                this.warnings.add(rule + ": nothing was changed, because " + where + " is " + kind(current)
                        + " and not an object");
                return false;
            }
            final JsonElement next = child(current, segments.get(i));
            if (next == null) {
                if (current.isJsonArray()) {
                    this.warnings.add(rule + ": nothing was changed, because " + where
                            + " is a list and has no entry '" + segments.get(i) + "'");
                    return false;
                }
                return true;
            }
            current = next;
        }
        return true;
    }

    /**
     * Says whether the data can take a top-level field: it is an object or null. Adds the documented warning if not.
     *
     * @param rule the name of the rule
     * @param root the data
     * @return {@code true} if a field can be written
     */
    public boolean acceptsField(@NotNull final String rule, @NotNull final JsonElement root) {
        if (root.isJsonObject() || root.isJsonNull()) {
            return true;
        }
        this.warnings.add(rule + ": nothing was changed, because the data is " + kind(root) + " and not an object");
        return false;
    }

    // ------------------------------------------------------------------ writing

    /**
     * Writes a value at a path. Missing parents and null parents become objects; a parent that is a single value,
     * or a list without the entry, leaves the data unchanged.
     *
     * @param root     the data
     * @param segments the path
     * @param value    the value to write
     * @return the changed copy, or the data itself if nothing could be written
     */
    @NotNull
    public static JsonElement set(@NotNull final JsonElement root,
                                  @NotNull final List<String> segments,
                                  @NotNull final JsonElement value) {
        final JsonElement copy = root.isJsonNull() ? new JsonObject() : root.deepCopy();
        JsonElement current = copy;
        for (int i = 0; i < segments.size(); i++) {
            final String segment = segments.get(i);
            final boolean last = i == segments.size() - 1;
            if (current.isJsonObject()) {
                final JsonObject object = current.getAsJsonObject();
                if (last) {
                    object.add(segment, value.deepCopy());
                    return copy;
                }
                JsonElement next = object.get(segment);
                if (next == null || next.isJsonNull()) {
                    next = new JsonObject();
                    object.add(segment, next);
                }
                current = next;
            } else if (current.isJsonArray()) {
                final JsonArray array = current.getAsJsonArray();
                final int index = index(segment);
                if (index < 0 || index >= array.size()) {
                    return root;
                }
                if (last) {
                    array.set(index, value.deepCopy());
                    return copy;
                }
                JsonElement next = array.get(index);
                if (next.isJsonNull()) {
                    next = new JsonObject();
                    array.set(index, next);
                }
                current = next;
            } else {
                return root;
            }
        }
        return copy;
    }

    /**
     * Removes the value at a path; a missing value leaves the data unchanged.
     *
     * @param root     the data
     * @param segments the path
     * @return the changed copy
     */
    @NotNull
    public static JsonElement remove(@NotNull final JsonElement root, @NotNull final List<String> segments) {
        final JsonElement copy = root.deepCopy();
        final JsonElement parent = get(copy, segments.subList(0, segments.size() - 1));
        final String last = segments.get(segments.size() - 1);
        if (parent == null) {
            return copy;
        }
        if (parent.isJsonObject()) {
            parent.getAsJsonObject().remove(last);
        } else if (parent.isJsonArray()) {
            final int index = index(last);
            if (index >= 0 && index < parent.getAsJsonArray().size()) {
                parent.getAsJsonArray().remove(index);
            }
        }
        return copy;
    }

    /**
     * Puts a value into a list as a new entry: the entries from the index on move one place back. An index from 0 to
     * the size of the list is a place; any other segment, or a parent that is no list, leaves the data unchanged.
     *
     * @param root     the data
     * @param segments the path of the new entry; all segments but the last lead to the list
     * @param value    the value to put in
     * @return the changed copy, or the data itself if there is no such place
     */
    @NotNull
    public static JsonElement insert(@NotNull final JsonElement root,
                                     @NotNull final List<String> segments,
                                     @NotNull final JsonElement value) {
        final JsonElement copy = root.deepCopy();
        final JsonElement parent = get(copy, segments.subList(0, segments.size() - 1));
        final int index = index(segments.get(segments.size() - 1));
        if (parent == null || !parent.isJsonArray() || index < 0 || index > parent.getAsJsonArray().size()) {
            return root;
        }
        final JsonArray array = parent.getAsJsonArray();
        final List<JsonElement> entries = new ArrayList<>(array.asList());
        entries.add(index, value.deepCopy());
        while (!array.isEmpty()) {
            array.remove(array.size() - 1);
        }
        entries.forEach(array::add);
        return copy;
    }

    /**
     * Adds the documented warning if a value arriving at a field replaces a different value that is not null.
     *
     * @param rule     the name of the rule
     * @param target   the name or path of the field
     * @param existing the value stored there, or {@code null}
     * @param arriving the value that arrives
     */
    public void replaced(@NotNull final String rule,
                         @NotNull final String target,
                         @Nullable final JsonElement existing,
                         @NotNull final JsonElement arriving) {
        if (existing != null && !existing.isJsonNull() && !existing.equals(arriving)) {
            this.warnings.add(rule + ": '" + target + "' already had another value, which was replaced and is lost");
        }
    }

    // ------------------------------------------------------------------ rules

    /**
     * Models {@code renameField}: the value moves to the new name; a value there is replaced, with a warning.
     *
     * @param rule the rule name
     * @param root the data
     * @param from the old name
     * @param to   the new name
     * @return the result
     */
    @NotNull
    public JsonElement rename(@NotNull final String rule,
                              @NotNull final JsonElement root,
                              @NotNull final String from,
                              @NotNull final String to) {
        if (!root.isJsonObject() || !root.getAsJsonObject().has(from)) {
            return root;
        }
        final JsonObject copy = root.deepCopy().getAsJsonObject();
        final JsonElement value = copy.remove(from);
        this.replaced(rule, to, copy.get(to), value);
        copy.add(to, value);
        return copy;
    }

    /**
     * Models {@code setField} and {@code addField}: writes a top-level field of an object or of null; any other data
     * stays unchanged with a warning.
     *
     * @param rule      the rule name
     * @param root      the data
     * @param name      the field
     * @param value     the value
     * @param keepExisting {@code true} for {@code addField}, which keeps a present value
     * @return the result
     */
    @NotNull
    public JsonElement write(@NotNull final String rule,
                             @NotNull final JsonElement root,
                             @NotNull final String name,
                             @NotNull final JsonElement value,
                             final boolean keepExisting) {
        if (keepExisting && root.isJsonObject() && root.getAsJsonObject().has(name)) {
            return root;
        }
        if (!this.acceptsField(rule, root)) {
            return root;
        }
        return set(root, List.of(name), value);
    }

    /**
     * Models {@code groupFields}.
     *
     * @param rule    the rule name
     * @param root    the data
     * @param target  the new object's name
     * @param sources the grouped fields
     * @return the result
     */
    @NotNull
    public JsonElement group(@NotNull final String rule,
                             @NotNull final JsonElement root,
                             @NotNull final String target,
                             @NotNull final List<String> sources) {
        if (root.isJsonNull()) {
            return root;
        }
        if (!root.isJsonObject()) {
            this.acceptsField(rule, root);
            return root;
        }
        final JsonObject copy = root.deepCopy().getAsJsonObject();
        final JsonObject nested = new JsonObject();
        for (final String source : sources) {
            if (copy.has(source)) {
                nested.add(source, copy.get(source));
            }
        }
        if (nested.size() == 0) {
            return root;
        }
        sources.forEach(copy::remove);
        this.replaced(rule, target, copy.get(target), nested);
        copy.add(target, nested);
        return copy;
    }

    /**
     * Models {@code flattenField}.
     *
     * @param rule the rule name
     * @param root the data
     * @param name the nested object
     * @return the result
     */
    @NotNull
    public JsonElement flatten(@NotNull final String rule,
                               @NotNull final JsonElement root,
                               @NotNull final String name) {
        if (!root.isJsonObject() || root.getAsJsonObject().get(name) == null
                || !root.getAsJsonObject().get(name).isJsonObject()) {
            return root;
        }
        final JsonObject copy = root.deepCopy().getAsJsonObject();
        final JsonObject nested = copy.remove(name).getAsJsonObject();
        for (final Map.Entry<String, JsonElement> entry : nested.entrySet()) {
            this.replaced(rule, entry.getKey(), copy.get(entry.getKey()), entry.getValue());
            copy.add(entry.getKey(), entry.getValue());
        }
        return copy;
    }

    /**
     * Models {@code copyField}.
     *
     * @param rule   the rule name
     * @param root   the data
     * @param source the source path
     * @param target the target path
     * @return the result
     */
    @NotNull
    public JsonElement copy(@NotNull final String rule,
                            @NotNull final JsonElement root,
                            @NotNull final List<String> source,
                            @NotNull final List<String> target) {
        final JsonElement value = get(root, source);
        if (value == null || !this.accepts(rule, root, target)) {
            return root;
        }
        this.replaced(rule, String.join(".", target), get(root, target), value);
        return set(root, target, value);
    }

    /**
     * Models {@code addFieldAt}.
     *
     * @param rule   the rule name
     * @param root   the data
     * @param target the path
     * @param value  the default
     * @return the result
     */
    @NotNull
    public JsonElement addAt(@NotNull final String rule,
                             @NotNull final JsonElement root,
                             @NotNull final List<String> target,
                             @NotNull final JsonElement value) {
        if (get(root, target) != null || !this.accepts(rule, root, target)) {
            return root;
        }
        return set(root, target, value);
    }

    /**
     * Models {@code renameFieldAt} for a path of at least two segments.
     *
     * @param rule    the rule name
     * @param root    the data
     * @param path    the path of the field
     * @param newName the new name inside the same object
     * @return the result
     */
    @NotNull
    public JsonElement renameAt(@NotNull final String rule,
                                @NotNull final JsonElement root,
                                @NotNull final List<String> path,
                                @NotNull final String newName) {
        final List<String> parentPath = path.subList(0, path.size() - 1);
        final JsonElement parent = get(root, parentPath);
        if (parent == null || !parent.isJsonObject()) {
            return root;
        }
        final JsonElement renamed = this.rename(rule, parent, path.get(path.size() - 1), newName);
        return renamed == parent ? root : set(root, parentPath, renamed);
    }
}
