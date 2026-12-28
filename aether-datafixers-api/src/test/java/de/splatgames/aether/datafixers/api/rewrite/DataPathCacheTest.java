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
package de.splatgames.aether.datafixers.api.rewrite;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Checks that the cache of parsed paths stays small, whatever paths are parsed.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("Cache of DataPath")
class DataPathCacheTest {

    @Test
    @DisplayName("keeps at most MAX_CACHED_PATHS paths and no long ones, and still parses every path")
    void bounded() {
        for (int i = 0; i < DataPath.MAX_CACHED_PATHS * 4; i++) {
            assertThat(DataPath.parse("cache.test." + i)).isNotNull();
        }
        final String longPath = "a.".repeat(DataPath.MAX_CACHED_LENGTH) + "b";

        assertThat(DataPath.parse(longPath)).isNotNull();
        assertThat(DataPath.cachedPaths()).isLessThanOrEqualTo(DataPath.MAX_CACHED_PATHS);
        assertThat(DataPath.parse("cache.test.1")).isNotNull();
        assertThat(DataPath.parse(longPath)).isNotSameAs(DataPath.parse(longPath));
    }

    @Test
    @DisplayName("a full cache is emptied, so that a path in use is shared again")
    void sharedAfterFull() {
        for (int i = 0; i < DataPath.MAX_CACHED_PATHS * 2; i++) {
            DataPath.parse("cache.full." + i);
        }
        assertThat(DataPath.parse("cache.again")).isSameAs(DataPath.parse("cache.again"));
    }

    @Test
    @DisplayName("keeps at most MAX_CACHED_PATHS paths while many threads parse new paths at once")
    void boundedUnderConcurrency() throws InterruptedException {
        final int threads = 16;
        final CountDownLatch start = new CountDownLatch(1);
        final AtomicBoolean running = new AtomicBoolean(true);
        final AtomicInteger largest = new AtomicInteger();
        final Thread watcher = new Thread(() -> {
            while (running.get()) {
                largest.accumulateAndGet(DataPath.cachedPaths(), Math::max);
            }
        });
        final List<Thread> parsers = new ArrayList<>();
        for (int t = 0; t < threads; t++) {
            final int id = t;
            parsers.add(new Thread(() -> {
                try {
                    start.await();
                } catch (final InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
                for (int i = 0; i < 50_000; i++) {
                    DataPath.parse("cache.parallel." + id + "." + i);
                    largest.accumulateAndGet(DataPath.cachedPaths(), Math::max);
                }
            }));
        }
        watcher.start();
        parsers.forEach(Thread::start);
        start.countDown();
        for (final Thread parser : parsers) {
            parser.join();
        }
        running.set(false);
        watcher.join();

        assertThat(largest.get()).isLessThanOrEqualTo(DataPath.MAX_CACHED_PATHS);
    }
}
