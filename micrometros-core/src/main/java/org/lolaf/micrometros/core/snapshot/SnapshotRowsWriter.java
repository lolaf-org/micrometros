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

import java.util.Arrays;

import org.lolaf.micrometros.core.memory.MemoryProvider;
import org.lolaf.micrometros.core.memory.UnsupportedFormatException;

/**
 * The snapshot rows of a session, for the consumer that writes them and learns of each from the catalog.
 */
public final class SnapshotRowsWriter {

    private final MemoryProvider memory;
    private SnapshotSegment[] segments;

    public SnapshotRowsWriter(MemoryProvider memory) {
        this.memory = memory;
        this.segments = new SnapshotSegment[1];
    }

    /**
     * @param rowIndex        the row a "meter added" event names
     * @param percentileCount of the same event
     * @throws UnsupportedFormatException if the file holding it is not a snapshot segment
     */
    public synchronized SnapshotRow row(int rowIndex, int percentileCount) {
        return segment(rowIndex / SnapshotSegment.LINE_COUNT)
                .row(rowIndex % SnapshotSegment.LINE_COUNT, percentileCount);
    }

    private SnapshotSegment segment(int segmentIndex) {
        if (segmentIndex >= segments.length) {
            segments = Arrays.copyOf(segments, segmentIndex + 1);
        }
        if (segments[segmentIndex] == null) {
            segments[segmentIndex] = SnapshotSegment.open(memory, segmentIndex);
        }
        return segments[segmentIndex];
    }
}
