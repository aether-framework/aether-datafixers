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

import com.google.common.base.Preconditions;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.AccessDeniedException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFileAttributes;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.UUID;

/**
 * Writes files so that a crash cannot lose the old content or leave half of the new one.
 *
 * <p>At every moment the path holds either the complete old or the complete new file: the
 * new content is written to a temporary file in the same directory, forced to the disk, and
 * then moved over the old file in one step. If anything fails, the old file stays, and the
 * temporary file and the new backup are removed.</p>
 *
 * <ul>
 *   <li><b>Permissions:</b> On file systems with POSIX permissions the new file has the owner,
 *       the group, and the permissions of the old one. If they cannot be set, the file is not
 *       replaced.</li>
 *   <li><b>Symbolic links:</b> The link stays, and the file to which it leads is replaced. The
 *       temporary file and the backup stand next to that file.</li>
 *   <li><b>File systems without an atomic move:</b> The file is not replaced. There is no
 *       fallback, because every other way has a moment without a complete file.</li>
 * </ul>
 *
 * @author Erik Pförtner
 * @see MigrateCommand
 * @since 1.0.0
 */
final class FileReplacer {

    /**
     * The time in the name of a backup.
     */
    private static final DateTimeFormatter BACKUP_TIME = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'");

    /**
     * Private constructor to prevent instantiation.
     */
    private FileReplacer() {
        // Utility class
    }

    /**
     * Replaces the content of an existing file.
     *
     * @param file    the file to replace, must not be {@code null}
     * @param content the new content, written as UTF-8, must not be {@code null}
     * @param backup  whether to keep the old file as {@code NAME.bak.<UTC timestamp>}
     * @throws IOException if the file does not exist, is not a regular file, or cannot be
     *                     replaced; it is unchanged then
     */
    static void replace(@NotNull final Path file,
                        @NotNull final String content,
                        final boolean backup) throws IOException {
        Preconditions.checkNotNull(file, "file must not be null");
        Preconditions.checkNotNull(content, "content must not be null");

        // Follows symbolic links and gives a bare file name its directory
        final Path target = file.toRealPath();
        if (!Files.isRegularFile(target)) {
            throw new IOException("Not a file: " + file);
        }

        final Path temporary = createTemporary(target, file, true);
        Path backupPath = null;
        boolean replaced = false;
        try {
            writeToDisk(temporary, content);
            copyOwnerAndPermissions(target, temporary);
            if (backup) {
                backupPath = createBackup(target);
            }
            moveInOneStep(temporary, target);
            replaced = true;
        } finally {
            if (!replaced) {
                Files.deleteIfExists(temporary);
                if (backupPath != null && Files.exists(target)) {
                    Files.deleteIfExists(backupPath);
                }
            }
        }
    }

    /**
     * Creates a file that does not exist yet.
     *
     * <p>The name appears when the content is complete. If anything fails, no file is left. The new file
     * has the permissions that the system gives to every new file.</p>
     *
     * @param file    the file to create, must not be {@code null}
     * @param content the content, written as UTF-8, must not be {@code null}
     * @throws IOException if the file cannot be created
     */
    static void create(@NotNull final Path file, @NotNull final String content) throws IOException {
        Preconditions.checkNotNull(file, "file must not be null");
        Preconditions.checkNotNull(content, "content must not be null");

        final Path target = file.toAbsolutePath();
        final Path temporary = createTemporary(target, file, false);
        boolean created = false;
        try {
            writeToDisk(temporary, content);
            // Not in one step on every file system, but there is no old file to lose
            Files.move(temporary, target);
            created = true;
        } finally {
            if (!created) {
                Files.deleteIfExists(temporary);
            }
        }
    }

    /**
     * Creates an empty temporary file next to a file.
     *
     * @param target  the absolute path of the file that will be written
     * @param file    the path of the same file as the user gave it, for the message
     * @param replace whether the file exists. Then nobody but the owner may read the temporary file before
     *                it has the permissions of the old one. Else it gets those of every new file
     * @return the path of the temporary file
     * @throws AccessDeniedException if the folder does not allow new files
     * @throws IOException           if the file cannot be created
     */
    @NotNull
    private static Path createTemporary(@NotNull final Path target,
                                        @NotNull final Path file,
                                        final boolean replace) throws IOException {
        try {
            return replace
                    ? Files.createTempFile(target.getParent(), "migrate_", ".tmp")
                    : Files.createFile(target.resolveSibling("migrate_" + UUID.randomUUID() + ".tmp"));
        } catch (final AccessDeniedException e) {
            final AccessDeniedException problem = new AccessDeniedException(file.toString(), null,
                    "The folder " + target.getParent() + " must be writable, because the new content is first"
                            + " written to a temporary file there");
            problem.initCause(e);
            throw problem;
        }
    }

