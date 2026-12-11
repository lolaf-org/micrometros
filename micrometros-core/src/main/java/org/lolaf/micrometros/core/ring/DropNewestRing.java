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
package org.lolaf.micrometros.core.ring;

import static org.lolaf.micrometros.core.memory.NativeMemory.LONGS;
import static org.lolaf.micrometros.core.ring.RingLayout.DROPPED_SAMPLES_OFFSET;
import static org.lolaf.micrometros.core.ring.RingLayout.READ_POSITION_OFFSET;

import java.nio.ByteBuffer;

/**
 * A ring whose writer never overwrites an unread sample: when it is full, the new sample is dropped and counted.
 * The writer keeps its own copy of the read position and reads the reader's cache line only when that copy says
 * the ring is full, so about once per turn of the ring.
 */
final class DropNewestRing extends SingleWriterRing {

    private final int capacity;
    private long knownReadPosition;

    DropNewestRing(ByteBuffer buffer, int capacity) {
        super(buffer, capacity);
        this.capacity = capacity;
        this.knownReadPosition = readPosition();
    }

    /**
     * A copy of the read position left behind by a previous owner of the ring is only older, which costs one more
     * look at the reader's line, never an overwritten sample. The count of dropped samples is added to atomically
     * because the shared ring's threads add theirs without its lock.
     */
    @Override
    public void write(int meterIndex, int sampleTime, long value) {
        if (hasRoom()) {
            append(meterIndex, sampleTime, value);
        } else {
            LONGS.getAndAdd(buffer, DROPPED_SAMPLES_OFFSET, 1L);
        }
    }

    @Override
    public boolean hasRoom() {
        long lowestReadPosition = writePosition() - capacity + 1;
        if (knownReadPosition < lowestReadPosition) {
            knownReadPosition = readPosition();
        }
        return knownReadPosition >= lowestReadPosition;
    }

    private long readPosition() {
        return (long) LONGS.getAcquire(buffer, READ_POSITION_OFFSET);
    }
}
