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
package org.lolaf.micrometros.core.counter;

import static org.lolaf.micrometros.core.memory.NativeMemory.CACHE_LINE;

import java.nio.ByteBuffer;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;

import org.lolaf.micrometros.core.memory.FileHeader;
import org.lolaf.micrometros.core.memory.FileKind;
import org.lolaf.micrometros.core.memory.MemoryProvider;
import org.lolaf.micrometros.core.memory.UnsupportedFormatException;

/**
 * One file of counter cells: after the header, one block of cells per ring, a counter having the cell of the same
 * rank in each block. Cells are grouped by ring and not by counter so that a cache line is written by one thread
 * only: two threads incrementing one counter never slow each other.
 */
@AllArgsConstructor(access = AccessLevel.PRIVATE)
final class CounterSegment {

    private static final String FILE_NAME_PREFIX = "counters-";
    private static final int CELLS_PER_CACHE_LINE = CACHE_LINE / Double.BYTES;

    private final ByteBuffer buffer;
    private final int segmentIndex;
    private final int ringCount;
    private final int rowCount;

    static CounterSegment create(MemoryProvider memory, int segmentIndex, int ringCount, int rowCount) {
        int size = FileHeader.SIZE + cellsSize(ringCount, rowCount);
        ByteBuffer buffer = memory.create(fileName(segmentIndex), size);
        FileHeader.write(buffer, FileKind.COUNTERS);
        return new CounterSegment(buffer, segmentIndex, ringCount, rowCount);
    }

    /**
     * The rows are not announced anywhere: every segment of a session has as many, and the file's size tells.
     */
    static CounterSegment open(MemoryProvider memory, int segmentIndex, int ringCount) {
        requireRings(ringCount);
        ByteBuffer buffer = memory.open(fileName(segmentIndex));
        FileHeader.verify(buffer, FileKind.COUNTERS);
        int cellsSize = buffer.capacity() - FileHeader.SIZE;
        int blockSize = cellsSize / ringCount;
        if (blockSize == 0 || blockSize % CACHE_LINE != 0 || blockSize * ringCount != cellsSize) {
            throw new UnsupportedFormatException("A file of " + buffer.capacity()
                    + " bytes is not a counters segment for " + ringCount + " rings");
        }
        return new CounterSegment(buffer, segmentIndex, ringCount, blockSize / Double.BYTES);
    }

    /**
     * @throws IllegalArgumentException if no segment can have these dimensions
     */
    static int cellsSize(int ringCount, int rowCount) {
        requireRings(ringCount);
        if (rowCount < CELLS_PER_CACHE_LINE || rowCount % CELLS_PER_CACHE_LINE != 0) {
            throw new IllegalArgumentException(
                    "The rows must be a multiple of " + CELLS_PER_CACHE_LINE + ", not " + rowCount);
        }
        long cellsSize = (long) ringCount * rowCount * Double.BYTES;
        if (cellsSize > Integer.MAX_VALUE - FileHeader.SIZE) {
            throw new IllegalArgumentException(rowCount + " counters for " + ringCount + " rings need " + cellsSize
                    + " bytes, more than one buffer holds");
        }
        return (int) cellsSize;
    }

    int rowCount() {
        return rowCount;
    }

    CounterRow row(int rowInSegment) {
        if (rowInSegment < 0 || rowInSegment >= rowCount) {
            throw new IndexOutOfBoundsException("Row " + rowInSegment + " of " + rowCount);
        }
        return new CounterRow(
                segmentIndex * rowCount + rowInSegment,
                buffer,
                FileHeader.SIZE + rowInSegment * Double.BYTES,
                rowCount * Double.BYTES,
                ringCount);
    }

    private static void requireRings(int ringCount) {
        if (ringCount < 1) {
            throw new IllegalArgumentException("At least the shared ring is needed, not " + ringCount + " rings");
        }
    }

    private static String fileName(int segmentIndex) {
        return FILE_NAME_PREFIX + segmentIndex;
    }
}
