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
import java.util.Arrays;

import org.lolaf.micrometros.core.memory.FileHeader;
import org.lolaf.micrometros.core.memory.FileKind;
import org.lolaf.micrometros.core.memory.MemoryProvider;
import org.lolaf.micrometros.core.memory.UnsupportedFormatException;

/**
 * The rings of a session, for the consumer that reads them.
 */
public final class RingSetReader {

    private final RingReader[] readers;

    private RingSetReader(ByteBuffer buffer, int ringCount, int capacity, FullRingPolicy policy) {
        this.readers = new RingReader[ringCount];
        for (int ringIndex = 0; ringIndex < ringCount; ringIndex++) {
            readers[ringIndex] =
                    new RingReader(RingLayout.ringBuffer(buffer, ringIndex, capacity), capacity, policy);
        }
    }

    /**
     * @param ringCount every ring, the shared one included, as the session announces it
     * @param capacity  the slots of each ring, as the session announces it
     * @param policy    what the writers do when a ring is full, as the session announces it
     * @throws UnsupportedFormatException if the file is not the rings of such a session
     */
    public static RingSetReader open(MemoryProvider memory, int ringCount, int capacity, FullRingPolicy policy) {
        int expectedSize = RingLayout.fileSize(ringCount, capacity);
        ByteBuffer buffer = memory.open(RingLayout.FILE_NAME);
        FileHeader.verify(buffer, FileKind.RINGS);
        if (buffer.capacity() != expectedSize) {
            throw new UnsupportedFormatException(ringCount + " rings of " + capacity + " samples take "
                    + expectedSize + " bytes, the file has " + buffer.capacity());
        }
        return new RingSetReader(buffer, ringCount, capacity, policy);
    }

    /**
     * @return the number of samples handed over
     * @see RingReader#drain(SampleHandler)
     */
    public int drain(SampleHandler handler) {
        int drained = 0;
        for (RingReader reader : readers) {
            drained += reader.drain(handler);
        }
        return drained;
    }

    /**
     * @return the samples lost in all the rings; readable from any thread
     * @see RingReader#lostSamples()
     */
    public long lostSamples() {
        return Arrays.stream(readers).mapToLong(RingReader::lostSamples).sum();
    }

    /**
     * @return the samples dropped from all the rings; readable from any thread
     * @see RingReader#droppedSamples()
     */
    public long droppedSamples() {
        return Arrays.stream(readers).mapToLong(RingReader::droppedSamples).sum();
    }

    public int ringCount() {
        return readers.length;
    }

    /**
     * @param ringIndex the last one is the shared ring
     */
    public RingReader reader(int ringIndex) {
        return readers[ringIndex];
    }
}
