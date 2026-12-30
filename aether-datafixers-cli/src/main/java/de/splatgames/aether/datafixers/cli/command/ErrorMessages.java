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

import java.io.IOException;
import java.io.UncheckedIOException;

/**
 * Describes exceptions and errors that one file causes to the user of the command line.
 *
 * @author Erik Pförtner
 * @see MigrateCommand
 * @see ValidateCommand
 * @since 0.5.2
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
     * <p>An {@link OutOfMemoryError} and a {@link StackOverflowError} say what the file needs more of. Any other
     * exception or error gives its message, as the commands printed it before; {@code "null"} if it has none. The
     * message of an {@link IOException} or {@link UncheckedIOException}, which names a file, is neutralized with
     * {@link TerminalText#neutralize(Object)}.</p>
     *
     * @param e the exception or error, must not be {@code null}
     * @return the text, never {@code null}
     */
    @NotNull
    static String of(@NotNull final Throwable e) {
        Preconditions.checkNotNull(e, "e must not be null");

        if (e instanceof OutOfMemoryError) {
            final String detail = e.getMessage();
            return "Not enough memory to process the file" + (detail != null ? " (" + detail + ")" : "");
        }
        if (e instanceof StackOverflowError) {
            return "The stack of this thread is too small to process the file";
        }
        if (e instanceof IOException || e instanceof UncheckedIOException) {
            // The message of an exception about a file holds its name
            return TerminalText.neutralize(e.getMessage());
        }
        return String.valueOf(e.getMessage());
    }
}
