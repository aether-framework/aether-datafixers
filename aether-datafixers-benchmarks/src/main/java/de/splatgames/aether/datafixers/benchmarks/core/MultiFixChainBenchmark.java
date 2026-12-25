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

package de.splatgames.aether.datafixers.benchmarks.core;

import com.google.gson.JsonElement;
import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.fix.DataFixer;
import de.splatgames.aether.datafixers.benchmarks.util.BenchmarkBootstrap;
import de.splatgames.aether.datafixers.benchmarks.util.BenchmarkDataGenerator;
import de.splatgames.aether.datafixers.benchmarks.util.PayloadSize;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import java.util.concurrent.TimeUnit;
import org.jetbrains.annotations.NotNull;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Level;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.Warmup;
import org.openjdk.jmh.infra.Blackhole;

/**
 * JMH benchmark for chained DataFix application performance.
 *
 * <p>Measures how fix chain length affects migration performance. This benchmark
 * is essential for understanding the scalability characteristics of the DataFixer
 * system when applying multiple sequential fixes.</p>
 *
 * <h2>Benchmark Methods</h2>
 * <ul>
 *   <li>{@link #renameChain} - Chain of homogeneous field rename operations</li>
 *   <li>{@link #mixedChain} - Chain of heterogeneous operations (renames, additions, removals, transformations)</li>
 *   <li>{@link #partialChain} - Partial chain execution stopping at halfway version</li>
 * </ul>
 *
 * <h2>Parameters</h2>
 * <table border="1">
 *   <caption>Benchmark parameters and their tested values</caption>
 *   <tr><th>Parameter</th><th>Values</th><th>Description</th></tr>
 *   <tr><td>fixCount</td><td>1, 5, 10, 25, 50 ({@link #mixedChain}: from 5)</td>
 *       <td>Number of fixes in the chain</td></tr>
 *   <tr><td>payloadSize</td><td>SMALL, MEDIUM</td><td>Input data complexity</td></tr>
 * </table>
 *
 * <h2>Benchmark Configuration</h2>
 * <table border="1">
 *   <caption>JMH configuration settings for this benchmark</caption>
 *   <tr><th>Setting</th><th>Value</th></tr>
 *   <tr><td>Warmup</td><td>5 iterations, 1 second each</td></tr>
 *   <tr><td>Measurement</td><td>10 iterations, 1 second each</td></tr>
 *   <tr><td>Forks</td><td>2 (for statistical significance)</td></tr>
 *   <tr><td>JVM Heap</td><td>2 GB min/max</td></tr>
 *   <tr><td>Time Unit</td><td>Microseconds</td></tr>
 * </table>
 *
 * <h2>Interpreting Results</h2>
 * <ul>
 *   <li><b>Linear scaling</b>: Ideal behavior where time scales proportionally with fix count.</li>
 *   <li><b>Sub-linear scaling</b>: Better than expected, indicates optimization opportunities being exploited.</li>
 *   <li><b>Super-linear scaling</b>: Indicates potential performance issues with long chains.</li>
 *   <li><b>Error (±)</b>: 99.9% confidence interval. Larger values with more fixes may indicate GC pressure.</li>
 * </ul>
 *
 * <h2>Usage</h2>
 * <pre>{@code
 * # Run only this benchmark
 * java -jar benchmarks.jar MultiFixChainBenchmark
 *
 * # Quick test with reduced iterations
 * java -jar benchmarks.jar MultiFixChainBenchmark -wi 1 -i 1 -f 1
 *
 * # Specific fix count and payload size
 * java -jar benchmarks.jar MultiFixChainBenchmark -p fixCount=10 -p payloadSize=SMALL
 *
 * # Generate CSV output for analysis
 * java -jar benchmarks.jar MultiFixChainBenchmark -rf csv -rff chain_results.csv
 * }</pre>
 *
 * @author Erik Pförtner
 * @see SingleFixBenchmark
 * @see BenchmarkBootstrap#createChainFixer(int)
 * @see BenchmarkBootstrap#createMixedFixer(int)
 * @since 1.0.0
 */
@BenchmarkMode({Mode.Throughput, Mode.AverageTime})
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@State(Scope.Benchmark)
@Warmup(iterations = 5, time = 1, timeUnit = TimeUnit.SECONDS)
@Measurement(iterations = 10, time = 1, timeUnit = TimeUnit.SECONDS)
@Fork(value = 2, jvmArgs = {"-Xms2G", "-Xmx2G"})
public class MultiFixChainBenchmark {

    /**
     * Benchmarks a chain of homogeneous field rename operations.
     *
     * <p>Measures the performance of applying {@link ChainState#fixCount} sequential rename fixes to migrate data from
     * v1 to v{@code fixCount+1}. Each fix renames the field that the fix before it has created.</p>
     *
     * <p>Use this benchmark to establish baseline chain performance and detect
     * any non-linear scaling behavior in the fix application pipeline.</p>
     *
     * @param s         the state with the rename chain
     * @param blackhole JMH blackhole to prevent dead code elimination
     */
    @Benchmark
    public void renameChain(@NotNull final ChainState s,
                            @NotNull final Blackhole blackhole) {
        blackhole.consume(s.fixer.update(
                BenchmarkBootstrap.BENCHMARK_TYPE,
                s.input,
                s.fromVersion,
                s.toVersion));
    }

