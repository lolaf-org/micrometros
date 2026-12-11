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

import java.util.Arrays;

import org.lolaf.micrometros.core.memory.MemoryProvider;
import org.lolaf.micrometros.core.memory.UnsupportedFormatException;

/**
 * The counter rows of a session, for the consumer, which learns of each row from the catalog.
 */
public final class CounterRowsReader {

    private final MemoryProvider memory;
    private final int ringCount;
    private CounterSegment[] segments;

    /**
     * @param ringCount every ring, the shared one included, as the session announces it
     */
    public CounterRowsReader(MemoryProvider memory, int ringCount) {
        this.memory = memory;
        this.ringCount = ringCount;
        this.segments = new CounterSegment[1];
    }

    /**
     * @param rowIndex the row a "meter added" event names
     * @throws UnsupportedFormatException if the segment holding it is not one of such a session
     */
    public synchronized CounterRow row(int rowIndex) {
        int rowsPerSegment = segment(0).rowCount();
        return segment(rowIndex / rowsPerSegment).row(rowIndex % rowsPerSegment);
    }

    private CounterSegment segment(int segmentIndex) {
        if (segmentIndex >= segments.length) {
            segments = Arrays.copyOf(segments, segmentIndex + 1);
        }
        if (segments[segmentIndex] == null) {
            segments[segmentIndex] = CounterSegment.open(memory, segmentIndex, ringCount);
        }
        return segments[segmentIndex];
    }
}
