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

package de.splatgames.aether.datafixers.examples.docs;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Compares the page "Packages for imports" with the imports of all documentation samples.
 *
 * <p>The page must name every class that a sample region uses, with its package, and no other class. If the test
 * fails, copy the expected rows from its message into the page.</p>
 */
class PackagesPageTest {

    private static final String PAGE = "docs/topics/reference/packages-for-imports.topic";
    private static final String LIBRARY = "de.splatgames.aether.datafixers.";
    private static final Map<String, String> MODULES = Map.of(
            "aether-datafixers-examples", "examples",
            "aether-datafixers-spring-boot-starter", "spring",
            "aether-datafixers-cli", "cli");

    private static final Pattern REGION = Pattern.compile(
            "^\\s*// @start region=\"[^\"]+\"\\s*$(.*?)^\\s*// @end", Pattern.MULTILINE | Pattern.DOTALL);
    private static final Pattern IMPORT = Pattern.compile(
            "^\\s*import (?:static )?((?:[a-z][\\w]*\\.)+)([A-Z]\\w*)(?:\\.([\\w.]+))?;", Pattern.MULTILINE);
    private static final Pattern ROW = Pattern.compile("<tr><td><code>([\\w.]+)</code></td>\\s*<td>(.*?)</td></tr>",
            Pattern.DOTALL);
    private static final Pattern CODE = Pattern.compile("<code>(\\w+)</code>");

    @Test
    void namesThePackageOfEveryClassInTheSamples() throws IOException {
        Path root = root();
        Map<String, TreeSet<String>> library = new TreeMap<>();
        Map<String, TreeSet<String>> others = new TreeMap<>();
        for (Path source : sources(root)) {
            collect(Files.readString(source), library, others);
        }
        assertThat(library).containsKeys("api", "core");

        String page = Files.readString(root.resolve(PAGE));
        assertThat(rows(chapter(page, "library"))).isEqualTo(rows(library));
        assertThat(rows(chapter(page, "other-libraries"))).isEqualTo(rows(others));
    }

    private static void collect(String source, Map<String, TreeSet<String>> library,
                                Map<String, TreeSet<String>> others) {
        String shown = REGION.matcher(source).results().map(region -> region.group(1))
                .collect(Collectors.joining("\n"));
        String code = IMPORT.matcher(shown).replaceAll("");
        for (MatchResult found : IMPORT.matcher(source).results().toList()) {
            String name = found.group(3) == null ? found.group(2) : found.group(3);
            String packageName = found.group(1).substring(0, found.group(1).length() - 1);
            if (packageName.startsWith("java.") || packageName.startsWith(LIBRARY + "examples")
                    || packageName.contains(".docs") || !uses(code, name)) {
                continue;
            }
            boolean own = found.group(1).startsWith(LIBRARY);
            (own ? library : others)
                    .computeIfAbsent(own ? packageName.substring(LIBRARY.length()) : packageName, key -> new TreeSet<>())
                    .add(found.group(2));
        }
    }

    private static boolean uses(String code, String name) {
        return Pattern.compile("\\b" + Pattern.quote(name) + "\\b").matcher(code).find();
    }

    private static String rows(Map<String, TreeSet<String>> classes) {
        return classes.entrySet().stream()
                .map(row -> "<tr><td><code>" + row.getKey() + "</code></td><td>" + row.getValue().stream()
                        .map(name -> "<code>" + name + "</code>").collect(Collectors.joining(", ")) + "</td></tr>")
                .collect(Collectors.joining("\n"));
    }

    /** Reads the rows of the page back, so that line breaks in the topic do not matter. */
    private static String rows(String chapter) {
        Map<String, TreeSet<String>> classes = new TreeMap<>();
        Matcher row = ROW.matcher(chapter);
        while (row.find()) {
            classes.computeIfAbsent(row.group(1), key -> new TreeSet<>())
                    .addAll(CODE.matcher(row.group(2)).results().map(name -> name.group(1)).toList());
        }
        return rows(classes);
    }

    private static String chapter(String page, String id) {
        int start = page.indexOf("id=\"" + id + "\"");
        assertThat(start).as("chapter " + id).isNotNegative();
        return page.substring(start, page.indexOf("</chapter>", start));
    }

    private static List<Path> sources(Path root) throws IOException {
        TreeSet<Path> sources = new TreeSet<>();
        for (Map.Entry<String, String> module : MODULES.entrySet()) {
            Path docs = root.resolve(module.getKey())
                    .resolve("src/test/java/de/splatgames/aether/datafixers/" + module.getValue() + "/docs");
            assertThat(docs).isDirectory();
            try (Stream<Path> files = Files.walk(docs)) {
                files.filter(file -> file.toString().endsWith(".java")).forEach(sources::add);
            }
        }
        return List.copyOf(sources);
    }

    private static Path root() {
        Path folder = Path.of("").toAbsolutePath();
        while (folder != null && !Files.exists(folder.resolve(PAGE))) {
            folder = folder.getParent();
        }
        assertThat(folder).as("folder that contains " + PAGE).isNotNull();
        return folder;
    }
}
