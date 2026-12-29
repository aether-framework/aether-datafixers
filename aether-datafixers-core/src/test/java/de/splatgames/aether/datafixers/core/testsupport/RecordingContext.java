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

import de.splatgames.aether.datafixers.api.fix.DataFixerContext;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * A context that records every message with its placeholders filled in, so that tests can compare them literally.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
public final class RecordingContext implements DataFixerContext {

    private final List<String> infos = new ArrayList<>();
    private final List<String> warnings = new ArrayList<>();

    @Override
    public void info(@NotNull final String message, @Nullable final Object... args) {
        this.infos.add(fill(message, args));
    }

    @Override
    public void warn(@NotNull final String message, @Nullable final Object... args) {
        this.warnings.add(fill(message, args));
    }

    /**
     * Returns the recorded warnings.
     *
     * @return the warnings in order
     */
    @NotNull
    public List<String> warnings() {
        return this.warnings;
    }

    /**
     * Returns the recorded infos.
     *
     * @return the infos in order
     */
    @NotNull
    public List<String> infos() {
        return this.infos;
    }

    /**
     * Replaces each {@code {}} in order by the next argument.
     *
     * @param message the pattern
     * @param args    the arguments, may be {@code null}
     * @return the filled message
     */
    @NotNull
    public static String fill(@NotNull final String message, @Nullable final Object... args) {
        if (args == null || args.length == 0) {
            return message;
        }
        final StringBuilder out = new StringBuilder();
        int from = 0;
        int next = 0;
        int at = message.indexOf("{}");
        while (at >= 0 && next < args.length) {
            out.append(message, from, at).append(args[next++]);
            from = at + 2;
            at = message.indexOf("{}", from);
        }
        return out.append(message.substring(from)).toString();
    }
}
