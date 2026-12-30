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

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import picocli.CommandLine;

import java.io.PrintWriter;
import java.io.StringWriter;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Checks how the command line prints errors in its arguments.
 *
 * @author Erik Pförtner
 * @since 0.5.3
 */
@DisplayName("Errors in the arguments of the command line")
class AetherCliArgumentErrorTest {

    @Test
    @DisplayName("an unknown option from a file name is printed neutralized, with the exit code of picocli")
    void unknownOptionNeutralized() {
        final CommandLine commandLine = AetherCli.newCommandLine();
        final StringWriter err = new StringWriter();
        commandLine.setErr(new PrintWriter(err));
        commandLine.getSubcommands().values().forEach(sub -> sub.setErr(new PrintWriter(err)));

        final int exitCode = commandLine.execute("validate", "--type", "t", "--bootstrap", "b", "--to", "1", "f.json",
                "-x\r\u001b[2KOK: y.json\n");

        assertThat(exitCode).isEqualTo(2);
        assertThat(err.toString()).startsWith("Unknown option: '-x\\u000D\\u001B[2KOK: y.json\\u000A'")
                .doesNotContain("\r", "\u001b");
    }
}
