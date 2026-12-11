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
 * A ring per meter, which every thread recording the meter writes, one at a time.
 */
final class RingPerMeterWriter implements SampleWriter {

    private final Ring[] rings;

    private final PaddedLocks locks;

    RingPerMeterWriter(int meters, int capacity) {
        RingSet ringSet =
                RingSet.create(new DirectMemoryProvider(), meters + 1, capacity, FullRingPolicy.OVERWRITE_OLDEST);
        this.rings = new Ring[meters];
        for (int meterIndex = 0; meterIndex < meters; meterIndex++) {
            this.rings[meterIndex] = ringSet.ring(meterIndex);
        }
        this.locks = new PaddedLocks(meters);
    }

    @Override
    public boolean write(int meterIndex, int sampleTime, long value) {
        locks.lock(meterIndex);
        rings[meterIndex].write(meterIndex, sampleTime, value);
        locks.unlock(meterIndex);
        return true;
    }
}
