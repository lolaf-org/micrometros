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

import java.io.UncheckedIOException;

import org.lolaf.micrometros.core.memory.MemoryProvider;

/**
 * The counter rows of a session, for the producer that hands them out. A row is never taken back: a thread may
 * still hold a removed counter, and must not add to another one.
 */
public final class CounterRows {

    private final MemoryProvider memory;
    private final int ringCount;
    private final int rowsPerSegment;
    private CounterSegment segment;
    private int nextRowIndex;

    /**
     * @param ringCount      every ring, the shared one included
     * @param rowsPerSegment the counters each segment file holds, a multiple of the cells of a cache line
     */
    public CounterRows(MemoryProvider memory, int ringCount, int rowsPerSegment) {
        CounterSegment.cellsSize(ringCount, rowsPerSegment);
        this.memory = memory;
        this.ringCount = ringCount;
        this.rowsPerSegment = rowsPerSegment;
        this.segment = null;
        this.nextRowIndex = 0;
    }

    /**
     * @return a row of cells at zero, for one counter
     * @throws UncheckedIOException if a segment is needed and cannot be created; the next call tries again
     */
    public synchronized CounterRow allocate() {
        int rowInSegment = nextRowIndex % rowsPerSegment;
        if (rowInSegment == 0) {
            segment = CounterSegment.create(memory, nextRowIndex / rowsPerSegment, ringCount, rowsPerSegment);
        }
        nextRowIndex++;
        return segment.row(rowInSegment);
    }
}
