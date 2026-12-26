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

package de.splatgames.aether.datafixers.core.fix;

import de.splatgames.aether.datafixers.api.fix.DataFixerContext;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A simple implementation of {@link DataFixerContext} that logs to {@code System.out} and {@code System.err}.
 *
 * <p>{@code SimpleSystemDataFixerContext} prints information to {@link System#out}
 * and warnings to {@link System#err}. It is the default context used by {@link DataFixerBuilder}.</p>
 *
 * <h2>Output Format</h2>
 * <pre>
 * [INFO] Migrating player data from v1 to v2
 * [WARN] Missing 'health' field, using default
 * </pre>
 *
 * <h2>Usage</h2>
 * <p>This is the default context. For production use with a proper logging framework,
 * implement a custom {@link DataFixerContext} that delegates to your logger.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>This class is thread-safe. The singleton instance can be shared.</p>
 *
 * @author Erik Pförtner
 * @see DataFixerContext
 * @see DataFixerBuilder
 * @since 0.1.0
 */
public final class SimpleSystemDataFixerContext implements DataFixerContext {

    /**
     * The singleton instance.
     */
    public static final SimpleSystemDataFixerContext INSTANCE = new SimpleSystemDataFixerContext();

    /**
     * Private constructor to prevent instantiation.
     */
    private SimpleSystemDataFixerContext() {
        // private constructor to prevent instantiation
    }

    /**
     * Logs an informational message to standard output.
     *
     * @param message the message to log
     * @param args    optional arguments for message formatting
     */
    @Override
    public void info(@NotNull final String message, @Nullable final Object... args) {
        System.out.println("[INFO] " + formatMessage(message, args));
    }

    /**
     * Logs a warning message to the standard error stream.
     *
     * @param message the message to log
     * @param args    optional arguments for message formatting
     */
    @Override
    public void warn(@NotNull final String message, @Nullable final Object... args) {
        System.err.println("[WARN] " + formatMessage(message, args));
    }

    /**
     * Formats a message by replacing '{}' placeholders with the provided arguments.
     *
     * <p>This method performs simple placeholder replacement. Each '{}' in the message
     * is replaced with the corresponding argument from {@code args}. If there are more
     * placeholders than arguments, remaining placeholders are left unchanged. If there
     * are more arguments than placeholders, extra arguments are ignored. An argument is inserted as it is, even if it
     * contains {@code {}} itself.</p>
     *
     * @param message the message template containing '{}' placeholders
     * @param args    the arguments to replace the placeholders
     * @return the formatted message with placeholders replaced by arguments
     */
    @NotNull
    private static String formatMessage(@NotNull final String message, @NotNull final Object[] args) {
        if (args == null || args.length == 0) {
            return message;
        }
        final StringBuilder result = new StringBuilder(message);
        int from = 0;
        for (final Object arg : args) {
            // Search after the inserted text, so that a {} inside an argument stays as it is
            final int idx = result.indexOf("{}", from);
            if (idx < 0) {
                break;
            }
            final String text = String.valueOf(arg);
            result.replace(idx, idx + 2, text);
            from = idx + text.length();
        }
        return result.toString();
    }
}
