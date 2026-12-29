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

package de.splatgames.aether.datafixers.testkit.context;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Fills the {@code {}} placeholders of a log message, as the contexts of this package show it.
 *
 * <p>Each placeholder of the message takes the next argument, from left to right. A placeholder inside an argument
 * stays as it is. Remaining placeholders stay as well, and arguments without a placeholder are ignored.</p>
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
final class Placeholders {

    private Placeholders() {
        // Utility class
    }

    /**
     * Returns the message with its placeholders filled.
     *
     * @param message the message with {@code {}} placeholders, must not be {@code null}
     * @param args    the arguments, may be {@code null} or empty
     * @return the filled message, never {@code null}
     */
    @NotNull
    static String fill(@NotNull final String message, @Nullable final Object[] args) {
        if (args == null || args.length == 0) {
            return message;
        }
        final StringBuilder result = new StringBuilder(message.length() + 16 * args.length);
        int argIndex = 0;
        int copied = 0;
        int index = message.indexOf("{}");
        // Only the placeholders of the message are searched; the text of an argument is never read again
        while (index >= 0 && argIndex < args.length) {
            result.append(message, copied, index).append(args[argIndex++]);
            copied = index + 2;
            index = message.indexOf("{}", copied);
        }
        return result.append(message, copied, message.length()).toString();
    }
}
