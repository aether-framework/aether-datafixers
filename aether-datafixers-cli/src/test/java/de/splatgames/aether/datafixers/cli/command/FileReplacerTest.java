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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.net.URI;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

@DisplayName("FileReplacer")
class FileReplacerTest {

    @TempDir
    private Path folder;

    @ParameterizedTest(name = "backup: {0}")
    @ValueSource(booleans = {true, false})
    @DisplayName("the path always holds the complete old or the complete new file")
    void neverMissing(final boolean backup) throws Exception {
        final String odd = "a".repeat(20_000);
        final String even = "b".repeat(20_000);
        final AtomicBoolean done = new AtomicBoolean();
        final AtomicReference<String> problem = new AtomicReference<>();
        final Path file = Files.writeString(this.folder.resolve("0.json"), even);
        final Thread reader = new Thread(() -> {
            while (!done.get() && problem.get() == null) {
                try {
                    final String content = Files.readString(file);
                    if (!content.equals(odd) && !content.equals(even)) {
                        problem.set("Incomplete file with " + content.length() + " characters");
                    }
                } catch (final IOException e) {
                    problem.set(e.toString());
                }
            }
        });
        reader.start();
        // With a backup, one replacement per second is the limit of the names
        final int rounds = backup ? 3 : 500;
        for (int i = 1; i <= rounds; i++) {
            FileReplacer.replace(file, i % 2 == 0 ? even : odd, backup);
        }
        done.set(true);
        reader.join();

        assertThat(problem.get()).isNull();
        assertThat(files(this.folder)).hasSize(backup ? 4 : 1);
    }

    @Test
    @DisplayName("a second backup in the same second does not replace the first")
    void keepsEveryBackup() throws IOException {
        final Path file = Files.writeString(this.folder.resolve("a.json"), "1");
        FileReplacer.replace(file, "2", true);
        FileReplacer.replace(file, "3", true);

        assertThat(file).hasContent("3");
        assertThat(files(this.folder).stream().filter(path -> !path.equals(file)).map(FileReplacerTest::read))
                .containsExactly("1", "2");
    }

    @Test
    @DisplayName("a symbolic link stays, and its target is replaced and backed up")
    void followsLinks() throws IOException {
        final Path data = Files.createDirectory(this.folder.resolve("data"));
        final Path links = Files.createDirectory(this.folder.resolve("links"));
        final Path file = Files.writeString(data.resolve("a.json"), "old");
        final Path link = links.resolve("link.json");
        try {
            Files.createSymbolicLink(link, Path.of("../data/a.json"));
        } catch (final IOException | UnsupportedOperationException e) {
            assumeTrue(false, "No symbolic links here");
        }

        FileReplacer.replace(link, "new", true);

        assertThat(link).isSymbolicLink().hasContent("new");
        assertThat(file).isRegularFile().hasContent("new");
        assertThat(files(links)).containsExactly(link);
        assertThat(files(data)).hasSize(2);
        assertThat(files(data).get(1).getFileName().toString()).startsWith("a.json.bak.");
        assertThat(files(data).get(1)).hasContent("old");
    }

    @Test
    @DisplayName("without an atomic move the old file stays and nothing is left behind")
    void refusesWithoutAtomicMove() throws IOException {
        final URI zip = URI.create("jar:" + this.folder.resolve("files.zip").toUri());
        try (FileSystem fileSystem = FileSystems.newFileSystem(zip, Map.of("create", "true"))) {
            final Path file = Files.writeString(fileSystem.getPath("/a.json"), "old");

            assertThatThrownBy(() -> FileReplacer.replace(file, "new", true))
                    .isInstanceOf(IOException.class)
                    .hasMessageContaining("cannot replace /a.json in one step");

            assertThat(read(file)).isEqualTo("old");
            assertThat(files(fileSystem.getPath("/"))).containsExactly(file);
        }
    }

    @Test
    @DisplayName("a missing file and a directory are not replaced")
    void refusesOtherPaths() throws IOException {
        assertThatThrownBy(() -> FileReplacer.replace(this.folder.resolve("no.json"), "new", true))
                .isInstanceOf(NoSuchFileException.class);
        assertThatThrownBy(() -> FileReplacer.replace(this.folder, "new", true))
                .isInstanceOf(IOException.class)
                .hasMessage("Not a file: " + this.folder);
        assertThat(this.folder).isEmptyDirectory();
    }

    @NotNull
    private static List<Path> files(@NotNull final Path directory) throws IOException {
        try (Stream<Path> files = Files.list(directory)) {
            return files.sorted().toList();
        }
    }

    @NotNull
    private static String read(@NotNull final Path path) {
        try {
            return Files.readString(path);
        } catch (final IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }
}
