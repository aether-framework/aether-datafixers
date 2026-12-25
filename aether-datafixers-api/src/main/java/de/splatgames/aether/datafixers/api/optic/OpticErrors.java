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

package de.splatgames.aether.datafixers.api.optic;

import org.jetbrains.annotations.NotNull;

/**
 * Builds the exceptions that all optics have in common.
 *
 * @since 1.0.0
 */
final class OpticErrors {

    /**
     * Private constructor to prevent instantiation.
     */
    private OpticErrors() {
        // private constructor to prevent instantiation
    }

    /**
     * Creates the exception for two optics that do not compose.
     *
     * @param first  the optic whose {@code compose} was called, must not be {@code null}
     * @param second the optic that was passed to it, must not be {@code null}
     * @return an exception that names the kind and the id of both optics, never {@code null}
     */
    @NotNull
    static UnsupportedOperationException cannotCompose(@NotNull final Optic<?, ?, ?, ?> first,
                                                       @NotNull final Optic<?, ?, ?, ?> second) {
        return new UnsupportedOperationException("Cannot compose " + describe(first) + " with " + describe(second));
    }

    /**
     * Names the kind and the id of an optic. The class name does not help, because most optics are anonymous classes.
     *
     * @param optic the optic to describe, must not be {@code null}
     * @return the description, for example {@code Lens 'person.name'}, never {@code null}
     */
    @NotNull
    private static String describe(@NotNull final Optic<?, ?, ?, ?> optic) {
        final String kind;
        if (optic instanceof Iso) {
            // An iso is also a lens and a prism
            kind = "Iso";
        } else if (optic instanceof Lens) {
            kind = "Lens";
        } else if (optic instanceof Prism) {
            kind = "Prism";
        } else if (optic instanceof Affine) {
            kind = "Affine";
        } else if (optic instanceof Traversal) {
            kind = "Traversal";
        } else {
            kind = "Optic";
        }
        return kind + " '" + optic.id() + "'";
    }
}
