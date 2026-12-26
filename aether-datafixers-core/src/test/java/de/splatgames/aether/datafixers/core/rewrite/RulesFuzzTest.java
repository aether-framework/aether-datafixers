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


package de.splatgames.aether.datafixers.core.rewrite;

import com.code_intelligence.jazzer.api.FuzzedDataProvider;
import com.code_intelligence.jazzer.junit.FuzzTest;
import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.api.rewrite.Rules;
import de.splatgames.aether.datafixers.api.rewrite.TypeRewriteRule;
import de.splatgames.aether.datafixers.core.testsupport.RuleHarness;
import de.splatgames.aether.datafixers.core.testsupport.RuleHarness.Outcome;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;

import java.util.List;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Feeds the path and field rules with random JSON and random paths. A rule never throws for data, it always matches,
 * and Gson and Jackson give the same result and the same warnings.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("Rules with random data and paths")
class RulesFuzzTest {

    /**
     * The deepest nesting fed to the rules; deeper input is skipped.
     */
    private static final int MAX_DEPTH = 30;

    @Nullable
    private static JsonElement parse(@NotNull final String text) {
        int depth = 0;
        for (int i = 0; i < text.length(); i++) {
            final char c = text.charAt(i);
            if (c == '[' || c == '{') {
                depth++;
                if (depth > MAX_DEPTH) {
                    return null;
                }
            } else if (c == ']' || c == '}') {
                depth--;
            }
        }
        try {
            final JsonElement element = JsonParser.parseString(text);
            // Only data both libraries read alike: compare the texts they write
            final String gson = element.toString();
            return gson.equals(RuleHarness.canonical(RuleHarness.toJackson(element).toString())) ? element : null;
        } catch (final JsonParseException | IllegalStateException | StackOverflowError e) {
            return null;
        }
    }

    @NotNull
    private static Function<DynamicOps<Object>, TypeRewriteRule> rule(final int kind, @NotNull final String a,
                                                                     @NotNull final String b,
                                                                     @NotNull final JsonElement value) {
        return switch (kind) {
            case 0 -> ops -> Rules.moveField(ops, a, b);
            case 1 -> ops -> Rules.copyField(ops, a, b);
            case 2 -> ops -> Rules.renameFieldAt(ops, a, b.replace('.', '_'));
            case 3 -> ops -> Rules.removeFieldAt(ops, a);
            case 4 -> ops -> Rules.addFieldAt(ops, a, RuleHarness.value(ops, value));
            case 5 -> ops -> Rules.transformFieldAt(ops, a, d -> d);
            case 6 -> ops -> Rules.groupFields(ops, a, b);
            case 7 -> ops -> Rules.flattenField(ops, a);
            case 8 -> ops -> Rules.renameField(ops, a, b);
            default -> ops -> Rules.setField(ops, a, RuleHarness.value(ops, value));
        };
    }

    @FuzzTest(maxDuration = "30s")
    void rulesAgreeOnAnyData(@NotNull final FuzzedDataProvider data) {
        final int kind = data.consumeInt(0, 9);
        final String a = data.consumeString(12);
        final String b = data.consumeString(12);
        final JsonElement value = parse(data.consumeString(40));
        final JsonElement input = parse(data.consumeRemainingAsString());
        if (input == null || value == null) {
            return;
        }
        final Function<DynamicOps<Object>, TypeRewriteRule> factory;
        try {
            factory = rule(kind, a, b, value);
            factory.apply(RuleHarness.gsonOps());
        } catch (final IllegalArgumentException emptySegment) {
            assertThat(emptySegment).hasMessageContaining("empty segment");
            return;
        }

        final List<Outcome> outcomes = RuleHarness.both(factory, input);

        assertThat(outcomes.get(0).matched()).isTrue();
        assertThat(outcomes.get(1)).isEqualTo(outcomes.get(0));
    }
}
