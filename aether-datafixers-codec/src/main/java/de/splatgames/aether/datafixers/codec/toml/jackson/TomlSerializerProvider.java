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

package de.splatgames.aether.datafixers.codec.toml.jackson;

import com.fasterxml.jackson.core.Base64Variant;
import com.fasterxml.jackson.core.JsonGenerationException;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.SerializableString;
import com.fasterxml.jackson.core.util.JsonGeneratorDelegate;
import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.SerializationConfig;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.cfg.CacheProvider;
import com.fasterxml.jackson.databind.jsontype.TypeSerializer;
import com.fasterxml.jackson.databind.ser.DefaultSerializerProvider;
import com.fasterxml.jackson.databind.ser.SerializerFactory;
import com.fasterxml.jackson.databind.util.TokenBuffer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.io.Serial;
import java.math.BigDecimal;
import java.math.BigInteger;

/**
 * Corrects the output of Jackson's TOML generator where it is no valid TOML.
 *
 * <p>The generator of Jackson writes three things that no TOML parser can read:</p>
 * <ul>
 *   <li>an object without fields at the root as {@code = {}}. It is written as nothing here, because an
 *       empty document is a table without entries</li>
 *   <li>infinite numbers and NaN in the spelling of Java. They are written as {@code inf},
 *       {@code -inf} and {@code nan} here</li>
 *   <li>a list or a single value at the root as a line without a key. This is an error here, because
 *       TOML has no such document</li>
 * </ul>
 *
 * <p>It also writes a {@link BigDecimal} without a fraction as {@code 10.0}. The generator writes
 * {@code 10}, which is an integer in TOML.</p>
 *
 * <p>The generator and its factory are final, so the correction sits in the serializer provider, through
 * which every {@code write} method of a mapper and of its writers goes.</p>
 *
 * @author Erik Pförtner
 * @see JacksonTomlOps#INSTANCE
 * @since 1.0.0
 */
final class TomlSerializerProvider extends DefaultSerializerProvider {

    /**
     * Mappers can be serialized, and this object is part of them.
     */
    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * Creates the provider that is given to a mapper.
     */
    TomlSerializerProvider() {
        super();
    }

    /**
     * Creates the provider for a copy of the mapper.
     *
     * @param source the provider of the mapper that is copied
     */
    private TomlSerializerProvider(@NotNull final TomlSerializerProvider source) {
        super(source);
    }

    /**
     * Creates the provider for one call of a {@code write} method.
     *
     * @param source  the provider of the mapper
     * @param config  the configuration of the call
     * @param factory the factory for serializers
     */
    private TomlSerializerProvider(@NotNull final SerializerProvider source,
                                   @NotNull final SerializationConfig config,
                                   @NotNull final SerializerFactory factory) {
        super(source, config, factory);
    }

    /**
     * Creates the provider for a mapper with other caches.
     *
     * @param source the provider of the mapper
     * @param caches the source of the caches
     */
    private TomlSerializerProvider(@NotNull final TomlSerializerProvider source,
                                   @NotNull final CacheProvider caches) {
        super(source, caches);
    }

    /**
     * {@inheritDoc}
     *
     * @return a provider with the same behaviour and an own cache; never {@code null}
     */
    @NotNull
    @Override
    public DefaultSerializerProvider copy() {
        return new TomlSerializerProvider(this);
    }

    /**
     * {@inheritDoc}
     *
     * @param caches the source of the caches
     * @return a provider with the same behaviour and the given caches; never {@code null}
     */
    @NotNull
    @Override
    public DefaultSerializerProvider withCaches(@NotNull final CacheProvider caches) {
        return new TomlSerializerProvider(this, caches);
    }

    /**
     * {@inheritDoc}
     *
     * @param config  the configuration of the call
     * @param factory the factory for serializers
     * @return the provider for the call; never {@code null}
     */
    @NotNull
    @Override
    public DefaultSerializerProvider createInstance(@NotNull final SerializationConfig config,
                                                    @NotNull final SerializerFactory factory) {
        return new TomlSerializerProvider(this, config, factory);
    }

    @Override
    public void serializeValue(@NotNull final JsonGenerator generator,
                               @Nullable final Object value) throws IOException {
        super.serializeValue(corrected(generator), value);
    }

    @Override
    public void serializeValue(@NotNull final JsonGenerator generator,
                               @Nullable final Object value,
                               @Nullable final JavaType rootType) throws IOException {
        super.serializeValue(corrected(generator), value, rootType);
    }

