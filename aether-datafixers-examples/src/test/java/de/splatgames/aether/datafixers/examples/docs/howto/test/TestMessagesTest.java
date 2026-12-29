/*
 * Copyright (c) 2026 Splatgames.de Software and Contributors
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

package de.splatgames.aether.datafixers.examples.docs.howto.test;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.gson.JsonElement;
import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.fix.DataFixer;
import de.splatgames.aether.datafixers.codec.json.jackson.JacksonJsonOps;
import de.splatgames.aether.datafixers.core.fix.DataFixerBuilder;
import de.splatgames.aether.datafixers.examples.docs.howto.CheckTheme;
import de.splatgames.aether.datafixers.examples.docs.howto.RenameTheme;
import de.splatgames.aether.datafixers.examples.docs.support.DocsFiles;
import de.splatgames.aether.datafixers.testkit.TestData;
import de.splatgames.aether.datafixers.testkit.assertion.AetherAssertions;
import de.splatgames.aether.datafixers.testkit.harness.DataFixTester;
import de.splatgames.aether.datafixers.testkit.harness.MigrationTester;
import org.assertj.core.api.Assertions;
import org.assertj.core.api.ThrowableAssert;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** The messages quoted on the page about test problems, produced by the mistakes it names. */
class TestMessagesTest {

    private static final Dynamic<JsonElement> OLD = TestData.gson().object()
            .put("colorScheme", "dark").build();
    private static final Dynamic<JsonElement> EXPECTED = TestData.gson().object()
            .put("theme", "dark").build();

    @Test
    void aWrongTypeNameLeavesTheOldData() {
        assertThat(messageOf(() -> migration("Settings").to(2).expectOutput(EXPECTED).verify()))
                .isEqualTo(DocsFiles.text("howto/test/failure-unchanged.txt").stripTrailing());
    }

    @Test
    void aTargetAboveTheCurrentVersionIsRejected() {
        assertThat(messageOf(() -> migration("settings").to(3).verify()))
                .isEqualTo("toVersion must be <= currentVersion");
    }

    @Test
    void numbersCompareByValueButNotWithText() throws Exception {
        var loaded = new Dynamic<>(JacksonJsonOps.INSTANCE,
                new ObjectMapper().readTree("{\"fontSize\":14}"));
        var asText = TestData.jacksonJson().object().put("fontSize", "14").build();

        AetherAssertions.assertThat(loaded)
                .isEqualTo(TestData.jacksonJson().object().put("fontSize", 14L).build())
                .isEqualTo(TestData.jacksonJson().object().put("fontSize", 14.0).build());
        assertThat(messageOf(() -> AetherAssertions.assertThat(asText).isEqualTo(loaded)))
                .isEqualTo(DocsFiles.text("howto/test/failure-text-for-number.txt").stripTrailing());
    }

    @Test
    void verifyWithoutExpectedDataPasses() {
        migration("Settings").to(2).verify();
    }

    @Test
    void theOtherMessages() {
        assertThat(messageOf(() -> TestData.gson().put("theme", "dark")))
                .isEqualTo("Call object() before adding fields");
        assertThat(messageOf(() -> DataFixTester.forFix(new RenameTheme<JsonElement>())
                .withInput(OLD).forType("settings").verify().assertNoWarnings()))
                .isEqualTo("Cannot assert on context. "
                        + "Use recordingContext() when building the tester.");
        assertThat(messageOf(() -> DataFixTester.forFix(new CheckTheme())
                .withInput(TestData.gson().object().put("theme", "solarized").build())
                .forType("settings").failOnWarning().verify()))
                .isEqualTo("Unexpected warning during fix execution: "
                        + "Unknown theme, kept as it is: solarized");
        assertThat(messageOf(() -> AetherAssertions.assertThat(TestData.gson().object()
                .putStrings("recent", "notes.md").build()).atPath("recent.0")))
                .isEqualTo("Path 'recent.0' not found: field '0' does not exist at 'recent'. "
                        + "Available fields: (none)");
    }

    private static MigrationTester<JsonElement> migration(String type) {
        DataFixer fixer = new DataFixerBuilder(new DataVersion(2))
                .addFix(new TypeReference("settings"), new RenameTheme<JsonElement>()).build();
        return MigrationTester.<JsonElement>forFixer(fixer)
                .forType(type).withInput(OLD).from(1);
    }

    private static String messageOf(ThrowableAssert.ThrowingCallable check) {
        return Assertions.catchThrowable(check).getMessage().replace("\r\n", "\n").strip();
    }
}
