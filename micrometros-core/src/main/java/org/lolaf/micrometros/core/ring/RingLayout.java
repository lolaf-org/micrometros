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

import static org.lolaf.micrometros.core.memory.NativeMemory.CACHE_LINE;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.LongBuffer;

import lombok.experimental.UtilityClass;

import org.lolaf.micrometros.core.memory.FileHeader;

/**
 * Where everything is in the {@code rings} file: the file header, then each ring as four header lines and its
 * slots. The writer's position, the reader's and the count of dropped samples are on separate cache lines, so that
 * no thread slows another by writing its own. The fourth line is unused: without it, the two positions of some rings
 * would be in one pair of lines, which processors load together.
 */
@UtilityClass
class RingLayout {

    static final String FILE_NAME = "rings";
    static final int MIN_CAPACITY = 4;
    static final int WRITE_POSITION_OFFSET = 0;
    static final int READ_POSITION_OFFSET = CACHE_LINE;
    static final int DROPPED_SAMPLES_OFFSET = 2 * CACHE_LINE;
    private static final int SLOTS_OFFSET = 4 * CACHE_LINE;
    private static final int SAMPLE_SIZE = 2 * Long.BYTES;
    private static final long SAMPLE_TIME_MASK = 0xFFFF_FFFFL;

    /**
     * @throws IllegalArgumentException if no file can have these dimensions
     */
    static int fileSize(int ringCount, int capacity) {
        if (ringCount < 1) {
            throw new IllegalArgumentException("At least the shared ring is needed, not " + ringCount + " rings");
        }
        if (capacity < MIN_CAPACITY || Integer.bitCount(capacity) != 1) {
            throw new IllegalArgumentException(
                    "The ring capacity must be a power of two, " + MIN_CAPACITY + " or more, not " + capacity);
        }
        long size = FileHeader.SIZE + ringCount * ringSize(capacity);
        if (size > Integer.MAX_VALUE) {
            throw new IllegalArgumentException(ringCount + " rings of " + capacity
                    + " samples need " + size + " bytes, more than one buffer holds");
        }
        return (int) size;
    }

    static ByteBuffer ringBuffer(ByteBuffer rings, int ringIndex, int capacity) {
        long ringSize = ringSize(capacity);
        int ringOffset = (int) (FileHeader.SIZE + ringIndex * ringSize);
        return rings.duplicate().position(ringOffset).limit((int) (ringOffset + ringSize)).slice();
    }

    static int slotOffset(int slot) {
        return SLOTS_OFFSET + slot * SAMPLE_SIZE;
    }

    static LongBuffer slots(ByteBuffer ring) {
        return ring.duplicate().position(SLOTS_OFFSET).slice().order(ByteOrder.nativeOrder()).asLongBuffer();
    }

    static long meterIndexAndTime(int meterIndex, int sampleTime) {
        return (long) meterIndex << Integer.SIZE | sampleTime & SAMPLE_TIME_MASK;
    }

    static int meterIndex(long meterIndexAndTime) {
        return (int) (meterIndexAndTime >>> Integer.SIZE);
    }

    static int sampleTime(long meterIndexAndTime) {
        return (int) meterIndexAndTime;
    }

    private static long ringSize(int capacity) {
        return SLOTS_OFFSET + (long) capacity * SAMPLE_SIZE;
    }
}
