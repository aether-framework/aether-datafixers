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

import com.google.gson.JsonElement;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.cli.format.FormatHandler;
import de.splatgames.aether.datafixers.cli.format.FormatRegistry;
import de.splatgames.aether.datafixers.cli.format.JsonGsonFormatHandler;
import org.jetbrains.annotations.NotNull;

/**
 * A format that reads and writes JSON as {@code json-gson} does, except that reading a file with the text
 * {@code out of memory} ends with an {@link OutOfMemoryError} and one with the text {@code stack overflow} with a
 * {@link StackOverflowError}, as a file that is too large or nested too deeply for the JVM does.
 *
 * @author Erik Pförtner
 * @since 0.5.2
 */
public final class FailingFormatHandler implements FormatHandler<JsonElement> {

    /**
     * The ID of the format for {@code --format}.
     */
    public static final String ID = "test-failing";

    private final JsonGsonFormatHandler json = new JsonGsonFormatHandler();

    private FailingFormatHandler() {
        // Registered by register()
    }

    /**
     * Makes the format known to the command line. A second call replaces the first handler.
     */
    public static void register() {
        FormatRegistry.register(new FailingFormatHandler());
    }

    @Override
    @NotNull
    public String formatId() {
        return ID;
    }

    @Override
    @NotNull
    public String description() {
        return "JSON that fails for some files";
    }

    @Override
    @NotNull
    public String[] fileExtensions() {
        return new String[]{"failing"};
    }

    @Override
    @NotNull
    public DynamicOps<JsonElement> ops() {
        return this.json.ops();
    }

    @Override
    @NotNull
    public JsonElement parse(@NotNull final String content) {
        if (content.contains("out of memory")) {
            throw new OutOfMemoryError("Java heap space");
        }
        if (content.contains("stack overflow")) {
            throw new StackOverflowError();
        }
        return this.json.parse(content);
    }

    @Override
    @NotNull
    public String serialize(@NotNull final JsonElement data) {
        return this.json.serialize(data);
    }
}
