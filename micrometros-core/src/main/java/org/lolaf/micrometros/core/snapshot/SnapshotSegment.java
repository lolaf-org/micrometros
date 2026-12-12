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
package org.lolaf.micrometros.core.snapshot;

import static org.lolaf.micrometros.core.memory.NativeMemory.CACHE_LINE;

import java.nio.ByteBuffer;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;

import org.lolaf.micrometros.core.memory.FileHeader;
import org.lolaf.micrometros.core.memory.FileKind;
import org.lolaf.micrometros.core.memory.MemoryProvider;
import org.lolaf.micrometros.core.memory.UnsupportedFormatException;

/**
 * One file of snapshot rows, after the header. A row takes as many cache lines as its percentiles need, all in one
 * segment, and its index is the number of its first line.
 */
@AllArgsConstructor(access = AccessLevel.PRIVATE)
final class SnapshotSegment {

    static final int LINE_COUNT = 512;

    private static final String FILE_NAME_PREFIX = "snapshots-";
    private static final int SIZE = FileHeader.SIZE + LINE_COUNT * CACHE_LINE;

    private final ByteBuffer buffer;
    private final int segmentIndex;

    static SnapshotSegment create(MemoryProvider memory, int segmentIndex) {
        ByteBuffer buffer = memory.create(fileName(segmentIndex), SIZE);
        FileHeader.write(buffer, FileKind.SNAPSHOTS);
        return new SnapshotSegment(buffer, segmentIndex);
    }

    static SnapshotSegment open(MemoryProvider memory, int segmentIndex) {
        ByteBuffer buffer = memory.open(fileName(segmentIndex));
        FileHeader.verify(buffer, FileKind.SNAPSHOTS);
        if (buffer.capacity() != SIZE) {
            throw new UnsupportedFormatException(
                    "A file of " + buffer.capacity() + " bytes is not a snapshot segment, which has " + SIZE);
        }
        return new SnapshotSegment(buffer, segmentIndex);
    }

    SnapshotRow row(int lineInSegment, int percentileCount) {
        return new SnapshotRow(
                segmentIndex * LINE_COUNT + lineInSegment,
                percentileCount,
                buffer,
                FileHeader.SIZE + lineInSegment * CACHE_LINE);
    }

    private static String fileName(int segmentIndex) {
        return FILE_NAME_PREFIX + segmentIndex;
    }
}
