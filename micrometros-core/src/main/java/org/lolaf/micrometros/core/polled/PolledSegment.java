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
package org.lolaf.micrometros.core.polled;

import java.nio.ByteBuffer;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;

import org.lolaf.micrometros.core.memory.FileHeader;
import org.lolaf.micrometros.core.memory.FileKind;
import org.lolaf.micrometros.core.memory.MemoryProvider;
import org.lolaf.micrometros.core.memory.UnsupportedFormatException;

/**
 * One file of polled rows: one after the other, following the header.
 */
@AllArgsConstructor(access = AccessLevel.PRIVATE)
final class PolledSegment {

    static final int ROW_COUNT = 512;

    private static final String FILE_NAME_PREFIX = "polled-";
    private static final int ROW_SIZE = PolledRow.CELL_COUNT * Double.BYTES;
    private static final int SIZE = FileHeader.SIZE + ROW_COUNT * ROW_SIZE;

    private final ByteBuffer buffer;
    private final int segmentIndex;

    static PolledSegment create(MemoryProvider memory, int segmentIndex) {
        ByteBuffer buffer = memory.create(fileName(segmentIndex), SIZE);
        FileHeader.write(buffer, FileKind.POLLED);
        return new PolledSegment(buffer, segmentIndex);
    }

    static PolledSegment open(MemoryProvider memory, int segmentIndex) {
        ByteBuffer buffer = memory.open(fileName(segmentIndex));
        FileHeader.verify(buffer, FileKind.POLLED);
        if (buffer.capacity() != SIZE) {
            throw new UnsupportedFormatException(
                    "A file of " + buffer.capacity() + " bytes is not a polled segment, which has " + SIZE);
        }
        return new PolledSegment(buffer, segmentIndex);
    }

    PolledRow row(int rowInSegment) {
        return new PolledRow(
                segmentIndex * ROW_COUNT + rowInSegment, buffer, FileHeader.SIZE + rowInSegment * ROW_SIZE);
    }

    private static String fileName(int segmentIndex) {
        return FILE_NAME_PREFIX + segmentIndex;
    }
}