    /**
     * Benchmarks a chain of heterogeneous fix operations.
     *
     * <p>Measures the performance of applying {@link MixedState#fixCount} sequential fixes that take turns:</p>
     * <ul>
     *   <li>Field renames</li>
     *   <li>Field additions with default values</li>
     *   <li>Field removals</li>
     *   <li>Changes of a value</li>
     * </ul>
     *
     * <p>A chain with fewer than four fixes would not hold all of them, so this benchmark does not run with
     * {@code fixCount=1}.</p>
     *
     * @param s         the state with the mixed chain
     * @param blackhole JMH blackhole to prevent dead code elimination
     */
    @Benchmark
    public void mixedChain(@NotNull final MixedState s,
                           @NotNull final Blackhole blackhole) {
        blackhole.consume(s.fixer.update(
                BenchmarkBootstrap.BENCHMARK_TYPE,
                s.input,
                s.fromVersion,
                s.toVersion));
    }

    /**
     * Benchmarks partial chain execution stopping at halfway version.
     *
     * <p>Measures the performance of applying only half of the available fixes in the chain, as when data is migrated
     * to a version that is not the latest. With {@code fixCount=1} the one fix runs.</p>
     *
     * <p>Comparing this benchmark with {@link #renameChain} reveals whether
     * fix selection and version range calculations add significant overhead.</p>
     *
     * @param s         the state with the rename chain
     * @param blackhole JMH blackhole to prevent dead code elimination
     */
    @Benchmark
    public void partialChain(@NotNull final ChainState s,
                             @NotNull final Blackhole blackhole) {
        blackhole.consume(s.fixer.update(
                BenchmarkBootstrap.BENCHMARK_TYPE,
                s.input,
                s.fromVersion,
                s.halfwayToVersion));
    }

    /**
     * Shared JMH state for the benchmarks of the rename chain.
     *
     * @see BenchmarkBootstrap#createChainFixer(int)
     */
    @State(Scope.Benchmark)
    public static class ChainState {

        /**
         * The number of fixes in the chain, injected by JMH.
         */
        @Param({"1", "5", "10", "25", "50"})
        public int fixCount;

        /**
         * The payload size parameter, injected by JMH. LARGE is left out to keep the runtime reasonable.
         */
        @Param({"SMALL", "MEDIUM"})
        public PayloadSize payloadSize;

        /**
         * DataFixer with a chain of field renames.
         */
        public DataFixer fixer;

        /**
         * Pre-generated input data matching {@link #payloadSize}, created anew for each iteration.
         */
        public Dynamic<JsonElement> input;

        /**
         * Source version for migrations (always v1).
         */
        public DataVersion fromVersion;

        /**
         * Target version for full chain migrations (v{@link #fixCount} + 1).
         */
        public DataVersion toVersion;

        /**
         * Target version for partial chain migrations, after half of the fixes.
         */
        public DataVersion halfwayToVersion;

        /**
         * Creates the fixer and the versions once per trial.
         */
        @Setup(Level.Trial)
        public void setupTrial() {
            this.fixer = BenchmarkBootstrap.createChainFixer(this.fixCount);
            this.fromVersion = new DataVersion(1);
            this.toVersion = new DataVersion(this.fixCount + 1);
            this.halfwayToVersion = new DataVersion(Math.max(2, (this.fixCount / 2) + 1));
        }

        /**
         * Creates the input data anew for each iteration.
         */
        @Setup(Level.Iteration)
        public void setupIteration() {
            this.input = BenchmarkDataGenerator.generate(GsonOps.INSTANCE, this.payloadSize);
        }
    }

    /**
     * Shared JMH state for the benchmark of the mixed chain.
     *
     * @see BenchmarkBootstrap#createMixedFixer(int)
     */
    @State(Scope.Benchmark)
    public static class MixedState {

        /**
         * The number of fixes in the chain, injected by JMH. A mixed chain has at least four.
         */
        @Param({"5", "10", "25", "50"})
        public int fixCount;

        /**
         * The payload size parameter, injected by JMH. LARGE is left out to keep the runtime reasonable.
         */
        @Param({"SMALL", "MEDIUM"})
        public PayloadSize payloadSize;

        /**
         * DataFixer with a chain of different fixes.
         */
        public DataFixer fixer;

        /**
         * Pre-generated input data with the fields that the chain works on, created anew for each iteration.
         */
        public Dynamic<JsonElement> input;

        /**
         * Source version for migrations (always v1).
         */
        public DataVersion fromVersion;

        /**
         * Target version for migrations (v{@link #fixCount} + 1).
         */
        public DataVersion toVersion;

        /**
         * Creates the fixer and the versions once per trial.
         *
         * @throws IllegalArgumentException if {@link #fixCount} is less than four
         */
        @Setup(Level.Trial)
        public void setupTrial() {
            this.fixer = BenchmarkBootstrap.createMixedFixer(this.fixCount);
            this.fromVersion = new DataVersion(1);
            this.toVersion = new DataVersion(this.fixCount + 1);
        }

        /**
         * Creates the input data anew for each iteration.
         */
        @Setup(Level.Iteration)
        public void setupIteration() {
            this.input = BenchmarkDataGenerator.generateForMixedFixer(
                    GsonOps.INSTANCE, this.payloadSize, this.fixCount);
        }
    }
}
