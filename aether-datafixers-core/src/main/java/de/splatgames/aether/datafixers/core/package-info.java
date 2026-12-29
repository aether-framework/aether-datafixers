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

/**
 * Core implementations for the Aether Datafixers framework.
 *
 * <p>This package provides the default implementations of the API interfaces
 * defined in {@link de.splatgames.aether.datafixers.api}. It contains the
 * runtime components needed to build and execute data fixers.</p>
 *
 * <h2>Key Class</h2>
 * <ul>
 *   <li>{@link de.splatgames.aether.datafixers.core.AetherDataFixer} — The
 *       entry point for applications. It migrates, encodes, and decodes data
 *       with a type. It wraps a
 *       {@link de.splatgames.aether.datafixers.api.fix.DataFixer} and is not an
 *       implementation of that interface;
 *       {@link de.splatgames.aether.datafixers.core.fix.DataFixerImpl} is.</li>
 * </ul>
 *
 * <h2>Package Structure</h2>
 * <p>The core module is organised into the following sub-packages:</p>
 * <ul>
 *   <li>{@link de.splatgames.aether.datafixers.core.bootstrap} — Factory
 *       classes for constructing data fixers from bootstrap definitions.</li>
 *   <li>{@link de.splatgames.aether.datafixers.core.codec} — Default codec
 *       registry implementations.</li>
 *   <li>{@link de.splatgames.aether.datafixers.core.diagnostic} — Default
 *       implementation of the
 *       {@link de.splatgames.aether.datafixers.api.diagnostic} API. It is used
 *       without any registration, unless a
 *       {@link de.splatgames.aether.datafixers.api.diagnostic.DiagnosticContextFactory}
 *       is found via {@link java.util.ServiceLoader}.</li>
 *   <li>{@link de.splatgames.aether.datafixers.core.fix} — {@code DataFix}
 *       implementations and supporting classes, including the preferred
 *       {@code SchemaDataFix} base class for rule-driven migrations.</li>
 *   <li>{@link de.splatgames.aether.datafixers.core.schema} — Schema registry
 *       implementations.</li>
 *   <li>{@link de.splatgames.aether.datafixers.core.type} — Type registry
 *       implementations.</li>
 * </ul>
 *
 * <h2>Creating an AetherDataFixer</h2>
 * <pre>{@code
 * // Define your bootstrap
 * public class GameDataBootstrap implements DataFixerBootstrap {
 *     public static final DataVersion CURRENT_VERSION = new DataVersion(200);
 *
 *     public static final TypeReference PLAYER = new TypeReference("player");
 *
 *     private SchemaRegistry schemas;
 *
 *     @Override
 *     public void registerSchemas(SchemaRegistry schemas) {
 *         this.schemas = schemas; // the fixes need it
 *
 *         Schema schema100 = new Schema100();
 *         Schema schema110 = new Schema110(schema100);
 *         schemas.register(schema100);
 *         schemas.register(schema110);
 *         schemas.register(new Schema200(schema110));
 *     }
 *
 *     @Override
 *     public void registerFixes(FixRegistrar fixes) {
 *         fixes.register(PLAYER, new PlayerV1ToV2Fix(this.schemas));
 *         fixes.register(PLAYER, new PlayerV2ToV3Fix(this.schemas));
 *     }
 * }
 *
 * // Build the executable fixer from the bootstrap
 * AetherDataFixer fixer = new DataFixerRuntimeFactory()
 *     .create(GameDataBootstrap.CURRENT_VERSION, new GameDataBootstrap());
 *
 * // Migrate data forward. Pass a DiagnosticContext as the last argument to
 * // collect a MigrationReport.
 * TaggedDynamic updated = fixer.update(
 *     new TaggedDynamic(GameDataBootstrap.PLAYER, new Dynamic<>(GsonOps.INSTANCE, json)),
 *     new DataVersion(100),
 *     fixer.currentVersion());
 * }</pre>
 *
 * <h2>Module Dependencies</h2>
 * <p>The core module depends on the API module and provides all runtime
 * functionality. Applications typically depend on core at runtime and may
 * also depend on additional codec modules (e.g. {@code aether-datafixers-codec})
 * for specific serialization formats.</p>
 *
 * @see de.splatgames.aether.datafixers.core.AetherDataFixer
 * @see de.splatgames.aether.datafixers.core.bootstrap.DataFixerRuntimeFactory
 * @see de.splatgames.aether.datafixers.api.bootstrap.DataFixerBootstrap
 * @since 0.1.0
 */
package de.splatgames.aether.datafixers.core;
