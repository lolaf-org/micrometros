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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.UncheckedIOException;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.lolaf.micrometros.core.memory.FileHeader;
import org.lolaf.micrometros.core.memory.FileKind;
import org.lolaf.micrometros.core.memory.MappedFileMemoryProvider;
import org.lolaf.micrometros.core.memory.MemoryFailingOnce;
import org.lolaf.micrometros.core.memory.MemoryProvider;
import org.lolaf.micrometros.core.memory.UnsupportedFormatException;

class PolledRowsTest {

    @TempDir
    Path directory;

    @Test
    void no_file_exists_before_the_first_polled_meter() {
        PolledRows rows = new PolledRows(memory());
        assertThat(directory).isEmptyDirectory();

        rows.allocate();

        assertThat(directory.resolve("polled-0")).exists();
    }

    @Test
    void a_row_starts_at_zero_and_holds_the_last_values_set() {
        PolledRow row = new PolledRows(memory()).allocate();
        assertThat(row.get(PolledRow.VALUE)).isZero();

        row.set(PolledRow.VALUE, 12.5);
        row.set(PolledRow.VALUE, -3.25);

        assertThat(row.get(PolledRow.VALUE)).isEqualTo(-3.25);
    }

    @Test
    void a_value_that_is_not_a_number_reaches_the_consumer() {
        new PolledRows(memory()).allocate().set(PolledRow.VALUE, Double.NaN);

        assertThat(new PolledRowsReader(memory()).row(0).get(PolledRow.VALUE)).isNaN();
    }

    @Test
    void the_consumer_finds_each_meter_by_the_index_of_its_row_whatever_its_segment() {
        PolledRows rows = new PolledRows(memory());
        int meterCount = 2 * PolledSegment.ROW_COUNT + 1;
        for (int meter = 0; meter < meterCount; meter++) {
            PolledRow row = rows.allocate();
            assertThat(row.index()).isEqualTo(meter);
            row.set(PolledRow.COUNT, meter);
            row.set(PolledRow.TOTAL_NANOS, meter + 0.25);
            row.set(PolledRow.MAX_NANOS, meter + 0.5);
        }

        PolledRowsReader reader = new PolledRowsReader(memory());

        assertThat(directory.resolve("polled-2")).exists();
        for (int meter = meterCount - 1; meter >= 0; meter--) {
            PolledRow row = reader.row(meter);
            assertThat(row.index()).isEqualTo(meter);
            assertThat(row.get(PolledRow.COUNT)).isEqualTo(meter);
            assertThat(row.get(PolledRow.TOTAL_NANOS)).isEqualTo(meter + 0.25);
            assertThat(row.get(PolledRow.MAX_NANOS)).isEqualTo(meter + 0.5);
        }
    }

    @Test
    void the_consumer_sees_the_values_set_after_it_found_the_row() {
        PolledRow row = new PolledRows(memory()).allocate();
        PolledRow read = new PolledRowsReader(memory()).row(0);

        row.set(PolledRow.VALUE, 7);

        assertThat(read.get(PolledRow.VALUE)).isEqualTo(7);
    }

    @Test
    void a_segment_that_cannot_be_created_is_tried_again_at_the_next_meter() {
        PolledRows rows = new PolledRows(new MemoryFailingOnce(memory(), "polled-0"));

        assertThatThrownBy(rows::allocate).isInstanceOf(UncheckedIOException.class);

        assertThat(rows.allocate().index()).isZero();
    }

    @Test
    void a_row_no_producer_handed_out_cannot_be_read() {
        new PolledRows(memory()).allocate();
        PolledRowsReader reader = new PolledRowsReader(memory());

        assertThatThrownBy(() -> reader.row(PolledSegment.ROW_COUNT)).isInstanceOf(UncheckedIOException.class);
    }

    @Test
    void a_file_of_another_size_is_refused() {
        FileHeader.write(memory().create("polled-0", 2 * FileHeader.SIZE), FileKind.POLLED);
        PolledRowsReader reader = new PolledRowsReader(memory());

        assertThatThrownBy(() -> reader.row(0))
                .isInstanceOf(UnsupportedFormatException.class)
                .hasMessageContaining("not a polled segment");
    }

    private MemoryProvider memory() {
        return new MappedFileMemoryProvider(directory);
    }
}
