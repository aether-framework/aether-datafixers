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

package de.splatgames.aether.datafixers.spring;

import de.splatgames.aether.datafixers.spring.docs.settings.MigrationConfiguration;
import de.splatgames.aether.datafixers.spring.service.MigrationService;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.util.TestPropertyValues;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

import java.io.File;
import java.net.MalformedURLException;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Callable;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Starts the starter in a class loader that really lacks the optional classes, so that a class which needs one of them
 * cannot be linked either. A filtered class loader of the context does not show such errors.
 */
@DisplayName("Startup without optional classes")
class MissingClassesStartupTest {

    private static final String ACTUATE = "org.springframework.boot.actuate.";
    private static final String MICROMETER = "io.micrometer.";

    @Test
    @DisplayName("without actuator and Micrometer")
    void withoutActuator() throws Exception {
        assertThat(beansWithout(StartWithoutMeters.class, ACTUATE, MICROMETER))
                .contains("migrationService", "dataFixerRegistry")
                .doesNotContain("dataFixerEndpoint", "dataFixerHealthIndicator",
                        "dataFixerInfoContributor", "migrationMetrics");
    }

    @Test
    @DisplayName("with Micrometer but without actuator")
    void withoutActuatorButWithMicrometer() throws Exception {
        assertThat(beansWithout(StartWithMeters.class, ACTUATE))
                .contains("migrationService")
                .doesNotContain("dataFixerEndpoint", "migrationMetrics");
    }

    @Test
    @DisplayName("with actuator but without its health classes")
    void withoutHealthClasses() throws Exception {
        assertThat(beansWithout(StartWithMeters.class,
                ACTUATE + "health.", ACTUATE + "autoconfigure.health."))
                .contains("migrationService", "dataFixerEndpoint", "dataFixerInfoContributor", "migrationMetrics")
                .doesNotContain("dataFixerHealthIndicator");
    }

    @SuppressWarnings("unchecked")
    private static List<String> beansWithout(final Class<?> start, final String... hidden) throws Exception {
        final Thread thread = Thread.currentThread();
        final ClassLoader previous = thread.getContextClassLoader();
        try (HidingClassLoader loader = new HidingClassLoader(hidden)) {
            thread.setContextClassLoader(loader);
            return ((Callable<List<String>>) loader.loadClass(start.getName())
                    .getDeclaredConstructor().newInstance()).call();
        } finally {
            thread.setContextClassLoader(previous);
        }
    }

    /** Runs inside the class loader without the optional classes. */
    public static class StartWithoutMeters implements Callable<List<String>> {

        @Override
        public List<String> call() {
            try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
                TestPropertyValues.of("management.endpoints.web.exposure.include=*").applyTo(context);
                context.register(MigrationConfiguration.class, AetherDataFixersAutoConfiguration.class);
                customize(context);
                context.refresh();
                assertThat(context.getBean(MigrationService.class).getAvailableDomains()).containsExactly("default");
                return List.of(context.getBeanDefinitionNames());
            }
        }

        /**
         * Adds beans before the start.
         *
         * @param context the context that is not started yet
         */
        void customize(final AnnotationConfigApplicationContext context) {
            // Nothing to add
        }
    }

    /** Adds a meter registry of the application. */
    public static final class StartWithMeters extends StartWithoutMeters {

        @Override
        void customize(final AnnotationConfigApplicationContext context) {
            context.registerBean(SimpleMeterRegistry.class);
        }
    }

    /** Loads the class path of the test on its own, except for the hidden packages. */
    private static final class HidingClassLoader extends URLClassLoader {

        private final List<String> hidden;

        private HidingClassLoader(final String... hidden) {
            super(classPath(), ClassLoader.getPlatformClassLoader());
            this.hidden = List.of(hidden);
        }

        @Override
        protected Class<?> findClass(final String name) throws ClassNotFoundException {
            if (this.hidden.stream().anyMatch(name::startsWith)) {
                throw new ClassNotFoundException(name);
            }
            return super.findClass(name);
        }

        @Override
        public URL findResource(final String name) {
            final String className = name.replace('/', '.');
            return name.endsWith(".class") && this.hidden.stream().anyMatch(className::startsWith)
                    ? null
                    : super.findResource(name);
        }

        private static URL[] classPath() {
            final String path = System.getProperty("surefire.test.class.path", System.getProperty("java.class.path"));
            return Arrays.stream(path.split(File.pathSeparator)).map(entry -> {
                try {
                    return new File(entry).toURI().toURL();
                } catch (final MalformedURLException e) {
                    throw new IllegalStateException(e);
                }
            }).toArray(URL[]::new);
        }
    }
}
