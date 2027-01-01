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
import de.splatgames.aether.datafixers.cli.util.TerminalText;
import org.jetbrains.annotations.NotNull;

import java.nio.charset.CharacterCodingException;
import java.nio.file.AccessDeniedException;
import java.nio.file.FileSystemException;
import java.nio.file.NoSuchFileException;

/**
 * Describes exceptions and errors to the user of the command line.
 *
 * @author Erik Pförtner
 * @see MigrateCommand
 * @see ValidateCommand
 * @since 1.0.0
 */
final class ErrorMessages {

    /**
     * Private constructor to prevent instantiation.
     */
    private ErrorMessages() {
        // Utility class
    }

    /**
     * Returns the text that describes an exception or an error.
     *
     * <p>The message of many file exceptions is only the path, without a word about what is wrong with it. They get
     * a reason here. An {@link OutOfMemoryError} and a {@link StackOverflowError} say what the file needs more
     * of.</p>
     *
     * <p>Paths and messages can hold text from the files, so control characters in the result are written as their
     * codes, see {@link TerminalText}.</p>
     *
     * @param e the exception or error, must not be {@code null}
     * @return its message with a reason, or its class name if it has no message, never {@code null}
     */
    @NotNull
    static String of(@NotNull final Throwable e) {
        Preconditions.checkNotNull(e, "e must not be null");
        return TerminalText.neutralize(describe(e));
    }

    /**
     * Returns the text that describes an exception or an error, as it is.
     *
     * @param e the exception or error
     * @return its message with a reason, or its class name if it has no message
     */
    @NotNull
    private static String describe(@NotNull final Throwable e) {
        if (e instanceof OutOfMemoryError) {
            final String detail = e.getMessage();
            return "Not enough memory to process the file" + (detail != null ? " (" + detail + ")" : "");
        }
        if (e instanceof StackOverflowError) {
            return "The stack of this thread is too small to process the file";
        }

        if (e instanceof FileSystemException problem && problem.getReason() == null) {
            if (e instanceof NoSuchFileException) {
                return "No such file or folder: " + problem.getFile();
            }
            if (e instanceof AccessDeniedException) {
                return "Access denied: " + problem.getFile();
            }
            return e.getClass().getSimpleName() + ": " + problem.getFile();
        }
        if (e instanceof CharacterCodingException) {
            return "The file is not encoded in UTF-8";
        }
        return e.getMessage() != null ? e.getMessage() : e.toString();
    }
}
