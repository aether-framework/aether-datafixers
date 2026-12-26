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

package de.splatgames.aether.datafixers.cli.util;

import com.google.common.base.Preconditions;
import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.List;

/**
 * Utility class for writing the data version into migrated data.
 *
 * <p>This is the counterpart of {@link VersionExtractor} and understands the same field
 * paths, such as {@code "dataVersion"} or {@code "meta.version"}. The input is never
 * modified; every method returns the changed data.</p>
 *
 * <p>The version keeps the form in which the data stores it: a string stays a string,
 * everything else is written as an integer. Formats such as XML know no numbers, so
 * there the version is always a string.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>This class is stateless and thread-safe.</p>
 *
 * @author Erik Pförtner
 * @see VersionExtractor
 * @since 1.0.0
 */
public final class VersionWriter {

    /**
     * Private constructor to prevent instantiation.
     */
    private VersionWriter() {
        // Utility class
    }

    /**
     * Writes the version into the field, and creates the field if it is missing.
     *
     * <p>Objects on the way to the field are created as well.</p>
     *
     * @param <T>       the underlying data representation type
     * @param data      the data to write into, must not be {@code null}
     * @param fieldPath the dot-separated path of the version field, must not be {@code null}
     * @param version   the version to write, must not be {@code null}
     * @param asString  whether a field that has to be created holds a string instead of
     *                  an integer; an existing field keeps its form
     * @return the data with the version, never {@code null}
     * @throws IllegalArgumentException if the path is not valid for {@link VersionExtractor},
     *                                  if it leads through a value that is not an object, or
     *                                  if the field holds an object or a list
     */
    @NotNull
    public static <T> Dynamic<T> write(@NotNull final Dynamic<T> data,
                                       @NotNull final String fieldPath,
                                       @NotNull final DataVersion version,
                                       final boolean asString) {
        Preconditions.checkNotNull(data, "data must not be null");
        Preconditions.checkNotNull(fieldPath, "fieldPath must not be null");
        Preconditions.checkNotNull(version, "version must not be null");
        VersionExtractor.checkPath(fieldPath);

        return write(data, fieldPath, Arrays.asList(fieldPath.split("\\.")), version.getVersion(), asString);
    }

    /**
     * Writes the version into the field if the data has this field.
     *
     * @param <T>       the underlying data representation type
     * @param data      the data to write into, must not be {@code null}
     * @param fieldPath the dot-separated path of the version field, must not be {@code null}
     * @param version   the version to write, must not be {@code null}
     * @return the data with the version, or the data unchanged if it has no such field,
     *         never {@code null}
     * @throws IllegalArgumentException if the path is not valid for {@link VersionExtractor},
     *                                  or if the field holds an object or a list
     */
    @NotNull
    public static <T> Dynamic<T> writeIfPresent(@NotNull final Dynamic<T> data,
                                                @NotNull final String fieldPath,
                                                @NotNull final DataVersion version) {
        Preconditions.checkNotNull(data, "data must not be null");
        Preconditions.checkNotNull(fieldPath, "fieldPath must not be null");
        Preconditions.checkNotNull(version, "version must not be null");
        VersionExtractor.checkPath(fieldPath);

        Dynamic<T> parent = data;
        final String[] parts = fieldPath.split("\\.");
        for (int i = 0; i < parts.length; i++) {
            if (!parent.isMap() || !parent.has(parts[i])) {
                return data;
            }
            if (i < parts.length - 1) {
                parent = parent.get(parts[i]);
                if (parent == null) {
                    return data;
                }
            }
        }
        return write(data, fieldPath, version, false);
    }

    /**
     * Writes the version below one object of the path.
     *
     * @param <T>       the underlying data representation type
     * @param parent    the value that has to hold the first of the remaining fields
     * @param fieldPath the whole path, for the message of an error
     * @param parts     the remaining field names, not empty
     * @param version   the version to write
     * @param asString  whether a new field holds a string
     * @return the changed copy of {@code parent}
     */
    @NotNull
    private static <T> Dynamic<T> write(@NotNull final Dynamic<T> parent,
                                        @NotNull final String fieldPath,
                                        @NotNull final List<String> parts,
                                        final int version,
                                        final boolean asString) {
        if (!parent.isMap()) {
            throw new IllegalArgumentException("Cannot write the version to " + fieldPath
                    + ": the migrated data has no object there");
        }
        final String name = parts.get(0);
        final Dynamic<T> current = parent.get(name);
        if (parts.size() > 1) {
            return parent.set(name, write(current != null ? current : parent.emptyMap(),
                    fieldPath, parts.subList(1, parts.size()), version, asString));
        }
        if (current != null && (current.isMap() || current.isList())) {
            throw new IllegalArgumentException("Cannot write the version to " + fieldPath
                    + ": the field holds an object or a list");
        }
        return parent.set(name, isText(current, asString)
                ? parent.createString(Integer.toString(version))
                : parent.createInt(version));
    }

    /**
     * Tells whether the version is written as a string.
     *
     * @param current  the present value of the field, or {@code null} if there is none
     * @param asString the answer for a field without a value
     * @return {@code true} for a string, {@code false} for an integer
     */
    private static boolean isText(@Nullable final Dynamic<?> current, final boolean asString) {
        return current != null ? current.isString() : asString;
    }
}
