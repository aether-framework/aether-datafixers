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


package de.splatgames.aether.datafixers.core.testsupport;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.api.rewrite.RuleWarnings;
import de.splatgames.aether.datafixers.api.rewrite.TypeRewriteRule;
import de.splatgames.aether.datafixers.api.type.Type;
import de.splatgames.aether.datafixers.api.type.Typed;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.codec.json.jackson.JacksonJsonOps;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Optional;
import java.util.function.Function;

/**
 * Applies a rule to raw data the way a fix does, with Gson and with Jackson, and returns the result as JSON text
 * together with the warnings.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
public final class RuleHarness {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private RuleHarness() {
        // static helpers only
    }

    /**
     * The outcome of one rule on one tree.
     *
     * @param matched  whether the rule matched
     * @param json     the resulting data as compact JSON text, keys in their order
     * @param warnings the warnings of the rule
     */
    public record Outcome(boolean matched, @NotNull String json, @NotNull List<String> warnings) {
    }

    /**
     * Applies a rule made for Gson to a tree and checks that the tree itself is not changed.
     *
     * @param rule  the rule
     * @param input the data, left unchanged
     * @return the outcome
     */
    @NotNull
    public static Outcome gson(@NotNull final TypeRewriteRule rule, @NotNull final JsonElement input) {
        final String before = input.toString();
        final RecordingContext context = new RecordingContext();
        final Typed<?> typed = new Typed<>(Type.PASSTHROUGH, new Dynamic<JsonElement>(GsonOps.INSTANCE, input));
        final Optional<Typed<?>> result = RuleWarnings.callWith(context, () -> rule.rewrite(typed.type(), typed));
        if (!input.toString().equals(before)) {
            throw new AssertionError("the rule changed its input: " + before + " became " + input);
        }
        final Object value = result.<Object>map(t -> ((Dynamic<?>) t.value()).value()).orElse(input);
        return new Outcome(result.isPresent(), canonical(value.toString()), context.warnings());
    }

    /**
     * Applies a rule made for Jackson to the same data, given as Gson tree.
     *
     * @param rule  the rule
     * @param input the data as Gson tree
     * @return the outcome
     */
    @NotNull
    public static Outcome jackson(@NotNull final TypeRewriteRule rule, @NotNull final JsonElement input) {
        final JsonNode node = toJackson(input);
        final String before = node.toString();
        final RecordingContext context = new RecordingContext();
        final Typed<?> typed = new Typed<>(Type.PASSTHROUGH, new Dynamic<JsonNode>(JacksonJsonOps.INSTANCE, node));
        final Optional<Typed<?>> result = RuleWarnings.callWith(context, () -> rule.rewrite(typed.type(), typed));
        if (!node.toString().equals(before)) {
            throw new AssertionError("the rule changed its input: " + before + " became " + node);
        }
        final JsonNode value = result.map(t -> (JsonNode) ((Dynamic<?>) t.value()).value()).orElse(node);
        return new Outcome(result.isPresent(), canonical(value.toString()), context.warnings());
    }

    /**
     * Converts a Gson tree to a Jackson tree through its text.
     *
     * @param input the Gson tree
     * @return the Jackson tree
     */
    @NotNull
    public static JsonNode toJackson(@NotNull final JsonElement input) {
        try {
            return MAPPER.readTree(input.toString());
        } catch (final JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Writes JSON text in one canonical form, so that Gson and Jackson output compare equal.
     *
     * @param json JSON text
     * @return the same data written by Gson
     */
    @NotNull
    public static String canonical(@NotNull final String json) {
        return JsonParser.parseString(json).toString();
    }

    /**
     * Converts a Gson value to a value of the given ops, for the arguments of rules.
     *
     * @param ops   the target ops
     * @param value the Gson value
     * @return the value as dynamic of the ops
     */
    @NotNull
    @SuppressWarnings("unchecked")
    public static Dynamic<Object> value(@NotNull final DynamicOps<Object> ops, @NotNull final JsonElement value) {
        return (Dynamic<Object>) (Dynamic<?>) new Dynamic<>(GsonOps.INSTANCE, value).convert(ops);
    }

    /**
     * Returns the Gson ops typed for the factories of rules.
     *
     * @return the Gson ops
     */
    @NotNull
    @SuppressWarnings("unchecked")
    public static DynamicOps<Object> gsonOps() {
        return (DynamicOps<Object>) (DynamicOps<?>) GsonOps.INSTANCE;
    }

    /**
     * Returns the Jackson ops typed for the factories of rules.
     *
     * @return the Jackson ops
     */
    @NotNull
    @SuppressWarnings("unchecked")
    public static DynamicOps<Object> jacksonOps() {
        return (DynamicOps<Object>) (DynamicOps<?>) JacksonJsonOps.INSTANCE;
    }

    /**
     * Applies the rule a factory makes for Gson and for Jackson.
     *
     * @param factory creates the rule for the ops of a format
     * @param input   the data as Gson tree
     * @return the Gson outcome, then the Jackson outcome
     */
    @NotNull
    public static List<Outcome> both(@NotNull final Function<DynamicOps<Object>, TypeRewriteRule> factory,
                                     @NotNull final JsonElement input) {
        return List.of(gson(factory.apply(gsonOps()), input), jackson(factory.apply(jacksonOps()), input));
    }
}
