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

package de.splatgames.aether.datafixers.examples.docs.howto.operate;

import de.splatgames.aether.datafixers.examples.docs.howto.SettingsStore;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Puts the copy of an older version back in place. */
public final class RestoreSettings {

    private RestoreSettings() {
    }

    // @start region="operate-restore"
    static void restore(Path file, Path copy) throws IOException {
        byte[] old = Files.readAllBytes(copy);
        if (Files.exists(file) && Files.mismatch(file, copy) != -1) {
            SettingsStore.keep(file, Files.readAllBytes(file), ".newer");
        }
        SettingsStore.replace(file, old);
    }
    // @end
}
