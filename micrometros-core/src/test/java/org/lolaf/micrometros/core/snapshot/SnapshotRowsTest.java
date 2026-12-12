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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.lolaf.micrometros.core.memory.FileHeader;
import org.lolaf.micrometros.core.memory.FileKind;
import org.lolaf.micrometros.core.memory.MappedFileMemoryProvider;
import org.lolaf.micrometros.core.memory.MemoryFailingOnce;
import org.lolaf.micrometros.core.memory.MemoryProvider;
import org.lolaf.micrometros.core.memory.NativeMemory;
import org.lolaf.micrometros.core.memory.UnsupportedFormatException;

/**
 * Every test reads through one mapping of the files and writes through another, as a producer and a consumer do.
 */
class SnapshotRowsTest {

    private static final int MOST_PERCENTILES = 2_044;

    @TempDir
    Path directory;

    @Test
    void no_file_exists_before_the_first_row() {
        SnapshotRows rows = new SnapshotRows(memory());
        assertThat(directory).isEmptyDirectory();

        rows.allocate(0);

        assertThat(directory.resolve("snapshots-0")).exists();
    }

    @Test
    void a_row_the_consumer_never_wrote_holds_zeros() {
        SnapshotRow row = new SnapshotRows(memory()).allocate(2);

        assertThat(row.read()).isEqualTo(new MeterSnapshot(0, 0, 0, new double[2]));
        assertThat(row.count()).isZero();
        assertThat(row.total()).isZero();
        assertThat(row.max()).isZero();
    }

    @Test
    void the_producer_reads_the_last_snapshot_the_consumer_wrote() {
        SnapshotRow read = new SnapshotRows(memory()).allocate(2);
        SnapshotRow written = new SnapshotRowsWriter(memory()).row(read.index(), 2);

        for (int count = 1; count <= 5; count++) {
            MeterSnapshot snapshot = snapshot(count, 2);
            written.write(snapshot);

            assertThat(read.read()).isEqualTo(snapshot);
            assertThat(read.count()).isEqualTo(snapshot.count());
            assertThat(read.total()).isEqualTo(snapshot.total());
            assertThat(read.max()).isEqualTo(snapshot.max());
        }
    }

    @Test
    void a_consumer_that_restarts_replaces_the_snapshot_of_the_previous_one() {
        SnapshotRow read = new SnapshotRows(memory()).allocate(1);
        new SnapshotRowsWriter(memory()).row(read.index(), 1).write(snapshot(1_000, 1));

        new SnapshotRowsWriter(memory()).row(read.index(), 1).write(snapshot(3, 1));

        assertThat(read.read()).isEqualTo(snapshot(3, 1));
    }

    @Test
    void a_consumer_that_dies_while_it_writes_leaves_the_previous_snapshot() {
        SnapshotRow read = new SnapshotRows(memory()).allocate(0);
        SnapshotRow written = new SnapshotRowsWriter(memory()).row(read.index(), 0);
        written.write(snapshot(1, 0));
        ByteBuffer file = memory().open("snapshots-0");

        int firstCellOfTheNextWrite = FileHeader.SIZE + Long.BYTES;
        file.putLong(firstCellOfTheNextWrite, 999);

        assertThat(read.read()).isEqualTo(snapshot(1, 0));
        assertThat(read.count()).isEqualTo(1);
    }

    @ParameterizedTest
    @CsvSource({"0, 1", "1, 2", "4, 2", "5, 3", "8, 3", "9, 4"})
    void a_row_takes_the_cache_lines_its_percentiles_need(int percentileCount, int lineCount) {
        SnapshotRows rows = new SnapshotRows(memory());

        assertThat(rows.allocate(percentileCount).index()).isZero();

        assertThat(rows.allocate(0).index()).isEqualTo(lineCount);
    }

    @Test
    void no_row_overlaps_another_or_spans_two_segments() {
        SnapshotRows rows = new SnapshotRows(memory());
        List<SnapshotRow> allocated = new ArrayList<>();
        for (int meter = 0; meter < 800; meter++) {
            allocated.add(rows.allocate(percentileCountOf(meter)));
        }
        SnapshotRowsWriter writer = new SnapshotRowsWriter(memory());

        for (int meter = allocated.size() - 1; meter >= 0; meter--) {
            SnapshotRow row = writer.row(allocated.get(meter).index(), percentileCountOf(meter));
            row.write(snapshot(meter, percentileCountOf(meter)));
            row.write(snapshot(meter + 1, percentileCountOf(meter)));
        }

        assertThat(directory.resolve("snapshots-2")).exists();
        for (int meter = 0; meter < allocated.size(); meter++) {
            assertThat(allocated.get(meter).read()).isEqualTo(snapshot(meter + 1, percentileCountOf(meter)));
        }
    }

    @Test
    void a_row_can_fill_a_segment_but_not_exceed_it() {
        SnapshotRows rows = new SnapshotRows(memory());

        SnapshotRow largest = rows.allocate(MOST_PERCENTILES);
        largest.write(snapshot(1, MOST_PERCENTILES));
        largest.write(snapshot(2, MOST_PERCENTILES));

        assertThat(largest.read()).isEqualTo(snapshot(2, MOST_PERCENTILES));
        assertThatThrownBy(() -> rows.allocate(MOST_PERCENTILES + 1))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Too many percentiles for a snapshot: 2045");
        assertThat(rows.allocate(0).index()).isEqualTo(SnapshotSegment.LINE_COUNT);
    }

    @Test
    void a_snapshot_without_a_value_for_each_percentile_is_refused() {
        SnapshotRow row = new SnapshotRows(memory()).allocate(2);

        assertThatThrownBy(() -> row.write(snapshot(1, 1)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("A snapshot of 1 percentiles for a row of 2");

        assertThat(row.count()).isZero();
    }

    @Test
    void a_segment_that_cannot_be_created_is_tried_again_at_the_next_meter() {
        SnapshotRows rows = new SnapshotRows(new MemoryFailingOnce(memory(), "snapshots-0"));

        assertThatThrownBy(() -> rows.allocate(0)).isInstanceOf(UncheckedIOException.class);

        assertThat(rows.allocate(0).index()).isZero();
    }

    @Test
    void a_file_of_another_size_is_refused() {
        FileHeader.write(memory().create("snapshots-0", 2 * NativeMemory.CACHE_LINE), FileKind.SNAPSHOTS);
        SnapshotRowsWriter writer = new SnapshotRowsWriter(memory());

        assertThatThrownBy(() -> writer.row(0, 0))
                .isInstanceOf(UnsupportedFormatException.class)
                .hasMessageContaining("not a snapshot segment");
    }

    private static int percentileCountOf(int meter) {
        return meter % 7;
    }

    private static MeterSnapshot snapshot(int count, int percentileCount) {
        double[] percentileValues = new double[percentileCount];
        for (int percentile = 0; percentile < percentileCount; percentile++) {
            percentileValues[percentile] = count + percentile / 10_000.0;
        }
        return new MeterSnapshot(count, count + 0.25, count + 0.5, percentileValues);
    }

    private MemoryProvider memory() {
        return new MappedFileMemoryProvider(directory);
    }
}
