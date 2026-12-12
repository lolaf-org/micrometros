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

import java.util.Arrays;

import org.lolaf.micrometros.core.memory.MemoryProvider;
import org.lolaf.micrometros.core.memory.UnsupportedFormatException;

/**
 * The polled rows of a session, for the consumer, which learns of each row from the catalog.
 */
public final class PolledRowsReader {

    private final MemoryProvider memory;
    private PolledSegment[] segments;

    public PolledRowsReader(MemoryProvider memory) {
        this.memory = memory;
        this.segments = new PolledSegment[1];
    }

    /**
     * @param rowIndex the row a "meter added" event names
     * @throws UnsupportedFormatException if the file holding it is not a polled segment
     */
    public synchronized PolledRow row(int rowIndex) {
        return segment(rowIndex / PolledSegment.ROW_COUNT).row(rowIndex % PolledSegment.ROW_COUNT);
    }

    private PolledSegment segment(int segmentIndex) {
        if (segmentIndex >= segments.length) {
            segments = Arrays.copyOf(segments, segmentIndex + 1);
        }
        if (segments[segmentIndex] == null) {
            segments[segmentIndex] = PolledSegment.open(memory, segmentIndex);
        }
        return segments[segmentIndex];
    }
}
