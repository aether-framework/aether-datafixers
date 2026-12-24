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

package de.splatgames.aether.datafixers.examples.docs.howto;

import de.splatgames.aether.datafixers.api.codec.Codec;
import de.splatgames.aether.datafixers.api.codec.Codecs;
import de.splatgames.aether.datafixers.api.codec.RecordCodecBuilder;

// @start region="howto-record-codec"
public record Settings(String theme, int fontSize, Window window,
        String language) {

    public static final Codec<Settings> CODEC = RecordCodecBuilder.create(
            settings -> settings.group(
                    Codecs.STRING.fieldOf("theme").forGetter(Settings::theme),
                    Codecs.INT.fieldOf("fontSize")
                            .forGetter(Settings::fontSize),
                    Window.CODEC.fieldOf("window").forGetter(Settings::window),
                    Codecs.STRING.optionalFieldOf("language", "en")
                            .forGetter(Settings::language)
            ).apply(settings, Settings::new));

    public record Window(int width, int height) {

        public static final Codec<Window> CODEC = RecordCodecBuilder.create(
                window -> window.group(
                        Codecs.INT.fieldOf("width").forGetter(Window::width),
                        Codecs.INT.fieldOf("height").forGetter(Window::height)
                ).apply(window, Window::new));
    }
}
// @end
