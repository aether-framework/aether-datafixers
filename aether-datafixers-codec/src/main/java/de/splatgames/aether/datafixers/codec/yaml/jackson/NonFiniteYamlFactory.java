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

package de.splatgames.aether.datafixers.codec.yaml.jackson;

import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.core.ObjectCodec;
import com.fasterxml.jackson.core.io.IOContext;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.fasterxml.jackson.dataformat.yaml.YAMLGenerator;
import com.fasterxml.jackson.dataformat.yaml.YAMLParser;
import com.fasterxml.jackson.dataformat.yaml.util.StringQuotingChecker;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.yaml.snakeyaml.events.ScalarEvent;

import java.io.CharArrayReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.io.Serial;
import java.io.Writer;
import java.util.Locale;

/**
 * A YAML factory that reads and writes infinite numbers and NaN in the spelling of YAML.
 *
 * <p>Jackson writes them as {@code Infinity} and {@code NaN}, which YAML reads as text, and it fails for
 * {@code .inf} and {@code .nan} in a file. The factory also puts a name in double quotes if it holds a character
 * that YAML 1.1 reads as a line break, so that the name is read back unchanged. Everything else is the same as in
 * {@link YAMLFactory}.</p>
 *
 * @author Erik Pförtner
 * @see JacksonYamlOps#INSTANCE
 * @since 1.0.0
 */
final class NonFiniteYamlFactory extends YAMLFactory {

    /**
     * A factory can be serialized.
     */
    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * Creates a factory with the default settings of Jackson.
     */
    NonFiniteYamlFactory() {
        super();
    }

    /**
     * Creates a copy of a factory.
     *
     * @param source the factory with the settings
     */
    private NonFiniteYamlFactory(@NotNull final NonFiniteYamlFactory source) {
        super(source, null);
    }

    /**
     * {@inheritDoc}
     *
     * @return a factory with the same behaviour and settings; never {@code null}
     */
    @NotNull
    @Override
    public YAMLFactory copy() {
        return new NonFiniteYamlFactory(this);
    }

    /**
     * Returns this factory when it is deserialized. The one of {@link YAMLFactory} would return a factory
     * without the changes of this class.
     *
     * @return a new factory with the same settings; never {@code null}
     */
    @NotNull
    @Serial
    @Override
    protected Object readResolve() {
        return new NonFiniteYamlFactory(this);
    }

    @NotNull
    @Override
    protected YAMLParser _createParser(@NotNull final InputStream input,
                                       @NotNull final IOContext context) throws IOException {
        return _createParser(_createReader(input, null, context), context);
    }

    @NotNull
    @Override
    protected YAMLParser _createParser(@NotNull final Reader reader, @NotNull final IOContext context) {
        return new Parser(context, this, reader);
    }

    @NotNull
    @Override
    protected YAMLParser _createParser(@NotNull final char @NotNull [] data,
                                       final int offset,
                                       final int length,
                                       @NotNull final IOContext context,
                                       final boolean recyclable) {
        return _createParser(new CharArrayReader(data, offset, length), context);
    }

    @NotNull
    @Override
    protected YAMLParser _createParser(@NotNull final byte @NotNull [] data,
                                       final int offset,
                                       final int length,
                                       @NotNull final IOContext context) throws IOException {
        return _createParser(_createReader(data, offset, length, null, context), context);
    }

    @NotNull
    @Override
    protected YAMLGenerator _createGenerator(@NotNull final Writer writer,
                                             @NotNull final IOContext context) throws IOException {
        return new Generator(context, this, writer);
    }

    /**
     * The parser that knows {@code .inf} and {@code .nan}.
     */
    private static final class Parser extends YAMLParser {

        /**
         * Creates the parser.
         *
         * @param context the context of the call
         * @param factory the factory with the settings
         * @param reader  the YAML text
         */
        private Parser(@NotNull final IOContext context,
                       @NotNull final NonFiniteYamlFactory factory,
                       @NotNull final Reader reader) {
            super(context, factory._parserFeatures, factory._yamlParserFeatures, factory._loaderOptions,
                    factory._objectCodec, reader);
        }

