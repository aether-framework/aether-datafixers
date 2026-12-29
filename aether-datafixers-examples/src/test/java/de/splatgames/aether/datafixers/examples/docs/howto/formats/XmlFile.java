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

package de.splatgames.aether.datafixers.examples.docs.howto.formats;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.TaggedDynamic;
import de.splatgames.aether.datafixers.codec.xml.jackson.JacksonXmlOps;
import de.splatgames.aether.datafixers.core.AetherDataFixer;

import java.io.IOException;

/** XML: the version is read from the file and written back. */
public final class XmlFile {

    private XmlFile() {
    }

    // @start region="howto-formats-xml-version"
    public static String migrateFile(AetherDataFixer fixer, String text)
            throws IOException {
        JacksonXmlOps ops = JacksonXmlOps.INSTANCE;
        JsonNode old = ops.mapper().readTree(text);
        DataVersion stored = new DataVersion(
                Integer.parseInt(old.path("version").asText()));
        DataVersion current = fixer.currentVersion();

        TaggedDynamic updated = fixer.update(
                new TaggedDynamic(new TypeReference("settings"),
                        new Dynamic<>(ops, old)),
                stored, current);
        ObjectNode migrated = (ObjectNode) updated.value().value();
        migrated.put("version", current.getVersion());
        return ops.mapper().writerWithDefaultPrettyPrinter()
                .withRootName("settings")
                .writeValueAsString(migrated);
    }
    // @end
}
