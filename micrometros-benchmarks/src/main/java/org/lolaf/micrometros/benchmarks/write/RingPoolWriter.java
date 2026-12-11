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

import org.lolaf.micrometros.core.memory.DirectMemoryProvider;
import org.lolaf.micrometros.core.ring.FullRingPolicy;
import org.lolaf.micrometros.core.ring.Ring;
import org.lolaf.micrometros.core.ring.RingSet;

/**
 * The proposal: rings that belong to no thread, each behind a lock. A thread starts at the ring its id points
 * to, takes the next one when that one is busy, and drops the sample when every ring is.
 */
final class RingPoolWriter implements SampleWriter {

    private static final long GOLDEN_RATIO = 0x9E3779B97F4A7C15L;

    private final Ring[] rings;

    private final PaddedLocks locks;

    private final int mask;

    RingPoolWriter(int rings, int capacity) {
        if (Integer.bitCount(rings) != 1) {
            throw new IllegalArgumentException("The rings of a pool are a power of two, not " + rings);
        }
        RingSet ringSet =
                RingSet.create(new DirectMemoryProvider(), rings + 1, capacity, FullRingPolicy.OVERWRITE_OLDEST);
        this.rings = new Ring[rings];
        for (int ringIndex = 0; ringIndex < rings; ringIndex++) {
            this.rings[ringIndex] = ringSet.ring(ringIndex);
        }
        this.locks = new PaddedLocks(rings);
        this.mask = rings - 1;
    }

    @Override
    public boolean write(int meterIndex, int sampleTime, long value) {
        int first = (int) ((Thread.currentThread().getId() * GOLDEN_RATIO) >>> 32);
        for (int attempt = 0; attempt <= mask; attempt++) {
            int ringIndex = (first + attempt) & mask;
            if (locks.tryLock(ringIndex)) {
                rings[ringIndex].write(meterIndex, sampleTime, value);
                locks.unlock(ringIndex);
                return true;
            }
        }
        return false;
    }
}
