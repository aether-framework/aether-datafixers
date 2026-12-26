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

package de.splatgames.aether.datafixers.cli.command;

import com.google.common.base.Preconditions;
import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * Reads the input files of the commands.
 *
 * @author Erik Pförtner
 * @see MigrateCommand
 * @see ValidateCommand
 * @since 1.0.0
 */
final class InputFiles {

    /**
     * Largest size of an input file in bytes (100 MB), so that a wrong file does not fill the memory.
     */
    private static final long MAX_SIZE = 100L * 1024 * 1024;

    /**
     * Private constructor to prevent instantiation.
     */
    private InputFiles() {
        // Utility class
    }

    /**
     * Reads a file as UTF-8 text.
     *
     * @param file the file to read, must not be {@code null}
     * @return the text without a byte order mark
     * @throws IOException if the path is a directory, the file is larger than 100 MB,
     *                     or it cannot be read
     */
    @NotNull
    static String read(@NotNull final File file) throws IOException {
        return withoutByteOrderMark(readUnchanged(file));
    }

    /**
     * Removes the byte order mark, which no parser expects.
     *
     * @param content the text of a file, must not be {@code null}
     * @return the text without a byte order mark at the start
     */
    @NotNull
    static String withoutByteOrderMark(@NotNull final String content) {
        Preconditions.checkNotNull(content, "content must not be null");

        return content.startsWith("\uFEFF") ? content.substring(1) : content;
    }

    /**
     * Reads a file as UTF-8 text and keeps every character, so that writing the text gives the same bytes.
     *
     * @param file the file to read, must not be {@code null}
     * @return the text, with the byte order mark if the file has one
     * @throws IOException if the path is a directory, the file is larger than 100 MB, or it
     *                     cannot be read
     */
    @NotNull
    static String readUnchanged(@NotNull final File file) throws IOException {
        Preconditions.checkNotNull(file, "file must not be null");

        if (Files.isDirectory(file.toPath())) {
            throw new IOException("Not a file: " + file);
        }
        if (Files.size(file.toPath()) > MAX_SIZE) {
            throw new IOException("File exceeds maximum size (100MB): " + file);
        }
        return Files.readString(file.toPath(), StandardCharsets.UTF_8);
    }
}
