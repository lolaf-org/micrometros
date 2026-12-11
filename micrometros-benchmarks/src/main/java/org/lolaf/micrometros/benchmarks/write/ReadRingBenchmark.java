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

import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;

import org.lolaf.micrometros.core.memory.DirectMemoryProvider;
import org.lolaf.micrometros.core.ring.FullRingPolicy;
import org.lolaf.micrometros.core.ring.Ring;
import org.lolaf.micrometros.core.ring.RingReader;
import org.lolaf.micrometros.core.ring.RingSet;
import org.lolaf.micrometros.core.ring.RingSetReader;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Group;
import org.openjdk.jmh.annotations.GroupThreads;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.Warmup;
import org.openjdk.jmh.infra.Blackhole;

/**
 * What a reader draining a ring costs the thread writing to it, by how long the writer works between two samples
 * and how long the reader waits between two drains.
 */
@State(Scope.Group)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
@Warmup(iterations = 3, time = 1)
@Measurement(iterations = 5, time = 1)
@Fork(2)
public class ReadRingBenchmark {

    private static final int CAPACITY = 4096;

    @Param({"0", "100"})
    int workBetweenSamples;

    /**
     * Negative for a reader that never drains.
     */
    @Param({"-1", "0", "100"})
    int readerWaitMicros;

    private final Ring ring;

    private final RingReader reader;

    public ReadRingBenchmark() {
        DirectMemoryProvider memory = new DirectMemoryProvider();
        this.ring = RingSet.create(memory, 2, CAPACITY, FullRingPolicy.OVERWRITE_OLDEST).ring(0);
        this.reader = RingSetReader.open(memory, 2, CAPACITY, FullRingPolicy.OVERWRITE_OLDEST).reader(0);
    }

    @Benchmark
    @Group("ring")
    @GroupThreads(1)
    public void write() {
        if (workBetweenSamples > 0) {
            Blackhole.consumeCPU(workBetweenSamples);
        }
        ring.write(1, 2, 42);
    }

    @Benchmark
    @Group("ring")
    @GroupThreads(1)
    public void read(Sum sum) {
        if (readerWaitMicros < 0) {
            LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(10));
            return;
        }
        reader.drain((meterIndex, sampleTime, value) -> sum.total += value);
        if (readerWaitMicros > 0) {
            LockSupport.parkNanos(TimeUnit.MICROSECONDS.toNanos(readerWaitMicros));
        }
    }

    /**
     * Apart from the fields the writer reads, or the reader would slow it by counting.
     */
    @State(Scope.Thread)
    public static class Sum {

        long total;
    }
}
