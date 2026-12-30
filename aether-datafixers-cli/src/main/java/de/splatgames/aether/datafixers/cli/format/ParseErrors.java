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



package de.splatgames.aether.datafixers.cli.format;

import com.fasterxml.jackson.core.JsonLocation;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.exc.StreamConstraintsException;
import org.jetbrains.annotations.NotNull;
import org.yaml.snakeyaml.error.Mark;
import org.yaml.snakeyaml.error.MarkedYAMLException;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Describes why a parser refused its input, without the content of the input.
 *
 * <p>The messages of Jackson, Gson and SnakeYAML quote tokens, numbers, keys and lines of the input. The format
 * handlers report only the kind of the error, which is the simple name of the exception, and where it lies in the
 * input. A limit of a parser, such as the nesting depth or the length of a number, is named with its message, since
 * that message holds only the limit and no content.</p>
 *
 * @author Erik Pförtner
 * @since 0.5.1
 */
final class ParseErrors {

    /**
     * Where Gson puts the position of an error in its message.
     */
    private static final Pattern GSON_POSITION = Pattern.compile("line (\\d+) column (\\d+)");

    /**
     * Messages of SnakeYAML and of {@link YamlSnakeYamlFormatHandler} that name a limit and hold no content of the
     * input.
     */
    private static final Pattern SNAKEYAML_LIMIT = Pattern.compile(
            "The incoming YAML document exceeds the limit: \\d+ code points\\.?"
                    + "|Number of aliases for non-scalar nodes exceeds the specified max=\\d+"
                    + "|Nesting Depth exceeded max \\d+"
                    + "|An integer is longer than \\d+ characters"
                    + "|The keys of maps and the elements of sets that are lists, maps or sets hold more than \\d+"
                    + " values \\(reached at line \\d+, column \\d+\\)"
                    + "|The (?:map|set) at line \\d+, column \\d+ has more than \\d+ (?:keys|elements) with the same"
                    + " hash code that Java cannot keep apart quickly"
                    + "|The merge keys of the document bring in more than \\d+ entries and more than \\d+ times the"
                    + " \\d+ entries that it holds without them");

    /**
     * The longest message of a limit that is reported.
     */
    private static final int MAX_LIMIT_MESSAGE = 200;

    /**
     * Private constructor, this class has only static methods.
     */
    private ParseErrors() {
        // Static methods only
    }

    /**
     * Describes an error of a parser.
     *
     * @param error the error of the parser; must not be {@code null}
     * @return the kind of the error and, if known, its line and column; never {@code null}
     */
    @NotNull
    static String describe(@NotNull final Throwable error) {
        final String kind = error.getClass().getSimpleName();
        if (error instanceof StreamConstraintsException limit && limit.getOriginalMessage() != null) {
            return kind + ": " + shorten(limit.getOriginalMessage()) + at(limit.getLocation());
        }
        if (error instanceof JsonProcessingException jackson) {
            return kind + at(jackson.getLocation());
        }
        if (error instanceof MarkedYAMLException yaml) {
            final Mark mark = yaml.getProblemMark();
            return kind + (mark == null ? "" : " at line " + (mark.getLine() + 1) + ", column " + (mark.getColumn() + 1));
        }
        final String message = error.getMessage();
        if (message != null && SNAKEYAML_LIMIT.matcher(message).matches()) {
            return kind + ": " + shorten(message);
        }
        if (message != null) {
            final Matcher position = GSON_POSITION.matcher(message);
            if (position.find()) {
                return kind + " at line " + position.group(1) + ", column " + position.group(2);
            }
        }
        return kind;
    }

    /**
     * Names a position of Jackson.
     */
    @NotNull
    private static String at(final JsonLocation location) {
        if (location == null || location.getLineNr() <= 0) {
            return "";
        }
        return " at line " + location.getLineNr() + ", column " + location.getColumnNr();
    }

    /**
     * Keeps at most {@link #MAX_LIMIT_MESSAGE} characters of a message.
     */
    @NotNull
    private static String shorten(@NotNull final String message) {
        return message.length() <= MAX_LIMIT_MESSAGE ? message : message.substring(0, MAX_LIMIT_MESSAGE) + " ...";
    }
}
