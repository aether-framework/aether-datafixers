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
import java.nio.charset.MalformedInputException;
import java.nio.charset.UnmappableCharacterException;
import java.nio.file.AccessDeniedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.NoSuchFileException;
import java.nio.file.NotDirectoryException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Tests for {@link ErrorMessages}: the text after {@code Error processing FILE:} is meant for people.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("ErrorMessages")
class ErrorMessagesTest {

    @Test
    @DisplayName("a missing file gets the words of the documentation")
    void missingFile() {
        assertThat(ErrorMessages.of(new NoSuchFileException("ann.json"))).isEqualTo("No such file or folder: ann.json");
    }

    @Test
    @DisplayName("control characters in a file name and in a message are written as their code")
    void controlCharactersAreWrittenAsCodes() {
        assertThat(ErrorMessages.of(new NoSuchFileException("a\r\u001B[1A.json")))
                .isEqualTo("No such file or folder: a\\u000D\\u001B[1A.json");
        assertThat(ErrorMessages.of(new IllegalArgumentException("x\nOK: b.json\u202E")))
                .isEqualTo("x\\u000AOK: b.json\\u202E");
    }

    @Test
    @DisplayName("a file that cannot be read gets Access denied")
    void accessDenied() {
        assertThat(ErrorMessages.of(new AccessDeniedException("a.json"))).isEqualTo("Access denied: a.json");
    }

    @Test
    @DisplayName("a file system problem with a reason keeps the reason")
    void reasonIsKept() {
        assertThat(ErrorMessages.of(new AccessDeniedException("a.json", null, "The file is not writable")))
                .isEqualTo("a.json: The file is not writable");
        assertThat(ErrorMessages.of(new NoSuchFileException("a.json", null, "gone")))
                .isEqualTo("a.json: gone");
    }

    @Test
    @DisplayName("another file system problem without a reason names its kind and the file")
    void otherFileSystemProblem() {
        assertThat(ErrorMessages.of(new FileAlreadyExistsException("b.json")))
                .isEqualTo("FileAlreadyExistsException: b.json");
        assertThat(ErrorMessages.of(new NotDirectoryException("out"))).isEqualTo("NotDirectoryException: out");
    }

    @Test
    @DisplayName("bytes that are not UTF-8 say so, whatever the decoder reported")
    void notUtf8() {
        assertThat(ErrorMessages.of(new MalformedInputException(1))).isEqualTo("The file is not encoded in UTF-8");
        assertThat(ErrorMessages.of(new UnmappableCharacterException(2)))
                .isEqualTo("The file is not encoded in UTF-8");
    }

    @Test
    @DisplayName("any other exception gives its message, or its name if it has none")
    void otherExceptions() {
        assertThat(ErrorMessages.of(new IllegalArgumentException("Unknown type: x"))).isEqualTo("Unknown type: x");
        assertThat(ErrorMessages.of(new IOException())).isEqualTo("java.io.IOException");
    }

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
    @DisplayName("any other error gives its message, or its name if it has none")
    void otherErrors() {
        assertThat(ErrorMessages.of(new AssertionError("Unexpected"))).isEqualTo("Unexpected");
        assertThat(ErrorMessages.of(new LinkageError())).isEqualTo("java.lang.LinkageError");
    }

    @Test
    @DisplayName("rejects null")
    @SuppressWarnings("NullAway") // passes null on purpose
    void rejectsNull() {
        assertThatThrownBy(() -> ErrorMessages.of(null))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("e must not be null");
    }
}
