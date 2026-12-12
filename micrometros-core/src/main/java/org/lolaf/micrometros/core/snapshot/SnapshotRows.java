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

import java.io.UncheckedIOException;

import org.lolaf.micrometros.core.memory.MemoryProvider;

/**
 * The snapshot rows of a session, for the producer that hands them out. A row is never taken back: the consumer may
 * still write the one of a removed meter.
 */
public final class SnapshotRows {

    private final MemoryProvider memory;
    private SnapshotSegment segment;
    private int segmentCount;
    private int nextLine;

    public SnapshotRows(MemoryProvider memory) {
        this.memory = memory;
        this.segment = null;
        this.segmentCount = 0;
        this.nextLine = SnapshotSegment.LINE_COUNT;
    }

    /**
     * @return a row of zeros, for one meter
     * @throws UncheckedIOException     if a segment is needed and cannot be created; the next call tries again
     * @throws IllegalArgumentException if a segment cannot hold that many percentiles
     */
    public synchronized SnapshotRow allocate(int percentileCount) {
        int lineCount = SnapshotRow.lineCount(percentileCount);
        if (lineCount > SnapshotSegment.LINE_COUNT) {
            throw new IllegalArgumentException("Too many percentiles for a snapshot: " + percentileCount);
        }
        if (nextLine + lineCount > SnapshotSegment.LINE_COUNT) {
            segment = SnapshotSegment.create(memory, segmentCount);
            segmentCount++;
            nextLine = 0;
        }
        SnapshotRow row = segment.row(nextLine, percentileCount);
        nextLine += lineCount;
        return row;
    }
}
