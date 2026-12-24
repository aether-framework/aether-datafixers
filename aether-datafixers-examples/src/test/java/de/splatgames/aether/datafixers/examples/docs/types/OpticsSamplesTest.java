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

import de.splatgames.aether.datafixers.examples.docs.types.SettingsOptics.FileEntry;
import de.splatgames.aether.datafixers.examples.docs.types.SettingsOptics.ProjectEntry;
import de.splatgames.aether.datafixers.examples.docs.types.SettingsOptics.Settings;
import de.splatgames.aether.datafixers.examples.docs.types.SettingsOptics.Window;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class OpticsSamplesTest {

    private final Settings settings = new Settings("dark", new Window(1280, 800));

    @Test
    void lensAndAffine() {
        assertThat(SettingsOptics.widen(settings))
                .isEqualTo(new Settings("dark", new Window(1480, 800)));
        assertThat(SettingsOptics.WINDOW_WIDTH.getOption(settings)).contains(1280);
    }

    @Test
    void prismAndTraversal() {
        assertThat(SettingsOptics.archiveAll(List.of(
                new FileEntry("notes.md"), new ProjectEntry("blog"))))
                .containsExactly(new FileEntry("archive/notes.md"), new ProjectEntry("blog"));
    }
}
