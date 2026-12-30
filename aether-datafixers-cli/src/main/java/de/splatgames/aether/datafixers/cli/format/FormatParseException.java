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

package de.splatgames.aether.datafixers.cli.format;

import com.fasterxml.jackson.core.JsonProcessingException;
import de.splatgames.aether.datafixers.cli.util.TerminalText;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.Serial;

/**
 * Exception thrown when parsing input data fails.
 *
 * @author Erik Pförtner
 * @since 0.3.0
 */
public class FormatParseException extends RuntimeException {

    /**
     * Serial version UID for serialization compatibility.
     */
    @Serial
    private static final long serialVersionUID = -7928320612175804665L;

    /**
     * The longest message of a parser that {@link #describe(Throwable)} passes on: {@value} characters.
     *
     * <p>The message of a parser can quote a token or a line of the file, such as a number with a thousand digits.
     * A longer message keeps its first and last half, so that the reason at the start and the position at the end
     * stay.</p>
     *
     * @since 1.0.0
     */
    public static final int MAX_CAUSE_MESSAGE_LENGTH = 200;

    /**
     * Constructs a new format parse exception with the specified message.
     *
     * @param message the detail message, may be {@code null}
     */
    public FormatParseException(@Nullable final String message) {
        super(message);
    }

    /**
     * Constructs a new format parse exception with the specified message and cause.
     *
     * @param message the detail message, may be {@code null}
     * @param cause   the cause of this exception, may be {@code null}
     */
    public FormatParseException(@Nullable final String message, @Nullable final Throwable cause) {
        super(message, cause);
    }

    /**
     * Returns the message of a parser or writer for a message of the command line, at most
     * {@link #MAX_CAUSE_MESSAGE_LENGTH} characters long plus a note of what was left out. A parser can name content
     * of the file in its message, such as a key, so control characters are written as their codes first, see
     * {@link TerminalText}.
     *
     * @param cause the exception of the parser, must not be {@code null}
     * @return the message, shortened in the middle if it is longer, or the class name if there is none
     */
    @NotNull
    public static String describe(@NotNull final Throwable cause) {
        final String raw = cause instanceof JsonProcessingException jackson
                && jackson.getOriginalMessage() != null && jackson.getLocation() != null
                ? jackson.getOriginalMessage() + " (line " + jackson.getLocation().getLineNr() + ", column "
                + jackson.getLocation().getColumnNr() + ")"
                : cause.getMessage();
        if (raw == null) {
            return cause.getClass().getSimpleName();
        }
        final String message = TerminalText.neutralize(raw);
        if (message.length() <= MAX_CAUSE_MESSAGE_LENGTH) {
            return message;
        }
        int head = MAX_CAUSE_MESSAGE_LENGTH / 2;
        if (Character.isHighSurrogate(message.charAt(head - 1))) {
            head--;
        }
        int tail = message.length() - MAX_CAUSE_MESSAGE_LENGTH / 2;
        if (Character.isLowSurrogate(message.charAt(tail))) {
            tail++;
        }
        return message.substring(0, head) + " ... (" + (tail - head) + " characters left out) ... "
                + message.substring(tail);
    }
}
