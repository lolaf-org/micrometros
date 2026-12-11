/*
 * Copyright © 2026 Lolaf.org
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.lolaf.micrometros.benchmarks.write;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

import io.micrometer.core.instrument.Clock;

import org.lolaf.micrometros.core.memory.DirectMemoryProvider;
import org.lolaf.micrometros.core.ring.FullRingPolicy;
import org.lolaf.micrometros.core.ring.Ring;
import org.lolaf.micrometros.core.ring.RingSet;
import org.lolaf.micrometros.registry.clock.CachedClock;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Level;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.TearDown;
import org.openjdk.jmh.annotations.Warmup;

/**
 * What recording a sample is made of, each part alone: which one is worth making cheaper.
 */
@State(Scope.Thread)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
@Warmup(iterations = 3, time = 1)
@Measurement(iterations = 5, time = 1)
@Fork(2)
public class RecordingPartsBenchmark {

    private static final int CAPACITY = 4096;

    private static final int ARRAY_MASK = 2 * CAPACITY - 1;

    private final ThreadLocal<Ring> ringOfThread;

    private final Ring ring;

    private final Ring dropRing;

    private final long[] array;

    private int arrayPosition;

    private long published;

    public RecordingPartsBenchmark() {
        this.ring = ring(FullRingPolicy.OVERWRITE_OLDEST);
        this.dropRing = ring(FullRingPolicy.DROP_NEWEST);
        this.ringOfThread = ThreadLocal.withInitial(() -> ring);
        this.array = new long[2 * CAPACITY];
        this.arrayPosition = 0;
        this.published = 0;
    }

    @Benchmark
    public long systemClock() {
        return Clock.SYSTEM.wallTime();
    }

    @Benchmark
    public long cachedClock(RunningClock running) {
        return running.clock.wallTime();
    }

    @Benchmark
    public Ring threadLocal() {
        return ringOfThread.get();
    }

    @Benchmark
    public void ring() {
        ring.write(1, 2, 42);
    }

    /**
     * Never drained, so always full.
     */
    @Benchmark
    public void fullDropRing() {
        dropRing.write(1, 2, 42);
    }

    /**
     * The floor: the same two words in an array of the heap.
     */
    @Benchmark
    public long array() {
        array[arrayPosition & ARRAY_MASK] = 1L << Integer.SIZE | 2;
        array[arrayPosition + 1 & ARRAY_MASK] = 42;
        arrayPosition += 2;
        return ++published;
    }

    private static Ring ring(FullRingPolicy policy) {
        return RingSet.create(new DirectMemoryProvider(), 2, CAPACITY, policy).ring(0);
    }

    /**
     * One clock for every thread, at the registry's default precision.
     */
    @State(Scope.Benchmark)
    public static class RunningClock {

        private CachedClock clock;

        @Setup(Level.Trial)
        public void start() {
            clock = new CachedClock(Duration.ofMillis(10));
        }

        @TearDown(Level.Trial)
        public void stop() {
            clock.close();
        }
    }
}
