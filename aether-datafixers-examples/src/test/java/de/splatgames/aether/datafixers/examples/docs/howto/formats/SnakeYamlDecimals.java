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

import java.math.BigDecimal;
import java.util.regex.Pattern;
import org.yaml.snakeyaml.DumperOptions;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.nodes.Node;
import org.yaml.snakeyaml.nodes.ScalarNode;
import org.yaml.snakeyaml.nodes.Tag;
import org.yaml.snakeyaml.representer.Representer;

/** SnakeYAML: a decimal that a double cannot hold is loaded as BigDecimal and dumped with all its digits. */
public final class SnakeYamlDecimals {

    private SnakeYamlDecimals() {
    }

    // @start region="howto-formats-snakeyaml-decimals"
    private static final Pattern DECIMAL =
            Pattern.compile("[-+]?[0-9]*\\.?[0-9]*([eE][-+]?[0-9]+)?");

    static final class ExactDecimals extends SafeConstructor {
        ExactDecimals() {
            super(new LoaderOptions());
            yamlConstructors.put(Tag.FLOAT, new ConstructYamlFloat() {
                @Override
                public Object construct(Node node) {
                    Double value = (Double) super.construct(node);
                    String text = constructScalar((ScalarNode) node)
                            .replace("_", "");
                    if (value.isNaN() || !DECIMAL.matcher(text).matches()) {
                        return value; // .nan, .inf, 1:30
                    }
                    BigDecimal exact = new BigDecimal(text);
                    boolean fits = exact.signum() == 0
                            || Double.isFinite(value) && exact.compareTo(
                                    new BigDecimal(value.toString())) == 0;
                    return fits ? value : exact;
                }
            });
        }
    }

    private static Yaml yaml() {
        DumperOptions style = new DumperOptions();
        style.setDefaultFlowStyle(DumperOptions.FlowStyle.BLOCK);
        return new Yaml(new ExactDecimals(), new Representer(style), style);
    }
    // @end

    public static Object load(String text) {
        return yaml().load(text);
    }

    public static String dump(Object data) {
        return yaml().dump(data);
    }
}
