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

import org.openjdk.jmh.annotations.AuxCounters;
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
import org.openjdk.jmh.annotations.TearDown;
import org.openjdk.jmh.annotations.Warmup;

/**
 * Writing a sample, with nothing else of a meter around it, by each way of choosing the ring. Run with 1 to 200
 * threads: today's way is fastest while every thread has a ring, and the comparison shows what the others cost
 * there and how each one behaves beyond.
 */
@State(Scope.Benchmark)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
@Warmup(iterations = 3, time = 2)
@Measurement(iterations = 5, time = 2)
@Fork(1)
public class WriteBenchmark {

    @Param({"OWN_RING", "RING_POOL", "RING_PER_METER"})
    WriteStrategy strategy;

    @Param({"1", "16"})
    int meters;

    private SampleWriter writer;

    @Setup
    public void setUp() {
        writer = strategy.create(meters);
    }

    @TearDown
    public void reportDroppedSamples() {
        if (writer instanceof OwnRingWriter) {
            System.out.println("Samples the shared ring dropped: " + ((OwnRingWriter) writer).droppedSamples());
        }
    }

    @Benchmark
    public void write(Writes writes) {
        if (!writer.write(writes.nextMeter(meters), 0, 42)) {
            writes.dropped++;
        }
    }

    /**
     * Each thread's meter to record next, and the samples it dropped, reported beside the time.
     */
    @State(Scope.Thread)
    @AuxCounters(AuxCounters.Type.EVENTS)
    public static class Writes {

        public long dropped;

        private int next;

        public Writes() {
            this.dropped = 0;
            this.next = 0;
        }

        @Setup(Level.Iteration)
        public void clear() {
            dropped = 0;
        }

        int nextMeter(int meters) {
            next = next + 1 == meters ? 0 : next + 1;
            return next;
        }
    }
}
