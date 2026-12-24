/*
 * Copyright (c) 2026 Splatgames.de Software and Contributors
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

package de.splatgames.aether.datafixers.examples.docs.howto.operate;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.StreamReadConstraints;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import de.splatgames.aether.datafixers.core.AetherDataFixer;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.events.AliasEvent;
import org.yaml.snakeyaml.events.Event;

import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;

/** Accepts settings that a stranger uploaded. */
public final class ImportSettings {

    private ImportSettings() {
    }

    // @start region="operate-import"
    private static final int MAX_BYTES = 100_000;
    private static final int MAX_DEPTH = 20;

    static JsonObject read(AetherDataFixer fixer, InputStream upload)
            throws IOException {
        byte[] bytes = upload.readNBytes(MAX_BYTES + 1);
        if (bytes.length > MAX_BYTES) {
            throw new IOException("The file is too large.");
        }

        try {
            String json = new String(bytes, StandardCharsets.UTF_8);
            JsonReader reader = new JsonReader(new StringReader(json));
            reader.setNestingLimit(MAX_DEPTH);
            JsonObject settings = JsonParser.parseReader(reader).getAsJsonObject();
            if (reader.peek() != JsonToken.END_DOCUMENT) {
                throw new IOException("There is text after the settings.");
            }
            int version = settings.get("version").getAsInt();
            if (version < 1 || version > fixer.currentVersion().getVersion()) {
                throw new IOException("Unknown settings version " + version);
            }
            return StoredVersion.migrate(fixer, settings);
        } catch (RuntimeException e) {
            throw new IOException("The file holds no valid settings.", e);
        }
    }
    // @end

    static ObjectMapper jackson() {
        // @start region="operate-jackson-limits"
        StreamReadConstraints limits = StreamReadConstraints.builder()
                .maxDocumentLength(100_000)
                .maxNestingDepth(20)
                .build();
        ObjectMapper mapper = new ObjectMapper(
                JsonFactory.builder().streamReadConstraints(limits).build());
        // @end
        return mapper;
    }

    // @start region="operate-snakeyaml-limits"
    static Object readYaml(String text) throws IOException {
        LoaderOptions limits = new LoaderOptions();
        limits.setCodePointLimit(100_000);
        limits.setNestingDepthLimit(20);
        limits.setMaxAliasesForCollections(0);
        limits.setAllowDuplicateKeys(false);
        Object settings = new Yaml(new SafeConstructor(limits)).load(text);

        // The option above does not count aliases for single values.
        for (Event event : new Yaml(limits).parse(new StringReader(text))) {
            if (event instanceof AliasEvent) {
                throw new IOException("YAML aliases are not accepted.");
            }
        }
        return settings;
    }
    // @end
}
