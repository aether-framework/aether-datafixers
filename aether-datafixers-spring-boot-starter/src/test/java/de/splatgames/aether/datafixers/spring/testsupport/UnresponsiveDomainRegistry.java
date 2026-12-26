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

import de.splatgames.aether.datafixers.core.AetherDataFixer;
import de.splatgames.aether.datafixers.spring.autoconfigure.DataFixerRegistry;
import org.jetbrains.annotations.NotNull;

import java.util.AbstractMap;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;

/**
 * A {@link DataFixerRegistry} that also lists domains whose fixer cannot report its version.
 *
 * <p>A real registry rejects a {@code null} fixer, and a real {@link AetherDataFixer} always answers
 * {@code currentVersion()}. The actuator classes still guard that call, and report such a domain as {@code DOWN}.
 * This fake reaches that branch. {@link #getAll()} lists the real domains in name order, then the added ones:</p>
 * <ul>
 *   <li>a domain added with {@link #addUnresponsive(String)} has a {@code null} fixer, so asking it for its version
 *       throws a {@link NullPointerException};</li>
 *   <li>a domain added with {@link #addFailing(String, RuntimeException)} has an entry whose {@code getValue()}
 *       throws the given exception, which only reaches code that reads the entry inside its guard.</li>
 * </ul>
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
public final class UnresponsiveDomainRegistry extends DataFixerRegistry {

    private final Map<String, RuntimeException> added = new LinkedHashMap<>();

    /**
     * Adds a domain whose fixer is {@code null}.
     *
     * @param domain the domain name
     * @return this registry
     */
    @NotNull
    public UnresponsiveDomainRegistry addUnresponsive(@NotNull final String domain) {
        this.added.put(Objects.requireNonNull(domain, "domain"), null);
        return this;
    }

    /**
     * Adds a domain whose entry throws the given exception when its fixer is read.
     *
     * @param domain  the domain name
     * @param failure the exception {@code getValue()} of the entry throws
     * @return this registry
     */
    @NotNull
    public UnresponsiveDomainRegistry addFailing(@NotNull final String domain,
                                                 @NotNull final RuntimeException failure) {
        this.added.put(Objects.requireNonNull(domain, "domain"), Objects.requireNonNull(failure, "failure"));
        return this;
    }

    @Override
    @NotNull
    public Map<String, AetherDataFixer> getAll() {
        final Set<Map.Entry<String, AetherDataFixer>> entries = new LinkedHashSet<>();
        for (final Map.Entry<String, AetherDataFixer> real : new TreeMap<>(super.getAll()).entrySet()) {
            entries.add(new AbstractMap.SimpleImmutableEntry<>(real));
        }
        for (final Map.Entry<String, RuntimeException> extra : this.added.entrySet()) {
            entries.add(extra.getValue() == null
                    ? new AbstractMap.SimpleImmutableEntry<>(extra.getKey(), null)
                    : new FailingEntry(extra.getKey(), extra.getValue()));
        }
        final Set<Map.Entry<String, AetherDataFixer>> view = Collections.unmodifiableSet(entries);
        return new AbstractMap<>() {
            @Override
            @NotNull
            public Set<Map.Entry<String, AetherDataFixer>> entrySet() {
                return view;
            }
        };
    }

    /**
     * An entry whose value cannot be read.
     *
     * @param key     the domain name
     * @param failure the exception {@link #getValue()} throws
     * @author Erik Pförtner
     * @since 1.0.0
     */
    private record FailingEntry(@NotNull String key, @NotNull RuntimeException failure)
            implements Map.Entry<String, AetherDataFixer> {

        @Override
        @NotNull
        public String getKey() {
            return this.key;
        }

        @Override
        @NotNull
        public AetherDataFixer getValue() {
            throw this.failure;
        }

        @Override
        @NotNull
        public AetherDataFixer setValue(@NotNull final AetherDataFixer value) {
            throw new UnsupportedOperationException("read-only");
        }
    }
}
