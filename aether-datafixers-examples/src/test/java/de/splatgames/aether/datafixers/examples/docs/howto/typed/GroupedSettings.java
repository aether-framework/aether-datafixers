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

package de.splatgames.aether.datafixers.examples.docs.howto.typed;

import de.splatgames.aether.datafixers.api.codec.Codec;
import de.splatgames.aether.datafixers.api.codec.Codecs;
import de.splatgames.aether.datafixers.api.codec.MapCodec;
import de.splatgames.aether.datafixers.api.codec.RecordCodecBuilder;

// @start region="howto-typed-many-fields"
public record GroupedSettings(Look look, Saving saving) {

    public static final Codec<GroupedSettings> CODEC =
            RecordCodecBuilder.create(settings -> settings.group(
                    Look.CODEC.forGetter(GroupedSettings::look),
                    Saving.CODEC.forGetter(GroupedSettings::saving)
            ).apply(settings, GroupedSettings::new));

    public record Look(String theme, int fontSize) {
        static final MapCodec<Look> CODEC =
                RecordCodecBuilder.mapCodec(look -> look.group(
                        Codecs.STRING.fieldOf("theme")
                                .forGetter(Look::theme),
                        Codecs.INT.fieldOf("fontSize")
                                .forGetter(Look::fontSize)
                ).apply(look, Look::new));
    }

    public record Saving(boolean autoSave, int interval) {
        static final MapCodec<Saving> CODEC =
                RecordCodecBuilder.mapCodec(saving -> saving.group(
                        Codecs.BOOL.fieldOf("autoSave")
                                .forGetter(Saving::autoSave),
                        Codecs.INT.fieldOf("interval")
                                .forGetter(Saving::interval)
                ).apply(saving, Saving::new));
    }
}
// @end
