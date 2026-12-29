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

package de.splatgames.aether.datafixers.spring.autoconfigure;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.dataformat.toml.TomlMapper;
import com.fasterxml.jackson.dataformat.xml.XmlMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;
import de.splatgames.aether.datafixers.codec.json.jackson.JacksonJsonOps;
import de.splatgames.aether.datafixers.codec.toml.jackson.JacksonTomlOps;
import de.splatgames.aether.datafixers.codec.xml.jackson.JacksonXmlOps;
import de.splatgames.aether.datafixers.codec.yaml.jackson.JacksonYamlOps;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests which mapper beans of an application the ops beans use.
 */
@DisplayName("DynamicOpsAutoConfiguration")
@ExtendWith(OutputCaptureExtension.class)
class DynamicOpsAutoConfigurationTest {

    private static final String SEVERAL = "without a primary one";

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(DynamicOpsAutoConfiguration.class));

    private final ObjectMapper json = new ObjectMapper();
    private final JsonMapper jsonMapper = JsonMapper.builder().build();
    private final YAMLMapper yaml = new YAMLMapper();
    private final TomlMapper toml = new TomlMapper();
    private final XmlMapper xml = new XmlMapper();

    private static <M extends ObjectMapper> ApplicationContextRunner with(final ApplicationContextRunner runner,
                                                                         final String name,
                                                                         final Class<M> type,
                                                                         final M mapper,
                                                                         final boolean primary) {
        return runner.withBean(name, type, () -> mapper, definition -> definition.setPrimary(primary));
    }

    private static void check(final ApplicationContextRunner runner, final Consumer<JacksonJsonOps> check) {
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            check.accept(context.getBean(JacksonJsonOps.class));
        });
    }

    @Test
    @DisplayName("without a mapper bean every format uses its default")
    void noMapper() {
        this.runner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context.getBean(JacksonJsonOps.class)).isSameAs(JacksonJsonOps.INSTANCE);
            assertThat(context.getBean(JacksonYamlOps.class)).isSameAs(JacksonYamlOps.INSTANCE);
            assertThat(context.getBean(JacksonTomlOps.class)).isSameAs(JacksonTomlOps.INSTANCE);
            assertThat(context.getBean(JacksonXmlOps.class)).isSameAs(JacksonXmlOps.INSTANCE);
        });
    }

    @Test
    @DisplayName("each format uses the mapper of its own format")
    void eachFormatItsOwnMapper(final CapturedOutput output) {
        this.runner.withBean("a", YAMLMapper.class, () -> this.yaml)
                .withBean("b", TomlMapper.class, () -> this.toml)
                .withBean("c", XmlMapper.class, () -> this.xml)
                .withBean("d", ObjectMapper.class, () -> this.json)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean(JacksonJsonOps.class).mapper()).isSameAs(this.json);
                    assertThat(context.getBean(JacksonYamlOps.class).mapper()).isSameAs(this.yaml);
                    assertThat(context.getBean(JacksonTomlOps.class).mapper()).isSameAs(this.toml);
                    assertThat(context.getBean(JacksonXmlOps.class).mapper()).isSameAs(this.xml);
                });
        assertThat(output).doesNotContain(SEVERAL);
    }

    @Test
    @DisplayName("JSON does not use a mapper of another format")
    void jsonIgnoresOtherFormats() {
        final Consumer<JacksonJsonOps> isDefault = ops -> assertThat(ops).isSameAs(JacksonJsonOps.INSTANCE);

        check(this.runner.withBean(YAMLMapper.class, () -> this.yaml), isDefault);
        check(this.runner.withBean(TomlMapper.class, () -> this.toml), isDefault);
        check(this.runner.withBean(XmlMapper.class, () -> this.xml), isDefault);
        check(this.runner.withBean(ObjectMapper.class, () -> new ObjectMapper(new YAMLFactory())), isDefault);
        check(this.runner.withBean(YAMLMapper.class, () -> this.yaml).withBean(TomlMapper.class, () -> this.toml),
                isDefault);
        check(with(this.runner, "yaml", YAMLMapper.class, this.yaml, true), isDefault);
    }

    @Test
    @DisplayName("JSON uses the only JSON mapper, also beside a primary mapper of another format")
    void jsonFindsItsMapper() {
        check(this.runner.withBean(JsonMapper.class, () -> this.jsonMapper),
                ops -> assertThat(ops.mapper()).isSameAs(this.jsonMapper));
        final ObjectMapper ownFactory = new ObjectMapper(new JsonFactory() {
        });
        check(this.runner.withBean(ObjectMapper.class, () -> ownFactory),
                ops -> assertThat(ops.mapper()).isSameAs(ownFactory));
        check(with(this.runner, "yaml", YAMLMapper.class, this.yaml, true).withBean(ObjectMapper.class, () -> this.json),
                ops -> assertThat(ops.mapper()).isSameAs(this.json));
        check(with(with(this.runner, "yaml", YAMLMapper.class, this.yaml, true), "json", ObjectMapper.class, this.json,
                true), ops -> assertThat(ops.mapper()).isSameAs(this.json));
    }

    @Test
    @DisplayName("the primary one of several JSON mappers is used, or the one that is named objectMapper")
    void severalJsonMappersWithAChoice(final CapturedOutput output) {
        check(with(this.runner.withBean(JsonMapper.class, () -> this.jsonMapper)
                        .withBean(YAMLMapper.class, () -> this.yaml), "main", ObjectMapper.class, this.json, true),
                ops -> assertThat(ops.mapper()).isSameAs(this.json));
        check(this.runner.withBean("other", JsonMapper.class, () -> this.jsonMapper)
                        .withBean("objectMapper", ObjectMapper.class, () -> this.json),
                ops -> assertThat(ops.mapper()).isSameAs(this.json));
        assertThat(output).doesNotContain(SEVERAL);
    }

    @Test
    @DisplayName("several mappers without a primary one do not stop the start, and a warning says so")
    void severalMappersWithoutAChoice(final CapturedOutput output) {
        this.runner.withBean("a", ObjectMapper.class, () -> this.json)
                .withBean("b", JsonMapper.class, () -> this.jsonMapper)
                .withBean("c", YAMLMapper.class, () -> this.yaml)
                .withBean("d", YAMLMapper.class, YAMLMapper::new)
                .withBean("e", TomlMapper.class, () -> this.toml)
                .withBean("f", TomlMapper.class, TomlMapper::new)
                .withBean("g", XmlMapper.class, () -> this.xml)
                .withBean("h", XmlMapper.class, XmlMapper::new)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean(JacksonJsonOps.class)).isSameAs(JacksonJsonOps.INSTANCE);
                    assertThat(context.getBean(JacksonYamlOps.class)).isSameAs(JacksonYamlOps.INSTANCE);
                    assertThat(context.getBean(JacksonTomlOps.class)).isSameAs(JacksonTomlOps.INSTANCE);
                    assertThat(context.getBean(JacksonXmlOps.class)).isSameAs(JacksonXmlOps.INSTANCE);
                });
        assertThat(output.getAll().split(SEVERAL, -1)).hasSize(5);
    }

    @Test
    @DisplayName("the primary one of several YAML mappers is used")
    void primaryYamlMapper() {
        with(this.runner.withBean("other", YAMLMapper.class, YAMLMapper::new), "main", YAMLMapper.class, this.yaml, true)
                .run(context -> assertThat(context.getBean(JacksonYamlOps.class).mapper()).isSameAs(this.yaml));
    }
}
