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

package de.splatgames.aether.datafixers.cli.util;

import org.jetbrains.annotations.NotNull;
import picocli.CommandLine.IVersionProvider;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Properties;

/**
 * The one source for the version that the CLI prints.
 *
 * <p>The number comes from the file {@code version.properties}, into which the build
 * writes the version of the project. The root command and every subcommand name this
 * class as their version provider, so {@code --version} prints the same line everywhere,
 * and the {@code info} command uses {@link #version()} for its first line.</p>
 *
 * @author Erik Pförtner
 * @see de.splatgames.aether.datafixers.cli.AetherCli
 * @since 1.0.0
 */
public final class CliVersionProvider implements IVersionProvider {

    /**
     * The file with the version, relative to the root of the class path.
     */
    private static final String RESOURCE = "/de/splatgames/aether/datafixers/cli/version.properties";

    /**
     * Creates the provider. picocli calls this constructor when {@code --version} is given.
     */
    public CliVersionProvider() {
        // Nothing to set up
    }

    /**
     * Returns the version of the build.
     *
     * @return the version, such as {@code "1.0.0"}, never {@code null}
     * @throws IllegalStateException if the version file is missing from the class path
     *                               or holds no version
     * @throws UncheckedIOException  if the version file cannot be read
     */
    @NotNull
    public static String version() {
        try (InputStream stream = CliVersionProvider.class.getResourceAsStream(RESOURCE)) {
            if (stream == null) {
                throw new IllegalStateException("Missing resource: " + RESOURCE);
            }
            final Properties properties = new Properties();
            properties.load(stream);
            final String version = properties.getProperty("version");
            if (version == null) {
                throw new IllegalStateException("No version in resource: " + RESOURCE);
            }
            return version;
        } catch (final IOException e) {
            throw new UncheckedIOException("Cannot read resource: " + RESOURCE, e);
        }
    }

    /**
     * Returns the line that {@code --version} prints.
     *
     * @return an array with one line, such as {@code "Aether Datafixers CLI 1.0.0"}
     */
    @Override
    @NotNull
    public String[] getVersion() {
        return new String[]{"Aether Datafixers CLI " + version()};
    }
}
