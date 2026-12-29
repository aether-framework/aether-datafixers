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

import org.yaml.snakeyaml.DumperOptions;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.nodes.Node;
import org.yaml.snakeyaml.nodes.Tag;
import org.yaml.snakeyaml.representer.Representer;

/** SnakeYAML: every text, also with a NEL or a leading byte order mark, is read back as it was written. */
public final class SnakeYamlText {

    private SnakeYamlText() {
    }

    // @start region="howto-formats-snakeyaml-text"
    private static Yaml yaml() {
        DumperOptions style = new DumperOptions();
        style.setDefaultFlowStyle(DumperOptions.FlowStyle.BLOCK);
        style.setNonPrintableStyle(DumperOptions.NonPrintableStyle.ESCAPE);
        Representer quoteNel = new Representer(style) {
            @Override
            protected Node representScalar(
                    Tag tag, String value, DumperOptions.ScalarStyle how) {
                return super.representScalar(tag, value,
                        value.indexOf('\u0085') >= 0
                                ? DumperOptions.ScalarStyle.DOUBLE_QUOTED : how);
            }
        };
        return new Yaml(new SafeConstructor(new LoaderOptions()),
                quoteNel, style);
    }

    public static String dump(Object data) {
        String text = yaml().dump(data);
        return text.startsWith("\uFEFF") ? "---\n" + text : text;
    }
    // @end

    public static Object load(String text) {
        return yaml().load(text);
    }
}