    @Override
    public void serializeValue(@NotNull final JsonGenerator generator,
                               @Nullable final Object value,
                               @Nullable final JavaType rootType,
                               @Nullable final JsonSerializer<Object> serializer) throws IOException {
        super.serializeValue(corrected(generator), value, rootType, serializer);
    }

    @Override
    public void serializePolymorphic(@NotNull final JsonGenerator generator,
                                     @Nullable final Object value,
                                     @Nullable final JavaType rootType,
                                     @Nullable final JsonSerializer<Object> serializer,
                                     @NotNull final TypeSerializer typeSerializer) throws IOException {
        super.serializePolymorphic(corrected(generator), value, rootType, serializer, typeSerializer);
    }

    /**
     * Returns the generator to write to.
     *
     * @param generator the generator of the call
     * @return a generator that corrects the output; the given one if it does that already, or if it
     *         collects tokens for a tree and does not write text
     */
    @NotNull
    private static JsonGenerator corrected(@NotNull final JsonGenerator generator) {
        if (generator instanceof TomlOutput || generator instanceof TokenBuffer) {
            return generator;
        }
        return new TomlOutput(generator);
    }

    /**
     * The generator that corrects the output.
     *
     * <p>The start of the root object is held back until its first field, so that the generator of
     * Jackson never sees a root object without fields.</p>
     */
    private static final class TomlOutput extends JsonGeneratorDelegate {

        /**
         * The number of objects and lists that are open. Jackson's TOML generator does not report it: its
         * output context always says that it is at the root.
         */
        private int depth;

        /**
         * Whether the root object was started here, but not yet at the generator of Jackson.
         */
        private boolean rootHeldBack;

        /**
         * The Java object that belongs to the root object that is held back, if there is one.
         */
        @Nullable
        private Object rootValue;

        /**
         * Creates the generator.
         *
         * @param delegate the TOML generator of Jackson
         */
        private TomlOutput(@NotNull final JsonGenerator delegate) {
            super(delegate, false); // false: values inside objects come back to this generator
        }

        /**
         * Fails if a value that is no object is written at the root.
         *
         * @throws IOException if the generator is at the root
         */
        private void checkInTable() throws IOException {
            if (this.depth == 0) {
                throw new JsonGenerationException("A TOML document must be a table (object) at the root", this);
            }
        }

        /**
         * Counts the start of an object, and holds the start back if it is the root object.
         *
         * @param value the Java object that is written, or {@code null}
         * @return {@code true} if the start was held back
         */
        private boolean holdBack(@Nullable final Object value) {
            this.depth++;
            if (this.depth > 1) {
                return false;
            }
            this.rootHeldBack = true;
            this.rootValue = value;
            return true;
        }

        /**
         * Starts the root object at the generator of Jackson if it was held back.
         *
         * @throws IOException if writing fails
         */
        private void startRoot() throws IOException {
            if (this.rootHeldBack) {
                this.rootHeldBack = false;
                super.writeStartObject(this.rootValue);
                this.rootValue = null;
            }
        }

        @Override
        public void writeStartObject() throws IOException {
            if (!holdBack(null)) {
                super.writeStartObject();
            }
        }

        @Override
        public void writeStartObject(@Nullable final Object forValue) throws IOException {
            if (!holdBack(forValue)) {
                super.writeStartObject(forValue);
            }
        }

        @Override
        public void writeStartObject(@Nullable final Object forValue, final int size) throws IOException {
            if (!holdBack(forValue)) {
                super.writeStartObject(forValue, size);
            }
        }

        @Override
        public void writeEndObject() throws IOException {
            this.depth--;
            if (this.rootHeldBack) {
                this.rootHeldBack = false; // No field was written: an empty document
                this.rootValue = null;
            } else {
                super.writeEndObject();
            }
        }

        @Override
        public void writeFieldName(@NotNull final String name) throws IOException {
            startRoot();
            super.writeFieldName(name);
        }

        @Override
        public void writeFieldName(@NotNull final SerializableString name) throws IOException {
            startRoot();
            super.writeFieldName(name);
        }

        @Override
        public void writeFieldId(final long id) throws IOException {
            startRoot();
            super.writeFieldId(id);
        }

        @Override
        public void writeStartArray() throws IOException {
            checkInTable();
            this.depth++;
            super.writeStartArray();
        }

