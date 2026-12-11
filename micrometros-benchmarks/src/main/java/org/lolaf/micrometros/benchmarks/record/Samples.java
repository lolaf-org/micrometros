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
package org.lolaf.micrometros.benchmarks.record;

import java.util.SplittableRandom;
import java.util.concurrent.TimeUnit;

import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.State;

/**
 * The values a thread records, spread from a microsecond to a hundred milliseconds so that a histogram fills
 * several buckets as a real one does, and drawn in advance so that drawing them is not measured.
 */
@State(Scope.Thread)
public class Samples {

    private static final int COUNT = 1 << 12;

    private static final int MASK = COUNT - 1;

    private static final double SMALLEST = TimeUnit.MICROSECONDS.toNanos(1);

    private static final double LARGEST = TimeUnit.MILLISECONDS.toNanos(100);

    private final long[] values;

    private int next;

    public Samples() {
        this.values = new long[COUNT];
        SplittableRandom random = new SplittableRandom(Thread.currentThread().getId());
        double logRange = Math.log(LARGEST / SMALLEST);
        for (int rank = 0; rank < COUNT; rank++) {
            values[rank] = (long) (SMALLEST * Math.exp(random.nextDouble() * logRange));
        }
        this.next = 0;
    }

    /**
     * @return nanoseconds for a timer, or an amount for a distribution summary
     */
    public long next() {
        return values[next++ & MASK];
    }
}