    /**
     * Writes the content and waits until the disk has it.
     *
     * <p>Without the wait, a power failure after the move can leave an empty file.</p>
     *
     * @param path    the existing file to write to
     * @param content the content
     * @throws IOException if writing fails
     */
    private static void writeToDisk(@NotNull final Path path, @NotNull final String content) throws IOException {
        try (FileChannel channel = FileChannel.open(path, StandardOpenOption.WRITE)) {
            final ByteBuffer bytes = ByteBuffer.wrap(content.getBytes(StandardCharsets.UTF_8));
            while (bytes.hasRemaining()) {
                channel.write(bytes);
            }
            channel.force(true);
        }
    }

    /**
     * Gives a file the owner, the group, and the permissions of another one.
     *
     * <p>Only what differs is set, because some file systems refuse every change. Does nothing
     * if the file system has no POSIX permissions.</p>
     *
     * @param from the file with the wanted attributes
     * @param to   the file to change
     * @throws IOException if an attribute cannot be read or set
     */
    private static void copyOwnerAndPermissions(@NotNull final Path from, @NotNull final Path to) throws IOException {
        final PosixFileAttributeView source = Files.getFileAttributeView(from, PosixFileAttributeView.class);
        final PosixFileAttributeView copy = Files.getFileAttributeView(to, PosixFileAttributeView.class);
        if (source == null || copy == null) {
            return;
        }
        final PosixFileAttributes wanted = source.readAttributes();
        final PosixFileAttributes present = copy.readAttributes();
        try {
            // The owner first: the permissions must never apply to the wrong one
            if (!present.owner().equals(wanted.owner())) {
                copy.setOwner(wanted.owner());
            }
            if (!present.group().equals(wanted.group())) {
                copy.setGroup(wanted.group());
            }
            if (!present.permissions().equals(wanted.permissions())) {
                copy.setPermissions(wanted.permissions());
            }
        } catch (final IOException e) {
            throw new IOException("Cannot keep the owner and the permissions of " + from
                    + ", so it was not replaced: " + e.getMessage(), e);
        }
    }

    /**
     * Keeps the old file under a second name, while the first name stays in place.
     *
     * <p>A hard link is enough, because the first name gets a new file afterwards. Where links
     * are not possible, the file is copied. An existing backup is never replaced: if this second
     * already has one, the method waits for the next.</p>
     *
     * @param target the file to back up
     * @return the path of the backup
     * @throws IOException if the backup cannot be created
     */
    @NotNull
    private static Path createBackup(@NotNull final Path target) throws IOException {
        while (true) {
            final Path backupPath = target.resolveSibling(
                    target.getFileName() + ".bak." + ZonedDateTime.now(ZoneOffset.UTC).format(BACKUP_TIME));
            try {
                linkOrCopy(target, backupPath);
                return backupPath;
            } catch (final FileAlreadyExistsException e) {
                try {
                    Thread.sleep(100);
                } catch (final InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new IOException("Interrupted while creating a backup of " + target, interrupted);
                }
            }
        }
    }

    /**
     * Creates a hard link, or a copy if the file system or its rules do not allow the link.
     *
     * @param target     the existing file
     * @param backupPath the new name
     * @throws FileAlreadyExistsException if the new name is taken
     * @throws IOException                if neither a link nor a copy is possible
     */
    private static void linkOrCopy(@NotNull final Path target, @NotNull final Path backupPath) throws IOException {
        try {
            Files.createLink(backupPath, target);
            return;
        } catch (final FileAlreadyExistsException e) {
            throw e;
        } catch (final IOException | UnsupportedOperationException e) {
            // Copy instead
        }
        try {
            Files.copy(target, backupPath, StandardCopyOption.COPY_ATTRIBUTES);
        } catch (final FileAlreadyExistsException e) {
            throw e;
        } catch (final IOException e) {
            // Do not leave half of a backup
            Files.deleteIfExists(backupPath);
            throw e;
        }
    }

    /**
     * Moves the new file over the old one.
     *
     * @param temporary the new file
     * @param target    the old file
     * @throws IOException if the move fails or is not possible in one step
     */
    private static void moveInOneStep(@NotNull final Path temporary, @NotNull final Path target) throws IOException {
        try {
            Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE);
        } catch (final AtomicMoveNotSupportedException | FileAlreadyExistsException
                       | UnsupportedOperationException e) {
            throw new IOException("The file system cannot replace " + target
                    + " in one step. Write the result to another folder with -o.", e);
        }
    }
}