        @Override
        public void writeStartArray(final int size) throws IOException {
            checkInTable();
            this.depth++;
            super.writeStartArray(size);
        }

        @Override
        public void writeStartArray(@Nullable final Object forValue) throws IOException {
            checkInTable();
            this.depth++;
            super.writeStartArray(forValue);
        }

        @Override
        public void writeStartArray(@Nullable final Object forValue, final int size) throws IOException {
            checkInTable();
            this.depth++;
            super.writeStartArray(forValue, size);
        }

        @Override
        public void writeEndArray() throws IOException {
            this.depth--;
            super.writeEndArray();
        }

        @Override
        public void writeArray(@NotNull final int[] array, final int offset, final int length) throws IOException {
            checkInTable();
            super.writeArray(array, offset, length);
        }

        @Override
        public void writeArray(@NotNull final long[] array, final int offset, final int length) throws IOException {
            checkInTable();
            super.writeArray(array, offset, length);
        }

        @Override
        public void writeArray(@NotNull final double[] array, final int offset, final int length)
                throws IOException {
            writeStartArray(array, length);
            for (int i = offset; i < offset + length; i++) {
                writeNumber(array[i]); // Each one here, because it can be infinite or NaN
            }
            writeEndArray();
        }

        @Override
        public void writeArray(@NotNull final String[] array, final int offset, final int length)
                throws IOException {
            checkInTable();
            super.writeArray(array, offset, length);
        }

        @Override
        public void writeString(@Nullable final String text) throws IOException {
            checkInTable();
            super.writeString(text);
        }

        @Override
        public void writeString(@NotNull final Reader reader, final int length) throws IOException {
            checkInTable();
            super.writeString(reader, length);
        }

        @Override
        public void writeString(@NotNull final char[] text, final int offset, final int length) throws IOException {
            checkInTable();
            super.writeString(text, offset, length);
        }

        @Override
        public void writeString(@NotNull final SerializableString text) throws IOException {
            checkInTable();
            super.writeString(text);
        }

        @Override
        public void writeBinary(@NotNull final Base64Variant variant, @NotNull final byte[] data, final int offset,
                                final int length) throws IOException {
            checkInTable();
            super.writeBinary(variant, data, offset, length);
        }

        @Override
        public int writeBinary(@NotNull final Base64Variant variant, @NotNull final InputStream data,
                               final int length) throws IOException {
            checkInTable();
            return super.writeBinary(variant, data, length);
        }

        @Override
        public void writeBoolean(final boolean value) throws IOException {
            checkInTable();
            super.writeBoolean(value);
        }

        @Override
        public void writeNull() throws IOException {
            checkInTable();
            super.writeNull();
        }

        @Override
        public void writeNumber(final short value) throws IOException {
            checkInTable();
            super.writeNumber(value);
        }

        @Override
        public void writeNumber(final int value) throws IOException {
            checkInTable();
            super.writeNumber(value);
        }

        @Override
        public void writeNumber(final long value) throws IOException {
            checkInTable();
            super.writeNumber(value);
        }

        @Override
        public void writeNumber(@Nullable final BigInteger value) throws IOException {
            checkInTable();
            super.writeNumber(value);
        }

        @Override
        public void writeNumber(@Nullable final BigDecimal value) throws IOException {
            checkInTable();
            if (value != null && value.scale() == 0) {
                super.writeNumber(value + ".0"); // Its text has no point and would be read as an integer
            } else {
                super.writeNumber(value);
            }
        }

        @Override
        public void writeNumber(final float value) throws IOException {
            checkInTable();
            if (Float.isFinite(value)) {
                super.writeNumber(value);
            } else {
                super.writeNumber(tomlName(value));
            }
        }

        @Override
        public void writeNumber(final double value) throws IOException {
            checkInTable();
            if (Double.isFinite(value)) {
                super.writeNumber(value);
            } else {
                super.writeNumber(tomlName(value));
            }
        }

        @Override
        public void writeNumber(@Nullable final String encodedValue) throws IOException {
            checkInTable();
            super.writeNumber(encodedValue);
        }

        /**
         * Returns the TOML spelling of a number that is not finite.
         *
         * @param value an infinite number or NaN
         * @return {@code inf}, {@code -inf} or {@code nan}
         */
        @NotNull
        private static String tomlName(final double value) {
            if (Double.isNaN(value)) {
                return "nan";
            }
            return value > 0 ? "inf" : "-inf";
        }
    }
}
