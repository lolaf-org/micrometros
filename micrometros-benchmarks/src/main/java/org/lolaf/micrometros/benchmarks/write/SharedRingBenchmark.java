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

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.lolaf.micrometros.core.memory.DirectMemoryProvider;
import org.lolaf.micrometros.core.ring.FullRingPolicy;
import org.lolaf.micrometros.core.ring.RingSet;
import org.lolaf.micrometros.registry.ring.RingAssignments;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Group;
import org.openjdk.jmh.annotations.Level;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.Warmup;

/**
 * Whether the threads of the shared ring slow the threads that own a ring, and how long they take themselves. Run
 * with {@code -tg <owners>,<sharers>}, with two owners.
 */
@State(Scope.Group)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
@Warmup(iterations = 3, time = 1)
@Measurement(iterations = 5, time = 1)
@Fork(2)
public class SharedRingBenchmark {

    private static final int OWNERS = 2;

    private static final int CAPACITY = 4096;

    private final RingAssignments rings;

    private final CountDownLatch ownersToCome;

    public SharedRingBenchmark() {
        this.rings = new RingAssignments(RingSet.create(
                new DirectMemoryProvider(), OWNERS + 1, CAPACITY, FullRingPolicy.OVERWRITE_OLDEST));
        this.ownersToCome = new CountDownLatch(OWNERS);
    }

    @Benchmark
    @Group("rings")
    public void own(Owner owner) {
        rings.ofCurrentThread().write(1, 2, 42);
    }

    @Benchmark
    @Group("rings")
    public void share(Sharer sharer) {
        rings.ofCurrentThread().write(1, 2, 42);
    }

    @State(Scope.Thread)
    public static class Owner {

        @Setup(Level.Trial)
        public void takeRing(SharedRingBenchmark benchmark) {
            benchmark.rings.ofCurrentThread();
            benchmark.ownersToCome.countDown();
        }
    }

    @State(Scope.Thread)
    public static class Sharer {

        @Setup(Level.Trial)
        public void comeLast(SharedRingBenchmark benchmark) throws InterruptedException {
            benchmark.ownersToCome.await();
        }
    }
}
