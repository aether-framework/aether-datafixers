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

package de.splatgames.aether.datafixers.cli.command;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests for {@link ErrorMessages}.
 *
 * @author Erik Pförtner
 * @since 0.5.2
 */
@DisplayName("ErrorMessages")
class ErrorMessagesTest {

    @Test
    @DisplayName("a file that needs more memory than the JVM has says so")
    void outOfMemory() {
        assertThat(ErrorMessages.of(new OutOfMemoryError("Java heap space")))
                .isEqualTo("Not enough memory to process the file (Java heap space)");
        assertThat(ErrorMessages.of(new OutOfMemoryError())).isEqualTo("Not enough memory to process the file");
    }

    @Test
    @DisplayName("a file that needs a larger stack than the thread has says so")
    void stackOverflow() {
        assertThat(ErrorMessages.of(new StackOverflowError()))
                .isEqualTo("The stack of this thread is too small to process the file");
    }

    @Test
    @DisplayName("any other exception or error gives its message as before, null if it has none")
    void others() {
        assertThat(ErrorMessages.of(new IOException("Unexpected end"))).isEqualTo("Unexpected end");
        assertThat(ErrorMessages.of(new AssertionError("Unexpected"))).isEqualTo("Unexpected");
        assertThat(ErrorMessages.of(new IOException())).isEqualTo("null");
    }

    @Test
    @DisplayName("rejects null")
    void rejectsNull() {
        assertThatThrownBy(() -> ErrorMessages.of(null))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("e must not be null");
    }
}
