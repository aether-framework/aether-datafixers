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



package de.splatgames.aether.datafixers.spring.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Checks the line that the migration service logs for a failed migration.
 */
@DisplayName("DefaultMigrationService.describeFailure")
class MigrationFailureLogTest {

    @Test
    @DisplayName("names the kind of the exception and the length of its message, not the message")
    void withoutTheMessage() {
        final String message = "Failed to decode: Unknown tag value: SECRET-" + "x".repeat(5_000);

        final String line = DefaultMigrationService.describeFailure(new IllegalStateException(message));

        assertThat(line).isEqualTo("java.lang.IllegalStateException (a message of " + message.length()
                + " characters, logged at debug level)").doesNotContain("SECRET");
    }

    @Test
    @DisplayName("handles an exception without a message")
    void withoutAMessage() {
        assertThat(DefaultMigrationService.describeFailure(new RuntimeException()))
                .isEqualTo("java.lang.RuntimeException (a message of 0 characters, logged at debug level)");
    }

    @Test
    @DisplayName("names the classes of the causes, without their messages")
    void causes() {
        final IllegalStateException root = new IllegalStateException("SECRET-ROOT");
        final RuntimeException error = new RuntimeException("outer", new IllegalArgumentException("SECRET", root));

        assertThat(DefaultMigrationService.describeFailure(error))
                .isEqualTo("java.lang.RuntimeException (a message of 5 characters, logged at debug level), "
                        + "caused by java.lang.IllegalArgumentException, caused by java.lang.IllegalStateException")
                .doesNotContain("SECRET");
    }
}
