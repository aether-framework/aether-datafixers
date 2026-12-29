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
import org.jetbrains.annotations.Nullable;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Help;
import picocli.CommandLine.Option;
import picocli.CommandLine.ParameterException;
import picocli.CommandLine.Parameters;

import java.io.PrintWriter;
import java.util.Objects;
import java.util.concurrent.Callable;

/**
 * CLI command that prints the usage help of the tool or of one of its commands.
 *
 * <p>It does what picocli's {@link CommandLine.HelpCommand} does, with the same texts, but a wrong command line,
 * such as {@code help --nope}, ends with exit code 1 like every other command. picocli's own help command ends
 * with 2 there, which scripts read as "validate found files that need a migration".</p>
 *
 * <h2>Usage Examples</h2>
 * <pre>{@code
 * aether-cli help
 * aether-cli help migrate
 * }</pre>
 *
 * @author Erik Pförtner
 * @see de.splatgames.aether.datafixers.cli.AetherCli
 * @since 1.0.0
 */
@Command(
        name = "help",
        helpCommand = true,
        exitCodeOnInvalidInput = 1,
        description = {"%nWhen no COMMAND is given, the usage help for the main command is displayed.",
                "If a COMMAND is specified, the help for that command is shown.%n"}
)
public final class HelpCommand implements CommandLine.IHelpCommandInitializable2, Callable<Integer> {

    /**
     * Set by picocli when {@code -h} or {@code --help} is given; picocli then prints this command's help itself.
     */
    @Option(names = {"-h", "--help"}, usageHelp = true,
            description = "Show usage help for the help command and exit.")
    private boolean helpRequested;

    /**
     * The command whose help is printed, or {@code null} for the help of the tool.
     */
    @Parameters(paramLabel = "COMMAND", arity = "0..1",
            description = "The COMMAND to display the usage help message for.")
    @Nullable
    private String command;

    /**
     * The command line of this command, set by picocli before the call.
     */
    @Nullable
    private CommandLine self;

    /**
     * The colors of the help text, set by picocli before the call.
     */
    @Nullable
    private Help.ColorScheme colorScheme;

    /**
     * Where the help goes, set by picocli before the call.
     */
    @Nullable
    private PrintWriter out;

    /**
     * Creates the command; picocli calls this constructor.
     */
    public HelpCommand() {
        // Fields are set by picocli
    }

    /**
     * Receives the command line, the colors and the streams from picocli.
     *
     * @param helpCommandLine the command line of this command, must not be {@code null}
     * @param colorScheme     the colors of the help text, must not be {@code null}
     * @param outWriter       where the help goes, must not be {@code null}
     * @param errWriter       where errors go, not used
     */
    @Override
    public void init(@NotNull final CommandLine helpCommandLine, @NotNull final Help.ColorScheme colorScheme,
                     @NotNull final PrintWriter outWriter, @Nullable final PrintWriter errWriter) {
        this.self = Preconditions.checkNotNull(helpCommandLine, "helpCommandLine must not be null");
        this.colorScheme = Preconditions.checkNotNull(colorScheme, "colorScheme must not be null");
        this.out = Preconditions.checkNotNull(outWriter, "outWriter must not be null");
    }

    /**
     * Prints the help of the named command, or of the tool if no command is named.
     *
     * @return the exit code for printed usage help, 0
     * @throws ParameterException if no command has the given name; picocli turns it into exit code 1
     */
    @Override
    @NotNull
    public Integer call() {
        final CommandLine helpLine = Objects.requireNonNull(this.self, "init is called first");
        final CommandLine parent = helpLine.getParent();
        if (parent != null) {
            final PrintWriter writer = Objects.requireNonNull(this.out, "init is called first");
            final Help.ColorScheme colors = Objects.requireNonNull(this.colorScheme, "init is called first");
            if (this.command == null) {
                parent.usage(writer, colors);
            } else {
                final CommandLine subcommand = parent.getSubcommands().get(this.command);
                if (subcommand == null) {
                    throw new ParameterException(parent, "Unknown subcommand '" + this.command + "'.", null,
                            this.command);
                }
                subcommand.usage(writer, colors);
            }
        }
        return helpLine.getCommandSpec().exitCodeOnUsageHelp();
    }
}
