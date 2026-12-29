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

package de.splatgames.aether.datafixers.schematools.introspection;
import com.google.common.base.Preconditions;
import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.api.codec.Codec;
import de.splatgames.aether.datafixers.api.type.Type;
import org.jetbrains.annotations.NotNull;

import java.util.Set;
import java.util.TreeSet;

/**
 * The type of the tag field of a tagged choice: a string with a fixed set of values.
 *
 * <p>The values are a part of the reference and of the description, so an added, removed, or renamed tag shows up as
 * a changed type of the tag field.</p>
 *
 * @author Erik Pförtner
 * @see TypeIntrospector
 * @since 1.0.0
 */
final class TagType implements Type<String> {

    /**
     * The reference, for example {@code one of [cow, zombie]}.
     */
    private final TypeReference ref;

    /**
     * Creates the type for the tags of a choice.
     *
     * @param tags the possible values, must not be {@code null}
     */
    TagType(@NotNull final Set<String> tags) {
        Preconditions.checkNotNull(tags, "tags must not be null");
        // The choices are held in a map without a defined order
        this.ref = new TypeReference("one of " + new TreeSet<>(tags));
    }

    /**
     * {@inheritDoc}
     *
     * @return {@inheritDoc}
     */
    @NotNull
    @Override
    public TypeReference reference() {
        return this.ref;
    }

    /**
     * {@inheritDoc}
     *
     * @return the codec for strings, which does not check the value against the tags
     */
    @NotNull
    @Override
    public Codec<String> codec() {
        return Type.STRING.codec();
    }

    /**
     * {@inheritDoc}
     *
     * @return the tags in alphabetical order, for example {@code one of [cow, zombie]}
     */
    @NotNull
    @Override
    public String describe() {
        return this.ref.getId();
    }
}
