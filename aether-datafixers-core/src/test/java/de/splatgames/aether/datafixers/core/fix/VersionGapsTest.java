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

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.fix.DataFix;
import de.splatgames.aether.datafixers.api.fix.DataFixer;
import de.splatgames.aether.datafixers.api.fix.DataFixerContext;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.core.testsupport.RecordingContext;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The warnings about versions without a fix, for the situations the documentation describes, with their literal text.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("Warnings about versions without a fix")
class VersionGapsTest {

    private static final TypeReference SETTINGS = new TypeReference("settings");
    private static final TypeReference OTHER = new TypeReference("other");

    /**
     * A fix that changes nothing.
     */
    private record Step(@NotNull String name, @NotNull DataVersion fromVersion, @NotNull DataVersion toVersion)
            implements DataFix<JsonElement> {

        Step(@NotNull final String name, final int from, final int to) {
            this(name, new DataVersion(from), new DataVersion(to));
        }

        @NotNull
        @Override
        public Dynamic<JsonElement> apply(@NotNull final TypeReference type, @NotNull final Dynamic<JsonElement> input,
                                          @NotNull final DataFixerContext context) {
            return input;
        }
    }

    @NotNull
    private static List<String> warnings(@NotNull final DataFixer fixer, final int from, final int to) {
        final RecordingContext context = new RecordingContext();
        fixer.update(SETTINGS, new Dynamic<>(GsonOps.INSTANCE, new JsonObject()), new DataVersion(from),
                new DataVersion(to), context);
        return context.warnings();
    }

    @Test
    @DisplayName("fixes for 1 to 2 and 3 to 4 leave the part from 2 to 3 without a fix")
    void holeInTheChain() {
        final DataFixer fixer = new DataFixerBuilder(new DataVersion(4))
                .addFix(SETTINGS, new Step("a", 1, 2)).addFix(SETTINGS, new Step("b", 3, 4)).build();

        assertThat(warnings(fixer, 1, 4)).containsExactly("Migration of type 'settings' from version 1 to version 4: "
                + "no fix is registered for the part from version 2 to version 3. A fix is missing if this type of data "
                + "changed there");
    }

    @Test
    @DisplayName("a fix that starts before the data version is named as skipped")
    void fixStartsBeforeTheData() {
        final DataFixer fixer = new DataFixerBuilder(new DataVersion(30))
                .addFix(SETTINGS, new Step("rename-color-scheme", 10, 20))
                .addFix(SETTINGS, new Step("group-window", 20, 30)).build();

        assertThat(warnings(fixer, 15, 30)).containsExactly("Migration of type 'settings' from version 15 to version "
                + "30: no fix ran for the part from version 15 to version 20. Skipped, because they do not lie "
                + "completely between the version of the data and the target version: 'rename-color-scheme' (10 -> 20)");
    }

    @Test
    @DisplayName("a fix that ends after the target is named as skipped")
    void fixEndsAfterTheTarget() {
        final DataFixer fixer = new DataFixerBuilder(new DataVersion(3))
                .addFix(SETTINGS, new Step("long", 1, 3)).build();

        assertThat(warnings(fixer, 1, 2)).containsExactly("Migration of type 'settings' from version 1 to version 2: "
                + "no fix ran for the part from version 1 to version 2. Skipped, because they do not lie completely "
                + "between the version of the data and the target version: 'long' (1 -> 3)");
    }

    @Test
    @DisplayName("no warning for a type without any fix, or for a part that only fixes of other types cover")
    void noWarning() {
        final DataFixer fixer = new DataFixerBuilder(new DataVersion(4))
                .addFix(SETTINGS, new Step("a", 1, 2)).addFix(SETTINGS, new Step("b", 3, 4))
                .addFix(OTHER, new Step("o", 2, 3)).build();
        final RecordingContext context = new RecordingContext();

        fixer.update(new TypeReference("Settings"), new Dynamic<>(GsonOps.INSTANCE, new JsonObject()),
                new DataVersion(1), new DataVersion(4), context);

        assertThat(context.warnings()).isEmpty();
        assertThat(warnings(fixer, 1, 4)).isEmpty();
    }

    @Test
    @DisplayName("an unbroken chain and a call between two of its versions give no warning")
    void unbrokenChain() {
        final DataFixer fixer = new DataFixerBuilder(new DataVersion(4))
                .addFix(SETTINGS, new Step("a", 1, 2)).addFix(SETTINGS, new Step("b", 2, 3))
                .addFix(SETTINGS, new Step("c", 3, 4)).build();

        assertThat(warnings(fixer, 1, 4)).isEmpty();
        assertThat(warnings(fixer, 2, 3)).isEmpty();
        assertThat(warnings(fixer, 4, 4)).isEmpty();
    }

    @Test
    @DisplayName("a part before the first fix and after the last one are both reported, in order")
    void gapsAtBothEnds() {
        final DataFixer fixer = new DataFixerBuilder(new DataVersion(9))
                .addFix(SETTINGS, new Step("middle", 3, 5)).build();

        assertThat(warnings(fixer, 1, 9)).containsExactly(
                "Migration of type 'settings' from version 1 to version 9: no fix is registered for the part from "
                        + "version 1 to version 3. A fix is missing if this type of data changed there",
                "Migration of type 'settings' from version 1 to version 9: no fix is registered for the part from "
                        + "version 5 to version 9. A fix is missing if this type of data changed there");
    }
}
