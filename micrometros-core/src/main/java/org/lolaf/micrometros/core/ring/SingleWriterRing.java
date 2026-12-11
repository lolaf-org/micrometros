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
import static org.lolaf.micrometros.core.ring.RingLayout.WRITE_POSITION_OFFSET;

import java.nio.ByteBuffer;

/**
 * How a ring of one writer adds a sample, whatever it does when it is full.
 */
abstract class SingleWriterRing implements Ring {

    final ByteBuffer buffer;
    private final int slotMask;

    SingleWriterRing(ByteBuffer buffer, int capacity) {
        this.buffer = buffer;
        this.slotMask = capacity - 1;
    }

    final long writePosition() {
        return (long) LONGS.get(buffer, WRITE_POSITION_OFFSET);
    }

    final void append(int meterIndex, int sampleTime, long value) {
        long writePosition = writePosition();
        int slotOffset = RingLayout.slotOffset((int) writePosition & slotMask);
        LONGS.set(buffer, slotOffset, RingLayout.meterIndexAndTime(meterIndex, sampleTime));
        LONGS.set(buffer, slotOffset + Long.BYTES, value);
        LONGS.setRelease(buffer, WRITE_POSITION_OFFSET, writePosition + 1);
    }
}
