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

package de.splatgames.aether.datafixers.examples.docs.howto.optics;

import de.splatgames.aether.datafixers.api.optic.Affine;
import de.splatgames.aether.datafixers.api.optic.Getter;
import de.splatgames.aether.datafixers.api.optic.Iso;
import de.splatgames.aether.datafixers.api.optic.Lens;
import de.splatgames.aether.datafixers.api.optic.Prism;
import de.splatgames.aether.datafixers.api.optic.Traversal;

import java.util.List;
import java.util.Optional;

/** One settings record and an optic for each kind of part it has. */
public final class EditorOptics {

    private EditorOptics() {
    }

    // @start region="optics-record"
    record Settings(
            Window window,        // always there
            String author,        // null if the user gave no name
            Theme theme,          // one of two kinds
            List<String> recent)  // any number of files
    {
    }

    record Window(int width, int height) {
    }

    sealed interface Theme permits NamedTheme, FileTheme {
    }

    record NamedTheme(String name) implements Theme {
    }

    record FileTheme(String path) implements Theme {
    }
    // @end

    // @start region="optics-by-hand"
    static Settings widenByHand(Settings settings) {
        Window old = settings.window();
        return new Settings(
                new Window(old.width() + 200, old.height()),
                settings.author(), settings.theme(), settings.recent());
    }
    // @end

    // @start region="optics-lens"
    static final Lens<Settings, Settings, Window, Window> WINDOW = Lens.of(
            "window",
            Settings::window,
            (settings, window) -> new Settings(
                    window, settings.author(),
                    settings.theme(), settings.recent()));

    static final Lens<Window, Window, Integer, Integer> WIDTH = Lens.of(
            "width",
            Window::width,
            (window, width) -> new Window(width, window.height()));

    static final Lens<Settings, Settings, Integer, Integer> WINDOW_WIDTH =
            WINDOW.compose(WIDTH);
    // @end

    // @start region="optics-lens-use"
    static Settings widen(Settings settings) {
        return WINDOW_WIDTH.modify(settings, width -> width + 200);
    }

    static Settings resetWidth(Settings settings) {
        return WINDOW_WIDTH.set(settings, 1280);
    }
    // @end

    // @start region="optics-affine"
    static final Affine<Settings, Settings, String, String> AUTHOR = Affine.of(
            "author",
            settings -> Optional.ofNullable(settings.author()),
            (settings, author) -> new Settings(
                    settings.window(), author,
                    settings.theme(), settings.recent()));

    static Settings trimAuthor(Settings settings) {
        return AUTHOR.modify(settings, String::strip);
    }
    // @end

    // @start region="optics-prism"
    static final Prism<Theme, Theme, FileTheme, FileTheme> FILE = Prism.of(
            "file",
            theme -> theme instanceof FileTheme file
                    ? Optional.of(file)
                    : Optional.empty(),
            file -> file);

    static Theme moveToThemes(Theme theme) {
        return FILE.modify(theme, file -> new FileTheme("themes/" + file.path()));
    }
    // @end

    // @start region="optics-traversal"
    static final Traversal<Settings, Settings, String, String> RECENT =
            Traversal.of("recent",
            settings -> settings.recent().stream(),
            (settings, change) -> new Settings(
                    settings.window(), settings.author(), settings.theme(),
                    settings.recent().stream().map(change).toList()));

    static Settings useSlashes(Settings settings) {
        return RECENT.modify(settings, path -> path.replace('\\', '/'));
    }
    // @end

    // @start region="optics-iso"
    static final Iso<FileTheme, FileTheme, String, String> PATH =
            Iso.of("path", FileTheme::path, FileTheme::new);

    static final Getter<Window, Integer> AREA =
            Getter.of("area", window -> window.width() * window.height());
    // @end

    // @start region="optics-mixed"
    static final Lens<Settings, Settings, Theme, Theme> THEME = Lens.of(
            "theme",
            Settings::theme,
            (settings, theme) -> new Settings(
                    settings.window(), settings.author(),
                    theme, settings.recent()));

    // The prism FILE as an affine, because a lens does not compose with a prism.
    static final Affine<Theme, Theme, FileTheme, FileTheme> FILE_AFFINE =
            Affine.of(FILE.id(), FILE::getOption, FILE::set);

    static final Affine<Settings, Settings, FileTheme, FileTheme> THEME_FILE =
            Affine.fromLens(THEME).compose(FILE_AFFINE);
    // @end
}
