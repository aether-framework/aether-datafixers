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

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.abort;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Tests for {@link InputFiles}: UTF-8 only, one byte order mark dropped, at most 100 MiB, and no folders.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("InputFiles")
class InputFilesTest {

    @TempDir
    private Path folder;

    @Nested
    @DisplayName("read")
    class Read {

        @Test
        @DisplayName("returns the text unchanged, line endings and all")
        void keepsText() throws IOException {
            final Path file = write("a.json", "{\r\n \"a\": \"Jürgen 日本 🎮\"\r}\n".getBytes(StandardCharsets.UTF_8));

            assertThat(InputFiles.read(file.toFile())).isEqualTo("{\r\n \"a\": \"Jürgen 日本 🎮\"\r}\n");
        }

        @Test
        @DisplayName("drops one byte order mark at the start, and only one")
        void dropsOneByteOrderMark() throws IOException {
            final Path one = write("one.json", bytes(0xEF, 0xBB, 0xBF, '{', '}'));
            final Path two = write("two.json", bytes(0xEF, 0xBB, 0xBF, 0xEF, 0xBB, 0xBF, '{', '}'));
            final Path inside = write("inside.json", bytes('{', 0xEF, 0xBB, 0xBF, '}'));

            assertThat(InputFiles.read(one.toFile())).isEqualTo("{}");
            assertThat(InputFiles.read(two.toFile())).isEqualTo("\uFEFF{}");
            assertThat(InputFiles.read(inside.toFile())).isEqualTo("{\uFEFF}");
        }

        @Test
        @DisplayName("an empty file is empty text")
        void emptyFile() throws IOException {
            assertThat(InputFiles.read(write("e.json", new byte[0]).toFile())).isEmpty();
            assertThat(InputFiles.read(write("bom.json", bytes(0xEF, 0xBB, 0xBF)).toFile())).isEmpty();
        }

        @ParameterizedTest
        @ValueSource(strings = {"C3", "C328", "ED A0 80", "F8 88 80 80 80", "FF FE 7B 00", "FE FF 00 7B", "80"})
        @DisplayName("refuses bytes that are not UTF-8, also UTF-16 with its mark")
        void refusesOtherEncodings(@NotNull final String hex) throws IOException {
            final Path file = write("x.json", hex(hex));

            assertThatThrownBy(() -> InputFiles.read(file.toFile())).isInstanceOf(CharacterCodingException.class);
        }

        @Test
        @DisplayName("refuses a folder with its name")
        void refusesFolder() {
            final File dir = InputFilesTest.this.folder.toFile();

            assertThatThrownBy(() -> InputFiles.read(dir))
                    .isInstanceOf(IOException.class)
                    .hasMessage("Not a file: " + dir);
        }

