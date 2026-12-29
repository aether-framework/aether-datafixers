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

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests for {@link SimpleSystemDataFixerContext}, the default context: infos go to the standard output, warnings to
 * the standard error output, each with its prefix, and every {@code {}} takes the next argument.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("SimpleSystemDataFixerContext")
class SimpleSystemDataFixerContextTest {

    /**
     * Runs an action with both standard streams captured and returns what it printed, output first.
     */
    @NotNull
    private static String[] captured(@NotNull final Runnable action) {
        final PrintStream out = System.out;
        final PrintStream err = System.err;
        final ByteArrayOutputStream outBytes = new ByteArrayOutputStream();
        final ByteArrayOutputStream errBytes = new ByteArrayOutputStream();
        try {
            System.setOut(new PrintStream(outBytes, true, StandardCharsets.UTF_8));
            System.setErr(new PrintStream(errBytes, true, StandardCharsets.UTF_8));
            action.run();
        } finally {
            System.setOut(out);
            System.setErr(err);
        }
        return new String[]{outBytes.toString(StandardCharsets.UTF_8), errBytes.toString(StandardCharsets.UTF_8)};
    }

    @Test
    @DisplayName("an info goes to the standard output with the prefix [INFO]")
    void infoGoesToStandardOutput() {
        final String[] printed = captured(() -> SimpleSystemDataFixerContext.INSTANCE.info("ran {}", "f"));

        assertThat(printed[0]).isEqualTo("[INFO] ran f" + System.lineSeparator());
        assertThat(printed[1]).isEmpty();
    }

    @Test
    @DisplayName("a warning goes to the standard error output with the prefix [WARN]")
    void warningGoesToStandardError() {
        final String[] printed = captured(() -> SimpleSystemDataFixerContext.INSTANCE.warn("gap {} to {}", 2, 3));

        assertThat(printed[0]).isEmpty();
        assertThat(printed[1]).isEqualTo("[WARN] gap 2 to 3" + System.lineSeparator());
    }

    @ParameterizedTest(name = "{0} with {1}, {2}")
    @CsvSource(delimiter = '|', value = {
        "fix {} and {}|a{}b|c|fix a{}b and c",
        "fix {} and {}|{}|{}|fix {} and {}",
        "{}{}|x|y|xy",
        "no placeholder|x|y|no placeholder",
        "only {}|x|y|only x",
        "{} {} {}|x|y|x y {}",
        "brace {|x|y|brace {",
        "type '{}' gap|{}|unused|type '{}' gap"
    })
    @DisplayName("an argument is inserted as it is, even when it contains {} itself")
    void argumentsAreInsertedVerbatim(@NotNull final String message, @NotNull final String first,
                                      @NotNull final String second, @NotNull final String expected) {
        final String[] printed = captured(() -> SimpleSystemDataFixerContext.INSTANCE.warn(message, first, second));

        assertThat(printed[1]).isEqualTo("[WARN] " + expected + System.lineSeparator());
    }

    @Test
    @DisplayName("a null argument prints as null, and no arguments leave the message as it is")
    @SuppressWarnings("NullAway") // passes null on purpose
    void nullAndMissingArguments() {
        final String[] printed = captured(() -> {
            SimpleSystemDataFixerContext.INSTANCE.info("value {}", (Object) null);
            SimpleSystemDataFixerContext.INSTANCE.info("keep {}");
            SimpleSystemDataFixerContext.INSTANCE.info("keep {}", (Object[]) null);
        });

        assertThat(printed[0]).isEqualTo("[INFO] value null" + System.lineSeparator()
                + "[INFO] keep {}" + System.lineSeparator() + "[INFO] keep {}" + System.lineSeparator());
    }
}
