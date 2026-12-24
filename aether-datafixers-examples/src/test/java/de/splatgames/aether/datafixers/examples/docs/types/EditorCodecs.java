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

import de.splatgames.aether.datafixers.api.codec.Codec;
import de.splatgames.aether.datafixers.api.codec.Codecs;
import de.splatgames.aether.datafixers.api.util.Either;

import java.time.Duration;
import java.util.List;

public final class EditorCodecs {

    private EditorCodecs() {
    }

    // @start region="howto-codec-xmap"
    public static final Codec<Duration> SAVE_INTERVAL =
            Codecs.LONG.xmap(Duration::ofSeconds, Duration::toSeconds);
    // @end

    // @start region="howto-codec-range"
    public static final Codec<Integer> FONT_SIZE = Codecs.intRange(6, 72);
    // @end

    // @start region="howto-codec-two-shapes"
    // Reads "Fira Code" as well as ["Fira Code", "monospace"]. Writes a list.
    public static final Codec<List<String>> FONTS = Codecs.either(
            Codecs.STRING, Codecs.STRING.listOf()).xmap(
                    fonts -> fonts.fold(List::of, list -> list), Either::right);
    // @end
}