        @Test
        @DisplayName("refuses a link to a device with the name of the link, before it reads anything")
        @Timeout(value = 10, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
        void refusesLinkToDevice() throws IOException {
            assumeTrue(Files.exists(Path.of("/dev/zero")), "needs /dev/zero");
            final Path link = Files.createSymbolicLink(InputFilesTest.this.folder.resolve("zero.json"),
                    Path.of("/dev/zero"));

            assertThatThrownBy(() -> InputFiles.read(link.toFile()))
                    .isInstanceOf(IOException.class)
                    .hasMessage("Not a file: " + link.toFile());
        }

        @Test
        @DisplayName("refuses a named pipe instead of waiting for it")
        @Timeout(value = 10, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
        void refusesNamedPipe() throws IOException, InterruptedException {
            final Path pipe = InputFilesTest.this.folder.resolve("pipe.json");
            final Process mkfifo;
            try {
                mkfifo = new ProcessBuilder("mkfifo", pipe.toString()).start();
            } catch (final IOException e) {
                abort("needs mkfifo: " + e.getMessage());
                return;
            }
            assumeTrue(mkfifo.waitFor() == 0, "mkfifo made the pipe");

            assertThatThrownBy(() -> InputFiles.read(pipe.toFile()))
                    .isInstanceOf(IOException.class)
                    .hasMessage("Not a file: " + pipe.toFile());
        }

        @Test
        @DisplayName("reads a file through a link to it")
        void readsLinkToFile() throws IOException {
            final Path file = write("real.json", "{}".getBytes(StandardCharsets.UTF_8));
            final Path link = Files.createSymbolicLink(InputFilesTest.this.folder.resolve("link.json"), file);

            assertThat(InputFiles.read(link.toFile())).isEqualTo("{}");
        }

        @Test
        @DisplayName("stops reading one byte after the limit, also if the size said less")
        void stopsAfterTheLimit() throws IOException {
            final File file = new File("growing.json");
            final ByteArrayInputStream twelve = new ByteArrayInputStream(new byte[12]);
            final ByteArrayInputStream ten = new ByteArrayInputStream(new byte[10]);

            assertThatThrownBy(() -> InputFiles.readAtMost(twelve, 10, file))
                    .isInstanceOf(IOException.class)
                    .hasMessage("File exceeds maximum size (100MB): growing.json");
            assertThat(twelve.available()).isEqualTo(1);
            assertThat(InputFiles.readAtMost(ten, 10, file)).hasSize(10);
        }

        @Test
        @DisplayName("a missing file is a NoSuchFileException")
        void missingFile() {
            final File missing = InputFilesTest.this.folder.resolve("missing.json").toFile();

            assertThatThrownBy(() -> InputFiles.read(missing)).isInstanceOf(NoSuchFileException.class);
        }

        @Test
        @DisplayName("refuses a file over 100 MiB before it reads it")
        void refusesHugeFile() throws IOException {
            final Path file = InputFilesTest.this.folder.resolve("huge.json");
            // A sparse file: its size counts, its content takes no space
            try (RandomAccessFile huge = new RandomAccessFile(file.toFile(), "rw")) {
                huge.setLength(100L * 1024 * 1024 + 1);
            }

            assertThatThrownBy(() -> InputFiles.read(file.toFile()))
                    .isInstanceOf(IOException.class)
                    .hasMessage("File exceeds maximum size (100MB): " + file.toFile());
        }

        @Test
        @DisplayName("rejects null")
        @SuppressWarnings("NullAway") // passes null on purpose
        void rejectsNull() {
            assertThatThrownBy(() -> InputFiles.read(null))
                    .isInstanceOf(NullPointerException.class)
                    .hasMessage("file must not be null");
        }
    }

    @Nested
    @DisplayName("readUnchanged and withoutByteOrderMark")
    class Unchanged {

        @Test
        @DisplayName("readUnchanged keeps the byte order mark, for a skipped file that goes out unchanged")
        void keepsByteOrderMark() throws IOException {
            final Path file = write("a.json", bytes(0xEF, 0xBB, 0xBF, '{', '}'));

            assertThat(InputFiles.readUnchanged(file.toFile())).isEqualTo("\uFEFF{}");
        }

        @Test
        @DisplayName("withoutByteOrderMark drops only a leading mark")
        void dropsLeadingMark() {
            assertThat(InputFiles.withoutByteOrderMark("\uFEFFa\uFEFF")).isEqualTo("a\uFEFF");
            assertThat(InputFiles.withoutByteOrderMark("a")).isEqualTo("a");
            assertThat(InputFiles.withoutByteOrderMark("")).isEmpty();
        }

        @Test
        @DisplayName("withoutByteOrderMark rejects null")
        @SuppressWarnings("NullAway") // passes null on purpose
        void rejectsNull() {
            assertThatThrownBy(() -> InputFiles.withoutByteOrderMark(null))
                    .isInstanceOf(NullPointerException.class)
                    .hasMessage("content must not be null");
        }
    }

    @NotNull
    private Path write(@NotNull final String name, @NotNull final byte[] content) throws IOException {
        return Files.write(this.folder.resolve(name), content);
    }

    @NotNull
    private static byte[] bytes(@NotNull final int... values) {
        final byte[] result = new byte[values.length];
        for (int i = 0; i < values.length; i++) {
            result[i] = (byte) values[i];
        }
        return result;
    }

    @NotNull
    private static byte[] hex(@NotNull final String text) {
        final String digits = text.replace(" ", "");
        final byte[] result = new byte[digits.length() / 2];
        for (int i = 0; i < result.length; i++) {
            result[i] = (byte) Integer.parseInt(digits.substring(2 * i, 2 * i + 2), 16);
        }
        return result;
    }
}
