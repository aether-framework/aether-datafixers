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

package de.splatgames.aether.datafixers.codec.yaml.snakeyaml;

import de.splatgames.aether.datafixers.codec.testsupport.Format;
import de.splatgames.aether.datafixers.codec.testsupport.TextFormats;
import de.splatgames.aether.datafixers.codec.testsupport.TreeGen;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.Map;
import java.util.Objects;
import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.fail;

/**
 * Generated dates of SnakeYAML against the documented text: ISO 8601 in UTC, only the day at midnight, otherwise the
 * time with a {@code Z}.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("SnakeYAML dates as text, for generated instants")
class SnakeYamlDatePropertyTest {

    private static final int SEEDS = 1000;

    /** 1600-01-01, after the Gregorian reform, so that the calendar of SnakeYAML and ISO 8601 agree. */
    private static final long FIRST = Instant.parse("1600-01-01T00:00:00Z").toEpochMilli();

    private static final long LAST = Instant.parse("9999-12-31T23:59:59.999Z").toEpochMilli();

    private static final long DAY = 86_400_000L;

    @Test
    @DisplayName("the text of a date is ISO 8601 in UTC and names the same instant")
    void textNamesTheSameInstant() {
        TreeGen.seeds(SEEDS).forEach(seed -> {
            final Instant instant = instant(new SplittableRandom(seed));
            final String text = SnakeYamlOps.INSTANCE.getStringValue(Date.from(instant)).result().orElseThrow();
            final Instant parsed = text.length() == 10
                    ? LocalDate.parse(text).atStartOfDay(ZoneOffset.UTC).toInstant() : Instant.parse(text);
            final boolean midnight = instant.toEpochMilli() % DAY == 0;
            if (!parsed.equals(instant) || midnight != (text.length() == 10) || !text.endsWith("Z") && !midnight) {
                fail("seed " + seed + ": " + instant + " became \"" + text + "\"");
            }
        });
    }

    @Test
    @DisplayName("a date that SnakeYAML reads from that text gives the same text, and converts to it in every format")
    void textIsStableThroughYaml() {
        TreeGen.seeds(SEEDS).forEach(seed -> {
            final Instant instant = instant(new SplittableRandom(seed));
            final String text = SnakeYamlOps.INSTANCE.getStringValue(Date.from(instant)).result().orElseThrow();
            final Object read = SnakeYamlOps.wrap(TextFormats.yaml().load("d: " + text));
            final Object date = ((Map<?, ?>) read).get("d");
            if (!(date instanceof Date)) {
                fail("seed " + seed + ": SnakeYAML read \"" + text + "\" as " + date);
            }
            for (final Format target : Format.values()) {
                final Object converted = target.ops().convertTo(SnakeYamlOps.INSTANCE, read);
                final String back = target.ops().getStringValue(Objects.requireNonNull(target.ops()
                        .get(converted, "d"))).result().orElse("<no text>");
                if (!text.equals(back)) {
                    fail("seed " + seed + ", " + target + ": \"" + text + "\" came back as \"" + back + "\"");
                }
            }
        });
    }

    @NotNull
    private static Instant instant(@NotNull final SplittableRandom random) {
        final long millis = random.nextLong(FIRST, LAST);
        return Instant.ofEpochMilli(switch (random.nextInt(3)) {
            case 0 -> Math.floorDiv(millis, DAY) * DAY;
            case 1 -> Math.floorDiv(millis, 1000L) * 1000L;
            default -> millis;
        });
    }
}
