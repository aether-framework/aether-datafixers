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

package de.splatgames.aether.datafixers.spring.testsupport;

import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.fix.DataFixer;
import de.splatgames.aether.datafixers.api.fix.DataFixerContext;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * A {@link DataFixer} fake whose answer the test chooses and which records every call.
 *
 * <p>Wrapped in a real {@link de.splatgames.aether.datafixers.core.AetherDataFixer} it lets a test make a migration
 * succeed with a chosen result, fail with a chosen exception or error, or block, and afterwards read which type,
 * versions and context the fixer was called with. By default it answers with its input unchanged.</p>
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
public final class ScriptedDataFixer implements DataFixer {

    private final DataVersion currentVersion;
    private final List<Call> calls = new CopyOnWriteArrayList<>();
    private volatile Answer answer = Call::input;

    /**
     * Creates a fixer that reports the given current version and answers with its input.
     *
     * @param currentVersion the version {@link #currentVersion()} reports
     */
    public ScriptedDataFixer(final int currentVersion) {
        this.currentVersion = new DataVersion(currentVersion);
    }

    /**
     * Makes every following call answer with the given function.
     *
     * @param answer the function that computes the result of a call
     * @return this fixer
     */
    @NotNull
    public ScriptedDataFixer answering(@NotNull final Answer answer) {
        this.answer = Objects.requireNonNull(answer, "answer");
        return this;
    }

    /**
     * Makes every following call return the given dynamic.
     *
     * @param result the result of every call
     * @return this fixer
     */
    @NotNull
    public ScriptedDataFixer returning(@NotNull final Dynamic<?> result) {
        Objects.requireNonNull(result, "result");
        return this.answering(call -> result);
    }

    /**
     * Makes every following call throw the given unchecked exception or error.
     *
     * @param failure a {@link RuntimeException} or an {@link Error}
     * @return this fixer
     */
    @NotNull
    public ScriptedDataFixer failingWith(@NotNull final Throwable failure) {
        Objects.requireNonNull(failure, "failure");
        if (!(failure instanceof RuntimeException) && !(failure instanceof Error)) {
            throw new IllegalArgumentException("failure must be unchecked: " + failure);
        }
        return this.answering(call -> {
            if (failure instanceof RuntimeException runtime) {
                throw runtime;
            }
            throw (Error) failure;
        });
    }

    /**
     * Returns the calls made so far, in order.
     *
     * @return an immutable copy of the recorded calls
     */
    @NotNull
    public List<Call> calls() {
        return List.copyOf(this.calls);
    }

    @Override
    @NotNull
    public DataVersion currentVersion() {
        return this.currentVersion;
    }

    @Override
    @NotNull
    public <T> Dynamic<T> update(@NotNull final TypeReference type,
                                 @NotNull final Dynamic<T> input,
                                 @NotNull final DataVersion from,
                                 @NotNull final DataVersion to) {
        return this.invoke(new Call(type, input, from, to, null));
    }

    @Override
    @NotNull
    public <T> Dynamic<T> update(@NotNull final TypeReference type,
                                 @NotNull final Dynamic<T> input,
                                 @NotNull final DataVersion from,
                                 @NotNull final DataVersion to,
                                 @NotNull final DataFixerContext context) {
        return this.invoke(new Call(type, input, from, to, context));
    }

    @NotNull
    private <T> Dynamic<T> invoke(@NotNull final Call call) {
        this.calls.add(call);
        @SuppressWarnings("unchecked") final Dynamic<T> result = (Dynamic<T>) this.answer.answer(call);
        return result;
    }

    /**
     * Computes the result of one call.
     *
     * @author Erik Pförtner
     * @since 1.0.0
     */
    @FunctionalInterface
    public interface Answer {

        /**
         * Answers one call.
         *
         * @param call the call
         * @return the migrated dynamic
         */
        @NotNull
        Dynamic<?> answer(@NotNull Call call);
    }

    /**
     * One recorded call.
     *
     * @param type    the type reference passed
     * @param input   the dynamic passed
     * @param from    the source version passed
     * @param to      the target version passed
     * @param context the context passed, or {@code null} for the overload without one
     * @author Erik Pförtner
     * @since 1.0.0
     */
    public record Call(@NotNull TypeReference type,
                       @NotNull Dynamic<?> input,
                       @NotNull DataVersion from,
                       @NotNull DataVersion to,
                       @Nullable DataFixerContext context) {
    }
}
