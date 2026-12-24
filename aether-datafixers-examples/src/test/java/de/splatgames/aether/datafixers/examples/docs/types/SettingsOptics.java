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

import de.splatgames.aether.datafixers.api.optic.Affine;
import de.splatgames.aether.datafixers.api.optic.Lens;
import de.splatgames.aether.datafixers.api.optic.Prism;
import de.splatgames.aether.datafixers.api.optic.Traversal;

import java.util.List;
import java.util.Optional;

public final class SettingsOptics {

    private SettingsOptics() {
    }

    // @start region="howto-optics-lens"
    record Settings(String theme, Window window) {
    }

    record Window(int width, int height) {
    }

    static final Lens<Settings, Settings, Window, Window> WINDOW = Lens.of("window",
            Settings::window,
            (settings, window) -> new Settings(settings.theme(), window));

    static final Lens<Window, Window, Integer, Integer> WIDTH = Lens.of("width",
            Window::width,
            (window, width) -> new Window(width, window.height()));

    static Settings widen(Settings settings) {
        return WINDOW.compose(WIDTH).modify(settings, width -> width + 200);
    }
    // @end

    // @start region="howto-optics-prism"
    sealed interface Entry permits FileEntry, ProjectEntry {
    }

    record FileEntry(String path) implements Entry {
    }

    record ProjectEntry(String folder) implements Entry {
    }

    static final Prism<Entry, Entry, FileEntry, FileEntry> FILE = Prism.of("file",
            entry -> entry instanceof FileEntry file
                    ? Optional.of(file)
                    : Optional.empty(),
            file -> file);

    static Entry archive(Entry entry) {
        return FILE.modify(entry, file -> new FileEntry("archive/" + file.path()));
    }
    // @end

    // @start region="howto-optics-traversal"
    static final Traversal<List<Entry>, List<Entry>, Entry, Entry> EACH =
            Traversal.of("each", List::stream,
                    (entries, change) -> entries.stream().map(change).toList());

    static List<Entry> archiveAll(List<Entry> entries) {
        return EACH.modify(entries, SettingsOptics::archive);
    }
    // @end

    // @start region="howto-optics-affine"
    static final Affine<Settings, Settings, Integer, Integer> WINDOW_WIDTH =
            Affine.fromLens(WINDOW).compose(Affine.fromLens(WIDTH));
    // @end
}
