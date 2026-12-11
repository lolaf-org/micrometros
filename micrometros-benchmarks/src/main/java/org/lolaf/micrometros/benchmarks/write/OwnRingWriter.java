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
import org.lolaf.micrometros.core.ring.RingReader;
import org.lolaf.micrometros.core.ring.RingSet;
import org.lolaf.micrometros.core.ring.RingSetReader;
import org.lolaf.micrometros.registry.ring.RingAssignments;

/**
 * Today's way: a ring per thread, found through a thread local, and the shared ring behind a spin lock for the
 * threads beyond the rings.
 */
final class OwnRingWriter implements SampleWriter {

    private final RingAssignments rings;

    private final RingReader sharedRing;

    OwnRingWriter(int rings, int capacity) {
        DirectMemoryProvider memory = new DirectMemoryProvider();
        this.rings = new RingAssignments(
                RingSet.create(memory, rings + 1, capacity, FullRingPolicy.OVERWRITE_OLDEST));
        this.sharedRing = RingSetReader.open(memory, rings + 1, capacity, FullRingPolicy.OVERWRITE_OLDEST)
                .reader(rings);
    }

    /**
     * Written by the threads beyond the rings, which do not know they dropped one.
     */
    long droppedSamples() {
        return sharedRing.droppedSamples();
    }

    @Override
    public boolean write(int meterIndex, int sampleTime, long value) {
        rings.ofCurrentThread().write(meterIndex, sampleTime, value);
        return true;
    }
}
