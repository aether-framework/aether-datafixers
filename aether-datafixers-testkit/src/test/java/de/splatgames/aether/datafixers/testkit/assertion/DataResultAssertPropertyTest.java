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

package de.splatgames.aether.datafixers.testkit.assertion;

import de.splatgames.aether.datafixers.api.result.DataResult;
import de.splatgames.aether.datafixers.testkit.testsupport.Tree;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.List;
import java.util.SplittableRandom;
import java.util.regex.Pattern;
import java.util.stream.LongStream;

import static de.splatgames.aether.datafixers.testkit.assertion.AetherAssertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Checks every {@link DataResultAssert} check against its documentation on generated results: each passes exactly for
 * the results the documentation names and fails with its documented message otherwise. Error messages contain
 * format characters, regular expression characters, line breaks and characters outside ASCII.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("DataResultAssert on generated results")
class DataResultAssertPropertyTest {

    private static final List<String> MESSAGES = List.of(
            "Not a number: \"x\"", "100% wrong %s %n %d", "a.b*c+[d]", "line one\nline two", "größe 名前 😀", "",
            "Field 'name' is required", "\\Q\\E$^");

    @NotNull
    static LongStream seeds() {
        return Tree.seeds(300);
    }

    private static void passes(@NotNull final String what, @NotNull final Executable check) {
        assertThatCode(check::execute).as(what).doesNotThrowAnyException();
    }

    private static void fails(@NotNull final String what, @NotNull final Executable check,
                              @NotNull final String message) {
        assertThatThrownBy(check::execute).as(what).isInstanceOf(AssertionError.class).hasMessage(message);
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("each check of a success passes or fails as documented")
    void successChecks(final long seed) {
        final SplittableRandom random = new SplittableRandom(seed);
        final String value = MESSAGES.get(random.nextInt(MESSAGES.size())) + random.nextInt(100);
        final DataResult<String> result = DataResult.success(value);
        final String what = "seed " + seed + ": success " + value;

        passes(what, () -> assertThat(result).isSuccess().hasValue(value).hasNoPartialResult()
                .hasValueSatisfying(actual -> org.assertj.core.api.Assertions.assertThat(actual).isEqualTo(value)));
        passes(what, () -> assertThat(result).extractingValue().isEqualTo(value));
        fails(what, () -> assertThat(result).isError(), "Expected error but was success with value: " + value);
        fails(what, () -> assertThat(result).hasValue(value + "!"),
                String.format("Expected value:%n  %s!%nbut was:%n  %s", value, value));
        fails(what, () -> assertThat(result).hasPartialResult(), "Expected partial result but none was present");
        fails(what, () -> assertThat(result).hasErrorMessage("x"),
                "Expected error but was success with value: " + value);
        fails(what, () -> assertThat(result).hasErrorMessageContaining(""),
                "Expected error but was success with value: " + value);
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("each check of an error passes or fails as documented")
    void errorChecks(final long seed) {
        final SplittableRandom random = new SplittableRandom(seed);
        final String message = MESSAGES.get(random.nextInt(MESSAGES.size()));
        @Nullable final Integer partial = random.nextBoolean() ? random.nextInt(-5, 5) : null;
        final DataResult<Integer> result = partial == null
                ? DataResult.error(message)
                : DataResult.error(message, partial);
        final String what = "seed " + seed + ": error \"" + message + "\", partial " + partial;
        final int cut = message.isEmpty() ? 0 : random.nextInt(message.length() + 1);

        passes(what, () -> assertThat(result).isError().hasErrorMessage(message)
                .hasErrorMessageStartingWith(message.substring(0, cut))
                .hasErrorMessageEndingWith(message.substring(cut))
                .hasErrorMessageContaining(message.substring(cut / 2, cut))
                .hasErrorMessageMatching(Pattern.quote(message)));
        passes(what, () -> assertThat(result).extractingError().isEqualTo(message));
        fails(what, () -> assertThat(result).isSuccess(), "Expected success but was error: " + message);
        fails(what, () -> assertThat(result).hasValue(1), "Expected success but was error: " + message);
        fails(what, () -> assertThat(result).hasErrorMessage(message + "?"),
                String.format("Expected error message:%n  \"%s?\"%nbut was:%n  \"%s\"", message, message));
        fails(what, () -> assertThat(result).hasErrorMessageContaining("§missing§"),
                "Expected error message to contain \"§missing§\" but was: \"" + message + "\"");
        fails(what, () -> assertThat(result).hasErrorMessageStartingWith("§" + message),
                "Expected error message to start with \"§" + message + "\" but was: \"" + message + "\"");
        fails(what, () -> assertThat(result).hasErrorMessageEndingWith(message + "§"),
                "Expected error message to end with \"" + message + "§\" but was: \"" + message + "\"");
        fails(what, () -> assertThat(result).hasErrorMessageMatching("§.*"),
                "Expected error message to match pattern \"§.*\" but was: \"" + message + "\"");
        if (partial == null) {
            passes(what, () -> assertThat(result).hasNoPartialResult());
            fails(what, () -> assertThat(result).hasPartialResult(), "Expected partial result but none was present");
            fails(what, () -> assertThat(result).hasPartialValue(0), "Expected partial result but none was present");
        } else {
            passes(what, () -> assertThat(result).hasPartialResult().hasPartialValue(partial));
            passes(what, () -> assertThat(result).extractingPartial().isEqualTo(partial));
            fails(what, () -> assertThat(result).hasNoPartialResult(), "Expected no partial result but found: " + partial);
            fails(what, () -> assertThat(result).hasPartialValue(partial + 100),
                    String.format("Expected partial value:%n  %d%nbut was:%n  %d", partial + 100, partial));
        }
    }
}
