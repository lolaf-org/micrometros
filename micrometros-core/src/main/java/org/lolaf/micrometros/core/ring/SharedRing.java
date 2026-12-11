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

import java.nio.ByteBuffer;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * The ring of the threads left without one of their own, and the only one several threads write to. It adds a
 * lock in front of an ordinary ring and no second algorithm, so the consumer reads it like any other.
 */
public final class SharedRing implements Ring {

    private final Ring ring;
    private final ByteBuffer buffer;
    private final AtomicBoolean locked;

    SharedRing(Ring ring, ByteBuffer buffer) {
        this.ring = ring;
        this.buffer = buffer;
        this.locked = new AtomicBoolean();
    }

    /**
     * Never waits: a thread that finds another one writing drops its sample and counts it. Waiting made every
     * thread of the shared ring wait for one that had lost its core while writing.
     */
    @Override
    public void write(int meterIndex, int sampleTime, long value) {
        if (locked.get() || !locked.compareAndSet(false, true)) {
            LONGS.getAndAdd(buffer, DROPPED_SAMPLES_OFFSET, 1L);
            return;
        }
        try {
            ring.write(meterIndex, sampleTime, value);
        } finally {
            locked.setRelease(false);
        }
    }

    /**
     * Another thread may take the room before this one writes.
     */
    @Override
    public boolean hasRoom() {
        return ring.hasRoom();
    }
}
