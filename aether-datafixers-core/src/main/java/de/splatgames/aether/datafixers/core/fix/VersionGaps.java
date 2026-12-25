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

import com.google.common.base.Preconditions;
import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.api.fix.DataFix;
import de.splatgames.aether.datafixers.api.fix.DataFixerContext;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Reports the parts of a migration that no fix covers.
 *
 * <p>A fix runs only if it lies completely between the version of the data and the target version. If the fixes
 * that run do not lead from the one to the other without a gap, the data may keep its old form. This happens when a fix
 * is missing, when the version of the data lies inside a fix, or when a fix leads past the target version.</p>
 *
 * <p>Two cases are normal and are not reported, because nothing is missing there:</p>
 * <ul>
 *   <li>The type has no fixes at all.</li>
 *   <li>A fix of another type covers the gap, and no fix of the migrated type reaches into it. The version then exists
 *       because other data changed.</li>
 * </ul>
 *
 * @author Erik Pförtner
 * @see DataFixerImpl
 * @since 1.0.0
 */
final class VersionGaps {

    /**
     * Private constructor to prevent instantiation.
     */
    private VersionGaps() {
        // private constructor to prevent instantiation
    }

    /**
     * Writes one warning to the context for each part of the migration that no fix covers.
     *
     * @param registry the registry with all fixes, must not be {@code null}
     * @param type     the type of the migrated data, must not be {@code null}
     * @param from     the version of the data, must not be {@code null}
     * @param to       the target version, must not be {@code null}
     * @param context  the context that receives the warnings, must not be {@code null}
     */
    static void report(@NotNull final DataFixRegistry registry,
                       @NotNull final TypeReference type,
                       @NotNull final DataVersion from,
                       @NotNull final DataVersion to,
                       @NotNull final DataFixerContext context) {
        Preconditions.checkNotNull(registry, "registry must not be null");
        Preconditions.checkNotNull(type, "type must not be null");
        Preconditions.checkNotNull(from, "from must not be null");
        Preconditions.checkNotNull(to, "to must not be null");
        Preconditions.checkNotNull(context, "context must not be null");

        final List<DataFix<?>> fixes = registry.allFixes(type);
        if (fixes.isEmpty()) {
            return;
        }

        final List<DataFix<?>> running = fixes.stream().filter(fix -> runs(fix, from, to)).toList();
        final List<Range> gaps = uncovered(new Range(from, to), running);
        if (gaps.isEmpty()) {
            return;
        }

        final List<DataFix<?>> fixesOfOtherTypes = registry.registeredTypes().stream()
                .filter(other -> !other.equals(type))
                .flatMap(other -> registry.allFixes(other).stream())
                .sorted(Comparator.comparing((DataFix<?> fix) -> fix.fromVersion()))
                .toList();

        for (final Range gap : gaps) {
            final List<DataFix<?>> skipped = fixes.stream()
                    .filter(fix -> !runs(fix, from, to) && gap.overlaps(fix))
                    .toList();
            if (!skipped.isEmpty()) {
                context.warn("Migration of type '{}' from version {} to version {}: no fix ran for the part from "
                                + "version {} to version {}. Skipped, because they do not lie completely between the "
                                + "version of the data and the target version: {}",
                        type.getId(), from.getVersion(), to.getVersion(),
                        gap.from().getVersion(), gap.to().getVersion(), describe(skipped));
                continue;
            }
            for (final Range missing : uncovered(gap, fixesOfOtherTypes)) {
                context.warn("Migration of type '{}' from version {} to version {}: no fix is registered for the part "
                                + "from version {} to version {}. A fix is missing if this type of data changed there",
                        type.getId(), from.getVersion(), to.getVersion(),
                        missing.from().getVersion(), missing.to().getVersion());
            }
        }
    }

    /**
     * Returns whether a fix takes part in a migration.
     *
     * @param fix  the fix to check, must not be {@code null}
     * @param from the version of the data, must not be {@code null}
     * @param to   the target version, must not be {@code null}
     * @return {@code true} if the fix lies completely between the two versions
     */
    private static boolean runs(@NotNull final DataFix<?> fix,
                                @NotNull final DataVersion from,
                                @NotNull final DataVersion to) {
        return fix.fromVersion().compareTo(from) >= 0 && fix.toVersion().compareTo(to) <= 0;
    }

    /**
     * Returns the parts of a range that no fix covers.
     *
     * @param range the range to cover, must not be {@code null}
     * @param fixes the fixes in the order of their start version, must not be {@code null}
     * @return the uncovered parts in ascending order, never {@code null}
     */
    @NotNull
    private static List<Range> uncovered(@NotNull final Range range,
                                         @NotNull final List<DataFix<?>> fixes) {
        final List<Range> result = new ArrayList<>();
        DataVersion reached = range.from();
        for (final DataFix<?> fix : fixes) {
            if (fix.fromVersion().compareTo(range.to()) >= 0) {
                break;
            }
            if (fix.toVersion().compareTo(reached) <= 0) {
                continue;
            }
            if (fix.fromVersion().compareTo(reached) > 0) {
                if (fix.fromVersion().equals(fix.toVersion())) {
                    continue; // leads nowhere, so it does not split a gap
                }
                result.add(new Range(reached, fix.fromVersion()));
            }
            reached = fix.toVersion();
        }
        if (reached.compareTo(range.to()) < 0) {
            result.add(new Range(reached, range.to()));
        }
        return result;
    }

    /**
     * Lists fixes with their names and versions.
     *
     * @param fixes the fixes to list, must not be {@code null}
     * @return the text for the warning, never {@code null}
     */
    @NotNull
    private static String describe(@NotNull final List<DataFix<?>> fixes) {
        return fixes.stream()
                .map(fix -> "'" + fix.name() + "' (" + fix.fromVersion().getVersion()
                        + " -> " + fix.toVersion().getVersion() + ")")
                .collect(Collectors.joining(", "));
    }

    /**
     * A part of the way between two versions.
     *
     * @param from the version where the part starts, must not be {@code null}
     * @param to   the version where the part ends, must not be {@code null}
     */
    private record Range(@NotNull DataVersion from, @NotNull DataVersion to) {

        /**
         * Returns whether a fix leads through a piece of this range.
         *
         * @param fix the fix to check, must not be {@code null}
         * @return {@code true} if the fix and this range have more than a single version in common
         */
        private boolean overlaps(@NotNull final DataFix<?> fix) {
            return fix.fromVersion().compareTo(this.to) < 0 && fix.toVersion().compareTo(this.from) > 0;
        }
    }
}