        @Nullable
        @Override
        protected JsonToken _decodeScalar(@NotNull final ScalarEvent scalar) throws IOException {
            final JsonToken token = super._decodeScalar(scalar);
            if (token != JsonToken.VALUE_NUMBER_FLOAT) {
                return token;
            }
            final String text = scalar.getValue();
            return switch (text.toLowerCase(Locale.ROOT)) {
                case ".inf", "+.inf" -> resetAsNaN(text, Double.POSITIVE_INFINITY);
                case "-.inf" -> resetAsNaN(text, Double.NEGATIVE_INFINITY);
                case ".nan" -> resetAsNaN(text, Double.NaN);
                default -> token;
            };
        }
    }

    /**
     * The generator that writes {@code .inf} and {@code .nan}, and quotes names with a line break of YAML 1.1.
     */
    private static final class Generator extends YAMLGenerator {

        /**
         * Creates the generator.
         *
         * @param context the context of the call
         * @param factory the factory with the settings
         * @param writer  the target of the YAML text
         * @throws IOException if the start of the document cannot be written
         */
        private Generator(@NotNull final IOContext context,
                          @NotNull final NonFiniteYamlFactory factory,
                          @NotNull final Writer writer) throws IOException {
            super(context, factory._generatorFeatures, factory._yamlGeneratorFeatures,
                    new LineBreakQuoting(factory._quotingChecker), factory._objectCodec, writer, factory._version);
        }

        @Override
        public void writeNumber(final float value) throws IOException {
            if (Float.isFinite(value)) {
                super.writeNumber(value);
            } else {
                writeNumber(yamlName(value));
            }
        }

        @Override
        public void writeNumber(final double value) throws IOException {
            if (Double.isFinite(value)) {
                super.writeNumber(value);
            } else {
                writeNumber(yamlName(value));
            }
        }

        /**
         * Returns the YAML spelling of a number that is not finite.
         *
         * @param value an infinite number or NaN
         * @return {@code .inf}, {@code -.inf} or {@code .nan}
         */
        @NotNull
        private static String yamlName(final double value) {
            if (Double.isNaN(value)) {
                return ".nan";
            }
            return value > 0 ? ".inf" : "-.inf";
        }
    }

    /**
     * Puts text in double quotes if it holds NEL, LINE SEPARATOR or PARAGRAPH SEPARATOR.
     *
     * <p>YAML 1.1 reads these characters as line breaks. Without quotes, Jackson writes a name with them as it is,
     * and a reader folds the line break into a space: the key {@code "a\\u0085b"} comes back as {@code "a b"}. In
     * double quotes they are written as the escapes {@code \N}, {@code \L} and {@code \P}.</p>
     */
    private static final class LineBreakQuoting extends StringQuotingChecker {

        /**
         * A checker is part of a factory, which can be serialized.
         */
        @Serial
        private static final long serialVersionUID = 1L;

        /**
         * The checker of the factory, which decides every other case.
         */
        @NotNull
        private final StringQuotingChecker delegate;

        /**
         * Creates the checker.
         *
         * @param delegate the checker of the factory
         */
        private LineBreakQuoting(@NotNull final StringQuotingChecker delegate) {
            super();
            this.delegate = delegate;
        }

        @Override
        public boolean needToQuoteName(@NotNull final String name) {
            return hasLineBreakOfYaml11(name) || this.delegate.needToQuoteName(name);
        }

        @Override
        public boolean needToQuoteValue(@NotNull final String value) {
            return hasLineBreakOfYaml11(value) || this.delegate.needToQuoteValue(value);
        }

        /**
         * Tells whether the text holds a character that only YAML 1.1 reads as a line break.
         *
         * @param text the text
         * @return whether it holds NEL, LINE SEPARATOR or PARAGRAPH SEPARATOR
         */
        private static boolean hasLineBreakOfYaml11(@NotNull final String text) {
            for (int i = 0; i < text.length(); i++) {
                final char c = text.charAt(i);
                if (c == '\u0085' || c == '\u2028' || c == '\u2029') {
                    return true;
                }
            }
            return false;
        }
    }
}
