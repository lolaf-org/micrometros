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

import static org.lolaf.micrometros.core.memory.NativeMemory.DOUBLES;

import java.nio.ByteBuffer;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;

/**
 * The cells of one counter, one per ring, each holding what the threads writing to that ring have added since
 * the session started. The counter's value is their sum.
 */
@AllArgsConstructor(access = AccessLevel.PACKAGE)
public final class CounterRow {

    private final int index;
    private final ByteBuffer buffer;
    private final int firstCellOffset;
    private final int bytesBetweenCells;
    private final int ringCount;

    /**
     * @return what the catalog names this row by
     */
    public int index() {
        return index;
    }

    /**
     * For the thread that owns the ring only: nothing protects the cell from a second writer.
     */
    public void add(int ringIndex, double amount) {
        int cellOffset = cellOffset(ringIndex);
        DOUBLES.setOpaque(buffer, cellOffset, (double) DOUBLES.get(buffer, cellOffset) + amount);
    }

    /**
     * For the cell of the shared ring, which several threads write. Slower than {@link #add}.
     */
    public void addAtomically(int ringIndex, double amount) {
        int cellOffset = cellOffset(ringIndex);
        double value;
        do {
            value = (double) DOUBLES.getVolatile(buffer, cellOffset);
        } while (!(boolean) DOUBLES.compareAndSet(buffer, cellOffset, value, value + amount));
    }

    /**
     * @return the counter's value; readable from any thread and from the other side
     */
    public double sum() {
        double sum = 0;
        for (int ringIndex = 0; ringIndex < ringCount; ringIndex++) {
            sum += (double) DOUBLES.getOpaque(buffer, cellOffset(ringIndex));
        }
        return sum;
    }

    private int cellOffset(int ringIndex) {
        return firstCellOffset + ringIndex * bytesBetweenCells;
    }
}
