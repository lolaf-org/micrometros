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

import static org.lolaf.micrometros.core.memory.NativeMemory.DOUBLES;

import java.nio.ByteBuffer;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;

/**
 * The cells of one polled meter, as many whatever its type. Each is read whole, but two of them may come from two
 * successive writes.
 */
@AllArgsConstructor(access = AccessLevel.PACKAGE)
public final class PolledRow {

    /**
     * The only cell of a gauge, a time gauge (in nanoseconds) and a function counter.
     */
    public static final int VALUE = 0;

    /**
     * A function timer's count, or a long task timer's active tasks.
     */
    public static final int COUNT = 0;

    /**
     * Of a function timer or a long task timer.
     */
    public static final int TOTAL_NANOS = 1;

    /**
     * Of a long task timer.
     */
    public static final int MAX_NANOS = 2;

    static final int CELL_COUNT = 4;

    private final int index;
    private final ByteBuffer buffer;
    private final int firstCellOffset;

    /**
     * @return what the catalog names this row by
     */
    public int index() {
        return index;
    }

    /**
     * @param cell {@link #VALUE}, {@link #COUNT}, {@link #TOTAL_NANOS} or {@link #MAX_NANOS}
     */
    public void set(int cell, double value) {
        DOUBLES.setOpaque(buffer, cellOffset(cell), value);
    }

    /**
     * @param cell {@link #VALUE}, {@link #COUNT}, {@link #TOTAL_NANOS} or {@link #MAX_NANOS}
     * @return the last value set, zero before the first; readable from any thread and from the other side
     */
    public double get(int cell) {
        return (double) DOUBLES.getOpaque(buffer, cellOffset(cell));
    }

    private int cellOffset(int cell) {
        return firstCellOffset + cell * Double.BYTES;
    }
}
