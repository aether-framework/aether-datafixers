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

package de.splatgames.aether.datafixers.spring.autoconfigure;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.common.base.Preconditions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.NoUniqueBeanDefinitionException;
import org.springframework.beans.factory.ObjectProvider;

import java.util.List;
import java.util.function.Predicate;

/**
 * Finds the Jackson mapper bean of an application that belongs to a format.
 *
 * <p>The mappers of all formats are subclasses of {@link ObjectMapper}, so the class alone does not tell whether a bean
 * is for JSON.</p>
 *
 * @author Erik Pförtner
 * @see DynamicOpsAutoConfiguration
 * @since 1.0.0
 */
final class JacksonMappers {

    /**
     * The logger for the choice between several mappers.
     */
    private static final Logger LOG = LoggerFactory.getLogger(JacksonMappers.class);

    /**
     * Private constructor, this class has only static methods.
     */
    private JacksonMappers() {
        // Static methods only
    }

    /**
     * Returns the mapper bean for a format.
     *
     * <p>The bean that Spring would inject comes first. If there is none, or if it is for another format, the only bean
     * for the format is used.</p>
     *
     * @param mappers the mapper beans, must not be {@code null}
     * @param usable  tells whether a mapper is for the format, must not be {@code null}
     * @param format  the name of the format for the warning, must not be {@code null}
     * @param <M>     the class of the mapper
     * @return the mapper, or {@code null} if there is none or several without a primary one
     */
    @Nullable
    static <M extends ObjectMapper> M find(@NotNull final ObjectProvider<M> mappers,
                                           @NotNull final Predicate<ObjectMapper> usable,
                                           @NotNull final String format) {
        Preconditions.checkNotNull(mappers, "mappers must not be null");
        Preconditions.checkNotNull(usable, "usable must not be null");
        Preconditions.checkNotNull(format, "format must not be null");
        final M injected = injected(mappers);
        if (injected != null && usable.test(injected)) {
            return injected;
        }
        final List<M> candidates = mappers.stream().filter(usable).toList();
        if (candidates.size() > 1) {
            LOG.warn("Found {} Jackson mapper beans for {} without a primary one. The ops bean for {} uses its default "
                    + "mapper. Mark one of the beans with @Primary to use it.", candidates.size(), format, format);
        }
        return candidates.size() == 1 ? candidates.get(0) : null;
    }

    /**
     * Returns the bean that Spring would inject.
     *
     * @param mappers the mapper beans, must not be {@code null}
     * @param <M>     the class of the mapper
     * @return the bean, or {@code null} if there is none or Spring cannot decide
     */
    @Nullable
    private static <M extends ObjectMapper> M injected(@NotNull final ObjectProvider<M> mappers) {
        try {
            return mappers.getIfUnique();
        } catch (final NoUniqueBeanDefinitionException e) {
            // Several primary beans, for example one for JSON and one for YAML
            return null;
        }
    }

    /**
     * Checks whether a mapper reads and writes JSON.
     *
     * <p>The factories of other formats have a format name of their own. A subclass of {@link JsonFactory} without a
     * name is a customized factory for JSON.</p>
     *
     * @param mapper the mapper, must not be {@code null}
     * @return {@code true} if the mapper is for JSON
     */
    static boolean isJson(@NotNull final ObjectMapper mapper) {
        Preconditions.checkNotNull(mapper, "mapper must not be null");
        final String format = mapper.getFactory().getFormatName();
        return format == null || JsonFactory.FORMAT_NAME_JSON.equals(format);
    }
}
