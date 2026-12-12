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

import java.io.UncheckedIOException;

import org.lolaf.micrometros.core.memory.MemoryProvider;

/**
 * The polled rows of a session, for the producer that hands them out. A row is never taken back: the consumer may
 * still read the one of a removed meter.
 */
public final class PolledRows {

    private final MemoryProvider memory;
    private PolledSegment segment;
    private int nextRowIndex;

    public PolledRows(MemoryProvider memory) {
        this.memory = memory;
        this.segment = null;
        this.nextRowIndex = 0;
    }

    /**
     * @return a row of cells at zero, for one meter
     * @throws UncheckedIOException if a segment is needed and cannot be created; the next call tries again
     */
    public synchronized PolledRow allocate() {
        int rowInSegment = nextRowIndex % PolledSegment.ROW_COUNT;
        if (rowInSegment == 0) {
            segment = PolledSegment.create(memory, nextRowIndex / PolledSegment.ROW_COUNT);
        }
        nextRowIndex++;
        return segment.row(rowInSegment);
    }
}
