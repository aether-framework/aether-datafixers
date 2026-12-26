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
import de.splatgames.aether.datafixers.api.fix.DataFixerContext;
import org.jetbrains.annotations.NotNull;

import java.util.function.Supplier;

/**
 * Carries the warnings of rules to the {@link DataFixerContext} of the running migration.
 *
 * <p>{@link TypeRewriteRule#rewrite} has no parameter for a context. A rule that leaves data unchanged because it has
 * an unexpected shape, or that replaces a value which is then gone, must still say so. It calls {@link #warn(String)},
 * and the message reaches the context that was passed to the migration, and with it the
 * {@link de.splatgames.aether.datafixers.api.diagnostic.MigrationReport#warnings() warnings of the report}.</p>
 *
 * <p>The data fixer binds the context around every fix. Application code only needs {@link #callWith} if it applies a
 * rule itself and wants to receive the warnings. Without a bound context, a warning goes to the
 * {@link System.Logger} with the name of this class, so it is never lost.</p>
 *
 * <h2>Usage Example</h2>
 * <pre>{@code
 * // Inside a custom rule or a transformation function
 * TypeRewriteRule rule = Rules.dynamicTransform("readFontSize", GsonOps.INSTANCE, settings -> {
 *     if (settings.get("fontSize") == null) {
 *         RuleWarnings.warn("readFontSize: the file has no font size");
 *     }
 *     return settings;
 * });
 *
 * // Receive the warnings of a rule that is applied outside of a migration
 * Typed<?> result = RuleWarnings.callWith(context, () -> rule.apply(input));
 * }</pre>
 *
 * <p>A rule warns when it runs. If a surrounding {@link Rules#seq} fails later and drops all changes, the warning was
 * already given.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>The context is bound to the calling thread only. Warnings of code that a rule runs on another thread go to the
 * {@link System.Logger}.</p>
 *
 * @author Erik Pförtner
 * @see DataFixerContext#warn(String, Object...)
 * @see Rules
 * @since 1.0.0
 */
public final class RuleWarnings {

    /**
     * Receives the warnings that are given outside of a migration.
     */
    private static final System.Logger LOGGER = System.getLogger(RuleWarnings.class.getName());

    /**
     * The context of the migration that runs on the current thread; empty outside of a migration.
     */
    private static final ThreadLocal<DataFixerContext> CURRENT = new ThreadLocal<>();

    /**
     * Private constructor to prevent instantiation.
     */
    private RuleWarnings() {
        // private constructor to prevent instantiation
    }

    /**
     * Runs an action and sends all warnings that rules give in the meantime on this thread to the given context.
     *
     * <p>Calls can be nested. The inner context receives the warnings of the inner action, and the outer context is
     * bound again afterwards, also if the action throws.</p>
     *
     * @param context the context that receives the warnings, must not be {@code null}
     * @param action  the action that applies rules, must not be {@code null}
     * @param <R>     the type of the result
     * @return the result of the action
     * @throws NullPointerException if {@code context} or {@code action} is {@code null}
     */
    @NotNull
    public static <R> R callWith(@NotNull final DataFixerContext context,
                                 @NotNull final Supplier<R> action) {
        Preconditions.checkNotNull(context, "context must not be null");
        Preconditions.checkNotNull(action, "action must not be null");

        final DataFixerContext previous = CURRENT.get();
        CURRENT.set(context);
        try {
            return action.get();
        } finally {
            if (previous == null) {
                CURRENT.remove();
            } else {
                CURRENT.set(previous);
            }
        }
    }

    /**
     * Gives a warning to the context of the running migration, or to the {@link System.Logger} if none is running.
     *
     * @param message the complete message, must not be {@code null}
     * @throws NullPointerException if {@code message} is {@code null}
     */
    public static void warn(@NotNull final String message) {
        Preconditions.checkNotNull(message, "message must not be null");

        final DataFixerContext context = CURRENT.get();
        if (context == null) {
            LOGGER.log(System.Logger.Level.WARNING, message);
        } else {
            context.warn(message);
        }
    }
}
