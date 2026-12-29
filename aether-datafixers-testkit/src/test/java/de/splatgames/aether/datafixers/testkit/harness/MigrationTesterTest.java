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

package de.splatgames.aether.datafixers.testkit.harness;

import com.google.gson.JsonElement;
import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.fix.DataFix;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.core.fix.DataFixerBuilder;
import de.splatgames.aether.datafixers.testkit.TestData;
import de.splatgames.aether.datafixers.testkit.factory.QuickFix;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static de.splatgames.aether.datafixers.testkit.assertion.AetherAssertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("MigrationTester")
class MigrationTesterTest {

    private static final TypeReference PLAYER = new TypeReference("player");

    private static final DataFix<JsonElement> RENAME = QuickFix.renameField(
            GsonOps.INSTANCE, "rename_name", 1, 2, "playerName", "name");
    private static final DataFix<JsonElement> ADD = QuickFix.addIntField(
            GsonOps.INSTANCE, "add_score", 2, 3, "score", 0);

    private static Dynamic<JsonElement> input() {
        return TestData.gson().object().put("playerName", "Alice").build();
    }

    private static Dynamic<JsonElement> output() {
        return TestData.gson().object().put("name", "Alice").put("score", 0).build();
    }

    @Test
    @DisplayName("withFixes() runs the given fixes up to the highest version")
    void withFixesRunsTheFixes() {
        MigrationTester.<JsonElement>withFixes(setup -> setup.addFix(PLAYER, RENAME).addFix("player", ADD))
                .forType(PLAYER)
                .withInput(input())
                .from(1).to(3)
                .expectOutput(output())
                .verify();
    }

    @Test
    @DisplayName("withFixes() accepts a setup without fixes")
    void withFixesWithoutFixes() {
        assertThat(MigrationTester.<JsonElement>withFixes(setup -> {
        }).forType("player").withInput(input()).from(0).to(0).migrate()).hasStringField("playerName", "Alice");
    }

    @Test
    @DisplayName("withFixes() rejects null")
    void withFixesRejectsNull() {
        assertThatThrownBy(() -> MigrationTester.withFixes(null)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> MigrationTester.withFixes(setup -> setup.addFix(PLAYER, null)))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    @DisplayName("forFixer() runs the given fixer")
    void forFixerRunsTheFixer() {
        final Dynamic<?> result = MigrationTester.<JsonElement>forFixer(
                        new DataFixerBuilder(new DataVersion(3)).addFix(PLAYER, RENAME).addFix(PLAYER, ADD).build())
                .forType(PLAYER)
                .withInput(input())
                .from(1).to(2)
                .migrate();

        assertThat(result).hasStringField("name", "Alice").doesNotHaveField("score");
    }
}
