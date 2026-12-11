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

import java.nio.ByteBuffer;

import org.lolaf.micrometros.core.memory.FileHeader;
import org.lolaf.micrometros.core.memory.FileKind;
import org.lolaf.micrometros.core.memory.MemoryProvider;

/**
 * The rings of a session, for the producer that writes them: one per thread, then the shared ring.
 */
public final class RingSet {

    private final Ring[] rings;
    private final SharedRing sharedRing;

    private RingSet(ByteBuffer buffer, int ringCount, int capacity, FullRingPolicy policy) {
        this.rings = new Ring[ringCount - 1];
        for (int ringIndex = 0; ringIndex < rings.length; ringIndex++) {
            rings[ringIndex] = createRing(RingLayout.ringBuffer(buffer, ringIndex, capacity), capacity, policy);
        }
        ByteBuffer sharedRingBuffer = RingLayout.ringBuffer(buffer, rings.length, capacity);
        this.sharedRing = new SharedRing(createRing(sharedRingBuffer, capacity, policy), sharedRingBuffer);
    }

    /**
     * @param ringCount every ring, the shared one included
     * @param capacity  the slots of each ring, a power of two
     */
    public static RingSet create(MemoryProvider memory, int ringCount, int capacity, FullRingPolicy policy) {
        ByteBuffer buffer = memory.create(RingLayout.FILE_NAME, RingLayout.fileSize(ringCount, capacity));
        FileHeader.write(buffer, FileKind.RINGS);
        return new RingSet(buffer, ringCount, capacity, policy);
    }

    /**
     * @return the index of the shared ring, which is the number of rings a thread can own
     */
    public int sharedRingIndex() {
        return rings.length;
    }

    /**
     * @param ringIndex below {@link #sharedRingIndex()}
     * @return a ring for one thread to own
     */
    public Ring ring(int ringIndex) {
        return rings[ringIndex];
    }

    public SharedRing sharedRing() {
        return sharedRing;
    }

    private static Ring createRing(ByteBuffer buffer, int capacity, FullRingPolicy policy) {
        if (policy == FullRingPolicy.DROP_NEWEST) {
            return new DropNewestRing(buffer, capacity);
        }
        return new OverwriteOldestRing(buffer, capacity);
    }
}
