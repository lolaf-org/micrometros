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
import static org.lolaf.micrometros.core.memory.NativeMemory.DOUBLES;
import static org.lolaf.micrometros.core.memory.NativeMemory.LONGS;

import java.lang.invoke.VarHandle;
import java.nio.ByteBuffer;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;

/**
 * The last snapshot of one meter, written by a single thread of the consumer and read by any thread of the producer.
 * The row holds two copies, and a write goes to the one that is not current: a consumer that dies while it writes
 * leaves the previous snapshot whole.
 */
@AllArgsConstructor(access = AccessLevel.PACKAGE)
public final class SnapshotRow {

    private static final int COUNT = 0;
    private static final int TOTAL = 1;
    private static final int MAX = 2;
    private static final int FIRST_PERCENTILE = 3;

    private final int index;
    private final int percentileCount;
    private final ByteBuffer buffer;
    private final int versionOffset;

    /**
     * @return what the catalog names this row by
     */
    public int index() {
        return index;
    }

    /**
     * @throws IllegalArgumentException if the snapshot has not one value for each percentile of the meter
     */
    public void write(MeterSnapshot snapshot) {
        double[] percentileValues = snapshot.percentileValues();
        if (percentileValues.length != percentileCount) {
            throw new IllegalArgumentException(
                    "A snapshot of " + percentileValues.length + " percentiles for a row of " + percentileCount);
        }
        long nextVersion = (long) LONGS.getOpaque(buffer, versionOffset) + 1;
        // A reader that sees a value written below must then see that its copy is no longer the current one.
        VarHandle.storeStoreFence();
        LONGS.setOpaque(buffer, cellOffset(nextVersion, COUNT), snapshot.count());
        DOUBLES.setOpaque(buffer, cellOffset(nextVersion, TOTAL), snapshot.total());
        DOUBLES.setOpaque(buffer, cellOffset(nextVersion, MAX), snapshot.max());
        for (int percentile = 0; percentile < percentileCount; percentile++) {
            DOUBLES.setOpaque(
                    buffer, cellOffset(nextVersion, FIRST_PERCENTILE + percentile), percentileValues[percentile]);
        }
        LONGS.setRelease(buffer, versionOffset, nextVersion);
    }

    /**
     * @return the last snapshot written, its values all from the same write; zeros before the first
     */
    public MeterSnapshot read() {
        while (true) {
            long version = currentVersion();
            MeterSnapshot snapshot = copy(version);
            VarHandle.loadLoadFence();
            if ((long) LONGS.getOpaque(buffer, versionOffset) == version) {
                return snapshot;
            }
        }
    }

    public long count() {
        return (long) LONGS.getOpaque(buffer, cellOffset(currentVersion(), COUNT));
    }

    public double total() {
        return (double) DOUBLES.getOpaque(buffer, cellOffset(currentVersion(), TOTAL));
    }

    public double max() {
        return (double) DOUBLES.getOpaque(buffer, cellOffset(currentVersion(), MAX));
    }

    static int lineCount(int percentileCount) {
        int size = Long.BYTES + 2 * copySize(percentileCount);
        return (size + CACHE_LINE - 1) / CACHE_LINE;
    }

    private long currentVersion() {
        return (long) LONGS.getAcquire(buffer, versionOffset);
    }

    private MeterSnapshot copy(long version) {
        double[] percentileValues = new double[percentileCount];
        for (int percentile = 0; percentile < percentileCount; percentile++) {
            percentileValues[percentile] =
                    (double) DOUBLES.getOpaque(buffer, cellOffset(version, FIRST_PERCENTILE + percentile));
        }
        return new MeterSnapshot(
                (long) LONGS.getOpaque(buffer, cellOffset(version, COUNT)),
                (double) DOUBLES.getOpaque(buffer, cellOffset(version, TOTAL)),
                (double) DOUBLES.getOpaque(buffer, cellOffset(version, MAX)),
                percentileValues);
    }

    private int cellOffset(long version, int cell) {
        int copy = (int) (version & 1);
        return versionOffset + Long.BYTES + copy * copySize(percentileCount) + cell * Long.BYTES;
    }

    private static int copySize(int percentileCount) {
        return (FIRST_PERCENTILE + percentileCount) * Long.BYTES;
    }
}
