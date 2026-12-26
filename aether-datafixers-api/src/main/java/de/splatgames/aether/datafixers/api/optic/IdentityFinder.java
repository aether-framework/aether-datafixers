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

import com.google.common.base.Preconditions;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import org.jetbrains.annotations.NotNull;

/**
 * The finder that focuses on the root itself, returned by {@link Finder#identity()}.
 *
 * <p>It is a class of its own so that {@link Finder#then(Finder)} can recognize it and stay neutral: a finder
 * followed by the identity behaves like the finder alone.</p>
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
final class IdentityFinder implements Finder<Object> {

    /**
     * The only instance.
     */
    static final IdentityFinder INSTANCE = new IdentityFinder();

    private IdentityFinder() {
    }

    /**
     * {@inheritDoc}
     *
     * @return {@inheritDoc}
     */
    @NotNull
    @Override
    public String id() {
        return "identity";
    }

    /**
     * {@inheritDoc}
     *
     * @param root {@inheritDoc}
     * @return {@inheritDoc}
     */
    @NotNull
    @Override
    public Dynamic<?> get(@NotNull final Dynamic<?> root) {
        Preconditions.checkNotNull(root, "root must not be null");
        return root;
    }

    /**
     * {@inheritDoc}
     *
     * @param root     {@inheritDoc}
     * @param newValue {@inheritDoc}
     * @return {@inheritDoc}
     */
    @NotNull
    @Override
    public Dynamic<?> set(@NotNull final Dynamic<?> root,
                          @NotNull final Dynamic<?> newValue) {
        Preconditions.checkNotNull(root, "root must not be null");
        Preconditions.checkNotNull(newValue, "newValue must not be null");
        return newValue;
    }
}
