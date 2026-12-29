/*
 * Copyright (c) 2025 Splatgames.de Software and Contributors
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

package de.splatgames.aether.datafixers.functional.build;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.NodeList;

import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.xpath.XPathConstants;
import javax.xml.xpath.XPathFactory;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Checks which modules a release publishes and what the BOM manages.
 */
@DisplayName("Published modules")
class PublishedModulesTest {

    private static final String GROUP = "de.splatgames.aether.datafixers";
    private static final String CENTRAL_PLUGIN = "/project/profiles/profile[id='release']/build/plugins"
            + "/plugin[artifactId='central-publishing-maven-plugin']";
    private static final Path ROOT = Path.of("..", "pom.xml");
    private static final Path BOM = Path.of("..", "aether-datafixers-bom", "pom.xml");

    /**
     * Reads the text of all elements that match an expression.
     *
     * @param pom        the POM to read
     * @param expression the XPath expression
     * @return the texts in document order
     */
    private static List<String> read(final Path pom, final String expression) throws Exception {
        final Document document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(pom.toFile());
        final NodeList nodes = (NodeList) XPathFactory.newInstance().newXPath()
                .evaluate(expression, document, XPathConstants.NODESET);
        final List<String> result = new ArrayList<>();
        for (int i = 0; i < nodes.getLength(); i++) {
            result.add(nodes.item(i).getTextContent().trim());
        }
        return result;
    }

    @Test
    @DisplayName("a release leaves out the examples, the functional tests, and the benchmarks")
    void internalModulesAreNotPublished() throws Exception {
        assertThat(read(ROOT, CENTRAL_PLUGIN + "/configuration/excludeArtifacts/*")).containsExactlyInAnyOrder(
                "aether-datafixers-examples", "aether-datafixers-functional-tests", "aether-datafixers-benchmarks");
    }

    @Test
    @DisplayName("the BOM manages every published module and nothing else")
    void bomManagesThePublishedModules() throws Exception {
        final List<String> published = read(ROOT, "/project/modules/module");
        published.removeAll(read(ROOT, CENTRAL_PLUGIN + "/configuration/excludeArtifacts/*"));
        published.remove("aether-datafixers-bom");

        // An import would take over the managed versions of a parent as well
        assertThat(read(BOM, "/project/parent")).isEmpty();
        final String managed = "/project/dependencyManagement/dependencies/dependency";
        assertThat(read(BOM, managed + "/groupId")).containsOnly(GROUP);
        assertThat(read(BOM, managed + "/version")).containsOnly("${project.version}");
        assertThat(read(BOM, managed + "/artifactId")).containsExactlyInAnyOrderElementsOf(published);
    }

    @Test
    @DisplayName("what the BOM repeats from the parent is the same there")
    void bomIsInLineWithTheParent() throws Exception {
        for (final String expression : List.of(
                "/project/groupId",
                "/project/version",
                "/project/url",
                "/project/licenses",
                "/project/developers",
                "/project/scm",
                "/project/properties/plugin.gpg.version",
                CENTRAL_PLUGIN + "/version",
                CENTRAL_PLUGIN + "/configuration/autoPublish")) {
            assertThat(read(BOM, expression)).as(expression).hasSize(1).isEqualTo(read(ROOT, expression));
        }
    }
}
