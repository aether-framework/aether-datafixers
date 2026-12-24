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

package de.splatgames.aether.datafixers.examples.docs.types;

import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.result.DataResult;

public final class ReadFontSize {

    private ReadFontSize() {
    }

    // @start region="howto-result-chain"
    static DataResult<Integer> fontSize(Dynamic<?> settings) {
        return settings.getOptional("fontSize")
                .map(value -> value.asInt())
                .orElseGet(() -> DataResult.error("fontSize is missing"))
                .flatMap(ReadFontSize::checkRange)
                .mapError(message -> "Settings: " + message);
    }

    private static DataResult<Integer> checkRange(int size) {
        return size >= 6 && size <= 72
                ? DataResult.success(size)
                : DataResult.error("fontSize " + size + " is not between 6 and 72");
    }
    // @end

    // @start region="howto-result-use"
    static int fontSizeOrDefault(Dynamic<?> settings) {
        DataResult<Integer> size = fontSize(settings);
        size.ifError(System.out::println);
        return size.orElse(12);
    }
    // @end
}
