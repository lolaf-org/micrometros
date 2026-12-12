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

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.lolaf.micrometros.core.memory.MappedFileMemoryProvider;

class SnapshotRowStressTest {

    private static final int PERCENTILE_COUNT = 5;

    private static final long WRITES = 5_000_000;

    @TempDir
    Path directory;

    @Test
    void a_snapshot_read_while_the_consumer_writes_never_mixes_two_writes() throws Exception {
        SnapshotRow read = new SnapshotRows(new MappedFileMemoryProvider(directory)).allocate(PERCENTILE_COUNT);
        SnapshotRow written = new SnapshotRowsWriter(new MappedFileMemoryProvider(directory))
                .row(read.index(), PERCENTILE_COUNT);
        Thread consumer = new Thread(() -> {
            for (long count = 1; count <= WRITES; count++) {
                written.write(snapshot(count));
            }
        });
        long mixed = 0;
        long outOfOrder = 0;
        long distinct = 0;
        long previousCount = 0;

        consumer.start();
        while (consumer.isAlive()) {
            MeterSnapshot snapshot = read.read();
            if (!snapshot.equals(snapshot(snapshot.count()))) {
                mixed++;
            }
            if (snapshot.count() < previousCount) {
                outOfOrder++;
            }
            if (snapshot.count() != previousCount) {
                distinct++;
            }
            previousCount = snapshot.count();
        }
        consumer.join();

        assertThat(mixed).as("snapshots mixing two writes").isZero();
        assertThat(outOfOrder).as("snapshots older than the one read before").isZero();
        assertThat(distinct).as("the reads overlapped the writes").isGreaterThan(1_000);
        assertThat(read.read()).isEqualTo(snapshot(WRITES));
    }

    private static MeterSnapshot snapshot(long count) {
        double[] percentileValues = new double[PERCENTILE_COUNT];
        for (int percentile = 0; percentile < PERCENTILE_COUNT; percentile++) {
            percentileValues[percentile] = count;
        }
        return new MeterSnapshot(count, count, count, percentileValues);
    }
}
