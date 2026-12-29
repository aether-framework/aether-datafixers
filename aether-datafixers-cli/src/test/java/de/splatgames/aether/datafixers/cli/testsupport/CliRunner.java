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

package de.splatgames.aether.datafixers.cli.testsupport;

import de.splatgames.aether.datafixers.cli.AetherCli;
import org.jetbrains.annotations.NotNull;
import picocli.CommandLine;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Runs the command-line tool in this JVM, as {@code AetherCli.main} would, and captures both output streams.
 *
 * <p>The streams of the JVM are replaced for the time of the run and restored afterwards, so tests that use this
 * class must not run in parallel with other tests that print.</p>
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
public final class CliRunner {

    private CliRunner() {
        // Utility class
    }

    /**
     * Runs the tool with the given arguments.
     *
     * @param arguments the command line after {@code aether-cli}
     * @return the exit code and the text of both streams
     */
    @NotNull
    public static Result run(@NotNull final List<String> arguments) {
        return run(arguments.toArray(String[]::new));
    }

    /**
     * Runs the tool with the given arguments.
     *
     * @param arguments the command line after {@code aether-cli}
     * @return the exit code and the text of both streams
     */
    @NotNull
    public static Result run(@NotNull final String... arguments) {
        final PrintStream originalOut = System.out;
        final PrintStream originalErr = System.err;
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        final ByteArrayOutputStream err = new ByteArrayOutputStream();
        final int exitCode;
        try (PrintStream capturedOut = new PrintStream(out, true, StandardCharsets.UTF_8);
             PrintStream capturedErr = new PrintStream(err, true, StandardCharsets.UTF_8)) {
            System.setOut(capturedOut);
            System.setErr(capturedErr);
            exitCode = new CommandLine(new AetherCli()).execute(arguments);
        } finally {
            System.setOut(originalOut);
            System.setErr(originalErr);
        }
        return new Result(exitCode, out.toString(StandardCharsets.UTF_8), err.toString(StandardCharsets.UTF_8));
    }

    /**
     * The outcome of one run.
     *
     * @param exitCode the exit code the tool returned
     * @param out      everything written to standard output
     * @param err      everything written to standard error
     */
    public record Result(int exitCode, @NotNull String out, @NotNull String err) {

        /**
         * Describes the run for an assertion message.
         *
         * @return exit code and both streams
         */
        @NotNull
        public String describe() {
            return "exit " + this.exitCode + "\n--- stdout ---\n" + this.out + "\n--- stderr ---\n" + this.err;
        }
    }
}
