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

package de.splatgames.aether.datafixers.examples.docs.tutorial.part5;

import de.splatgames.aether.datafixers.examples.docs.tutorial.part4.SettingsFile;

// @start region="tutorial-5-test-imports"
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
// @end

// @start region="tutorial-5-test"
class OldSettingsTest {

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 4})
    void everyOldFileLoads(int version) throws Exception {
        JsonObject loaded = SettingsFile.load(
                resource("settings-v" + version + ".json"));

        String expected = Files.readString(
                resource("settings-v" + version + "-loaded.json"));
        assertEquals(JsonParser.parseString(expected), loaded);
    }
    // @end

    // @start region="tutorial-5-unexpected"
    @Test
    void unexpectedAutoSaveValueIsKept() throws Exception {
        JsonObject loaded = SettingsFile.load(resource("settings-unexpected.json"));

        assertEquals("sometimes", loaded.get("autoSave").getAsString());
    }
    // @end

    // @start region="tutorial-5-resource"
    private static Path resource(String name) throws URISyntaxException {
        String path = "/old-settings/" + name;
        return Path.of(OldSettingsTest.class.getResource(path).toURI());
    }
    // @end
}
