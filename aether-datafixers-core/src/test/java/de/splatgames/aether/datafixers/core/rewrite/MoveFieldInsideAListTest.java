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

package de.splatgames.aether.datafixers.core.rewrite;

import com.google.gson.JsonParser;
import de.splatgames.aether.datafixers.api.rewrite.Rules;
import de.splatgames.aether.datafixers.core.testsupport.RuleHarness;
import de.splatgames.aether.datafixers.core.testsupport.RuleHarness.Outcome;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertAll;

/**
 * Literal cases of {@code Rules.moveField} with paths through lists, in Gson and in Jackson: inside one list the value
 * is taken out and put in again at the target index, so it ends at the target and nothing is replaced; between two
 * different lists the value replaces the target entry; a target index that the list does not have changes nothing.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("moveField with paths through lists")
class MoveFieldInsideAListTest {

    private static final String NO_ENTRY = "moveField(%s -> %s): nothing was changed, because %s is a list and has no"
            + " entry '%s'";
    private static final String REPLACED = "moveField(%s -> %s): '%s' already had another value, which was replaced"
            + " and is lost";

    @NotNull
    static Stream<Arguments> cases() {
        return Stream.of(
                // inside one list: the entry changes its place
                of("to the next index", "{'l':[1,2,3]}", "l.0", "l.1", "{'l':[2,1,3]}"),
                of("to the previous index", "{'l':[1,2,3]}", "l.1", "l.0", "{'l':[2,1,3]}"),
                of("from the end to the front", "{'l':[1,2,3]}", "l.2", "l.0", "{'l':[3,1,2]}"),
                of("from the front to the last index, which appends", "{'l':[1,2,3]}", "l.0", "l.2", "{'l':[2,3,1]}"),
                of("objects keep their fields", "{'l':[{'a':1},{'b':2},{'c':3}]}", "l.0", "l.2",
                        "{'l':[{'b':2},{'c':3},{'a':1}]}"),
                of("a list at the root", "[1,2,3]", "0", "2", "[2,3,1]"),
                of("entries of an inner list", "{'l':[[1,2],[3]]}", "l.0.1", "l.0.0", "{'l':[[2,1],[3]]}"),
                of("a whole inner list", "{'l':[[1,2],[3]]}", "l.0", "l.1", "{'l':[[3],[1,2]]}"),
                of("the same entry", "{'l':[1,2,3]}", "l.1", "l.1", "{'l':[1,2,3]}"),
                of("a source that does not exist", "{'l':[1]}", "l.5", "l.0", "{'l':[1]}"),

                // a target index the list does not have before the move
                of("an index equal to the size", "{'l':[1,2,3]}", "l.0", "l.3", "{'l':[1,2,3]}",
                        noEntry("l.0", "l.3", "'l'", "3")),
                of("an index far beyond the end", "{'l':[1,2,3]}", "l.0", "l.99", "{'l':[1,2,3]}",
                        noEntry("l.0", "l.99", "'l'", "99")),
                of("a segment that is no index", "{'l':[1,2,3]}", "l.0", "l.01", "{'l':[1,2,3]}",
                        noEntry("l.0", "l.01", "'l'", "01")),
                of("the size of a list at the root", "[1,2]", "1", "2", "[1,2]",
                        noEntry("1", "2", "the data", "2")),
                of("the only entry to index 1", "{'l':[1]}", "l.0", "l.1", "{'l':[1]}",
                        noEntry("l.0", "l.1", "'l'", "1")),

                // a target inside an entry of the same list: the indexes are those after the source is out
                of("into a later entry", "{'l':[1,{},{}]}", "l.0", "l.1.x", "{'l':[{},{'x':1}]}"),
                of("into an earlier entry", "{'l':[{},2,3]}", "l.2", "l.0.x", "{'l':[{'x':3},2]}"),
                of("into the last entry, which has moved forward", "{'l':[1,2,{}]}", "l.0", "l.2.x",
                        "{'l':[1,2,{}]}", noEntry("l.0", "l.2.x", "'l'", "2")),

                // two different lists: the target entry is replaced
                of("from one list to another", "{'a':[1,2],'b':[3,4]}", "a.0", "b.1", "{'a':[2],'b':[3,1]}",
                        String.format(REPLACED, "a.0", "b.1", "b.1")),
                of("between inner lists of two entries", "{'l':[[1,2],[3,4]]}", "l.0.0", "l.1.1",
                        "{'l':[[2],[3,1]]}", String.format(REPLACED, "l.0.0", "l.1.1", "l.1.1")));
    }

    @NotNull
    private static Arguments of(@NotNull final String name,
                                @NotNull final String input,
                                @NotNull final String source,
                                @NotNull final String target,
                                @NotNull final String expected,
                                @NotNull final String... warnings) {
        return Arguments.of(Named.of(name + ": " + source + " -> " + target + " on " + input, input), source, target,
                expected, List.of(warnings));
    }

    @NotNull
    private static String noEntry(@NotNull final String source,
                                  @NotNull final String target,
                                  @NotNull final String list,
                                  @NotNull final String segment) {
        return String.format(NO_ENTRY, source, target, list, segment);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cases")
    @DisplayName("moves the value as the documentation says, in Gson and in Jackson")
    void moves(@NotNull final String input,
               @NotNull final String source,
               @NotNull final String target,
               @NotNull final String expected,
               @NotNull final List<String> warnings) {
        final List<Outcome> outcomes = RuleHarness.both(ops -> Rules.moveField(ops, source, target),
                JsonParser.parseString(input.replace('\'', '"')));

        final String json = RuleHarness.canonical(expected.replace('\'', '"'));
        assertAll(outcomes.stream().map(outcome -> () -> {
            assertThat(outcome.json()).isEqualTo(json);
            assertThat(outcome.warnings()).isEqualTo(warnings);
        }));
    }
}
