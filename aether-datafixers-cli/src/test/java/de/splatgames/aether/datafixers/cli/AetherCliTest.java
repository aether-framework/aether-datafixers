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

package de.splatgames.aether.datafixers.cli;

import org.jetbrains.annotations.NotNull;
import de.splatgames.aether.datafixers.cli.util.CliVersionProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import picocli.CommandLine;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("AetherCli")
class AetherCliTest {

    private PrintStream originalOut;
    private PrintStream originalErr;
    private ByteArrayOutputStream outContent;
    private ByteArrayOutputStream errContent;

    @BeforeEach
    void setUp() {
        this.originalOut = System.out;
        this.originalErr = System.err;
        this.outContent = new ByteArrayOutputStream();
        this.errContent = new ByteArrayOutputStream();
        System.setOut(new PrintStream(this.outContent));
        System.setErr(new PrintStream(this.errContent));
    }

    @AfterEach
    void tearDown() {
        System.setOut(this.originalOut);
        System.setErr(this.originalErr);
    }

    @Nested
    @DisplayName("Without arguments")
    class WithoutArguments {

        @Test
        @DisplayName("prints help when called without arguments")
        void printsHelpWithoutArguments() {
            final CommandLine cmd = new CommandLine(new AetherCli());
            final int exitCode = cmd.execute();

            assertThat(exitCode).isEqualTo(0);
            final String output = outContent.toString();
            assertThat(output).contains("aether-cli");
            assertThat(output).contains("Usage:");
        }

        @Test
        @DisplayName("lists available commands")
        void listsAvailableCommands() {
            final CommandLine cmd = new CommandLine(new AetherCli());
            cmd.execute();

            final String output = outContent.toString();
            assertThat(output).contains("migrate");
            assertThat(output).contains("validate");
            assertThat(output).contains("info");
            assertThat(output).contains("help");
        }
    }

    @Nested
    @DisplayName("Help options")
    class HelpOptions {

        @Test
        @DisplayName("displays help with --help")
        void displaysHelpWithHelpOption() {
            final CommandLine cmd = new CommandLine(new AetherCli());
            final int exitCode = cmd.execute("--help");

            assertThat(exitCode).isEqualTo(0);
            final String output = outContent.toString();
            assertThat(output).contains("Usage:");
            assertThat(output).contains("Commands:");
        }

        @Test
        @DisplayName("displays help with -h")
        void displaysHelpWithShortOption() {
            final CommandLine cmd = new CommandLine(new AetherCli());
            final int exitCode = cmd.execute("-h");

            assertThat(exitCode).isEqualTo(0);
            assertThat(outContent.toString()).contains("Usage:");
        }

        @Test
        @DisplayName("displays help for subcommand")
        void displaysHelpForSubcommand() {
            final CommandLine cmd = new CommandLine(new AetherCli());
            cmd.execute("help", "migrate");

            final String output = outContent.toString();
            assertThat(output).contains("migrate");
            assertThat(output).contains("--from");
            assertThat(output).contains("--to");
        }
    }

    @Nested
    @DisplayName("Version option")
    class VersionOption {

        @Test
        @DisplayName("displays version with --version")
        void displaysVersionWithVersionOption() {
            final CommandLine cmd = new CommandLine(new AetherCli());
            final int exitCode = cmd.execute("--version");

            assertThat(exitCode).isEqualTo(0);
            assertThat(outContent.toString()).contains("1.0.0");
        }

        @Test
        @DisplayName("displays version with -V")
        void displaysVersionWithShortOption() {
            final CommandLine cmd = new CommandLine(new AetherCli());
            final int exitCode = cmd.execute("-V");

            assertThat(exitCode).isEqualTo(0);
            assertThat(outContent.toString()).contains("Aether Datafixers CLI");
        }
    }

    @Nested
    @DisplayName("Version of the build")
    class VersionOfTheBuild {

        @Test
        @DisplayName("every command prints the same line")
        void sameLineForEveryCommand() {
            final CommandLine cmd = new CommandLine(new AetherCli());
            cmd.execute("--version");
            final String line = outContent.toString();
            assertThat(line.strip()).isEqualTo("Aether Datafixers CLI " + CliVersionProvider.version());

            for (final String command : List.of("migrate", "validate", "info")) {
                outContent.reset();
                assertThat(cmd.execute(command, "--version")).isZero();
                assertThat(outContent.toString()).as(command).isEqualTo(line);
            }
        }

        @Test
        @DisplayName("info names the version, which the build has filled in")
        void infoNamesVersion() {
            assertThat(CliVersionProvider.version()).matches("\\d+\\.\\d+\\.\\d+.*");
            new CommandLine(new AetherCli()).execute("info");
            assertThat(outContent.toString()).startsWith("Aether Datafixers CLI v" + CliVersionProvider.version());
        }
    }

    @Nested
    @DisplayName("Wrong command line")
    class WrongCommandLine {

        @ParameterizedTest
        @ValueSource(strings = {"--nope", "nope", "migrate", "migrate --nope", "validate", "validate --nope",
                "info --nope", "info --to x", "help nope", "help -h --help",
                "migrate -h --help", "--help --help"})
        @DisplayName("gives exit code 1 for every command")
        void givesExitCodeOne(@NotNull final String line) {
            assertThat(new CommandLine(new AetherCli()).execute(line.split(" "))).isEqualTo(1);
            assertThat(errContent.toString()).isNotBlank();
        }

        @Test
        @DisplayName("the help of every command lists the exit codes")
        void helpListsExitCodes() {
            for (final String line : List.of("--help", "migrate --help", "validate --help", "info --help")) {
                outContent.reset();
                new CommandLine(new AetherCli()).execute(line.split(" "));
                assertThat(outContent.toString()).as(line).contains("Exit codes:");
            }
        }
    }

    @Nested
    @DisplayName("Subcommand routing")
    class SubcommandRouting {

        @Test
        @DisplayName("routes to info command")
        void routesToInfoCommand() {
            final CommandLine cmd = new CommandLine(new AetherCli());
            final int exitCode = cmd.execute("info", "--formats");

            assertThat(exitCode).isEqualTo(0);
            assertThat(outContent.toString()).contains("json-gson");
        }

        @Test
        @DisplayName("routes to validate command with --help")
        void routesToValidateCommand() {
            final CommandLine cmd = new CommandLine(new AetherCli());
            final int exitCode = cmd.execute("validate", "--help");

            assertThat(exitCode).isEqualTo(0);
            assertThat(outContent.toString()).contains("validate");
        }

        @Test
        @DisplayName("routes to migrate command with --help")
        void routesToMigrateCommand() {
            final CommandLine cmd = new CommandLine(new AetherCli());
            final int exitCode = cmd.execute("migrate", "--help");

            assertThat(exitCode).isEqualTo(0);
            assertThat(outContent.toString()).contains("migrate");
        }
    }

    @Nested
    @DisplayName("Invalid commands")
    class InvalidCommands {

        @Test
        @DisplayName("returns error for unknown command")
        void returnsErrorForUnknownCommand() {
            final CommandLine cmd = new CommandLine(new AetherCli());
            final int exitCode = cmd.execute("unknown");

            assertThat(exitCode).isNotEqualTo(0);
        }
    }
}
