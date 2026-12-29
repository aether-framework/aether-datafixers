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

import de.splatgames.aether.datafixers.examples.docs.howto.optics.EditorOptics.FileTheme;
import de.splatgames.aether.datafixers.examples.docs.howto.optics.EditorOptics.NamedTheme;
import de.splatgames.aether.datafixers.examples.docs.howto.optics.EditorOptics.Settings;
import de.splatgames.aether.datafixers.examples.docs.howto.optics.EditorOptics.Window;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** What each optic reaches in settings that have every part and in settings that lack some. */
class EditorOpticsTest {

    private static final Window WINDOW = new Window(1280, 800);

    private final Settings full = new Settings(
            WINDOW, " Ada ", new FileTheme("my.css"), List.of("docs\\a.md", "b.md"));
    private final Settings sparse = new Settings(
            WINDOW, null, new NamedTheme("dark"), List.of());

    @Test
    void lensAlwaysReachesItsPart() {
        assertThat(EditorOptics.widen(full).window()).isEqualTo(new Window(1480, 800));
        assertThat(EditorOptics.widen(sparse))
                .isEqualTo(new Settings(new Window(1480, 800), null, sparse.theme(), List.of()));
        assertThat(full.window()).isEqualTo(WINDOW);
        assertThat(EditorOptics.widenByHand(full)).isEqualTo(EditorOptics.widen(full));
        assertThat(EditorOptics.resetWidth(EditorOptics.widen(full))).isEqualTo(full);
        assertThat(EditorOptics.WINDOW_WIDTH.id()).isEqualTo("window.width");
    }

    @Test
    void affineReachesNothingIfThePartIsMissing() {
        assertThat(EditorOptics.trimAuthor(full).author()).isEqualTo("Ada");
        assertThat(EditorOptics.trimAuthor(sparse)).isSameAs(sparse);
        assertThat(EditorOptics.AUTHOR.getOption(sparse)).isEmpty();
        assertThat(EditorOptics.AUTHOR.set(sparse, "Ada").author()).isEqualTo("Ada");
    }

    @Test
    void prismReachesOneKind() {
        assertThat(EditorOptics.moveToThemes(full.theme()))
                .isEqualTo(new FileTheme("themes/my.css"));
        assertThat(EditorOptics.moveToThemes(sparse.theme())).isSameAs(sparse.theme());
        assertThat(EditorOptics.FILE.set(sparse.theme(), new FileTheme("x.css")))
                .isSameAs(sparse.theme());
        assertThat(EditorOptics.FILE.reverseGet(new FileTheme("x.css")))
                .isEqualTo(new FileTheme("x.css"));
    }

    @Test
    void traversalReachesEveryEntry() {
        assertThat(EditorOptics.useSlashes(full).recent()).containsExactly("docs/a.md", "b.md");
        assertThat(EditorOptics.useSlashes(sparse)).isEqualTo(sparse);
        assertThat(EditorOptics.RECENT.toList(sparse)).isEmpty();
        assertThat(EditorOptics.RECENT.set(full, "x").recent()).containsExactly("x", "x");
    }

    @Test
    void isoGoesBothWaysAndGetterOnlyReads() {
        assertThat(EditorOptics.PATH.to(new FileTheme("my.css"))).isEqualTo("my.css");
        assertThat(EditorOptics.PATH.from("my.css")).isEqualTo(new FileTheme("my.css"));
        assertThat(EditorOptics.AREA.get(WINDOW)).isEqualTo(1024000);
        assertThat(EditorOptics.FILE.compose(EditorOptics.PATH).getOption(full.theme()))
                .contains("my.css");
    }

    @Test
    void lensAndPrismAsAffine() {
        assertThat(EditorOptics.THEME_FILE.set(full, new FileTheme("new.css")).theme())
                .isEqualTo(new FileTheme("new.css"));
        assertThat(EditorOptics.THEME_FILE.set(sparse, new FileTheme("new.css")))
                .isEqualTo(sparse);
        assertThat(EditorOptics.THEME_FILE.getOption(sparse)).isEmpty();
    }
}
