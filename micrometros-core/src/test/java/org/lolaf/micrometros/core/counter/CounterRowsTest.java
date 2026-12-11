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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.lolaf.micrometros.core.memory.MappedFileMemoryProvider;
import org.lolaf.micrometros.core.memory.MemoryFailingOnce;
import org.lolaf.micrometros.core.memory.MemoryProvider;

class CounterRowsTest {

    private static final int RING_COUNT = 3;

    private static final int ROWS_PER_SEGMENT = 8;

    @TempDir
    Path directory;

    @Test
    void no_file_exists_before_the_first_counter() {
        new CounterRows(memory(), RING_COUNT, ROWS_PER_SEGMENT);

        assertThat(directory).isEmptyDirectory();
    }

    @Test
    void rows_are_handed_out_in_order_over_as_many_segments_as_needed() {
        CounterRows rows = new CounterRows(memory(), RING_COUNT, ROWS_PER_SEGMENT);
        List<Integer> indexes = new ArrayList<>();

        for (int counter = 0; counter < 20; counter++) {
            indexes.add(rows.allocate().index());
        }

        assertThat(indexes).hasSize(20).isSorted().startsWith(0).endsWith(19).doesNotHaveDuplicates();
        assertThat(directory.resolve("counters-2")).exists();
        assertThat(directory.resolve("counters-3")).doesNotExist();
    }

    @Test
    void the_consumer_finds_each_counter_by_the_index_of_its_row() {
        CounterRows rows = new CounterRows(memory(), RING_COUNT, ROWS_PER_SEGMENT);
        for (int counter = 0; counter < 20; counter++) {
            CounterRow row = rows.allocate();
            row.add(0, counter);
            row.addAtomically(RING_COUNT - 1, 0.5);
        }

        CounterRowsReader reader = new CounterRowsReader(memory(), RING_COUNT);

        assertThat(reader.row(19).sum()).isEqualTo(19.5);
        assertThat(reader.row(19).index()).isEqualTo(19);
        for (int counter = 0; counter < 20; counter++) {
            assertThat(reader.row(counter).sum()).isEqualTo(counter + 0.5);
        }
    }

    @Test
    void a_segment_that_cannot_be_created_is_tried_again_at_the_next_counter() {
        CounterRows rows = new CounterRows(new MemoryFailingOnce(memory(), "counters-1"), RING_COUNT, ROWS_PER_SEGMENT);
        for (int counter = 0; counter < ROWS_PER_SEGMENT; counter++) {
            rows.allocate();
        }

        assertThatThrownBy(rows::allocate).isInstanceOf(UncheckedIOException.class);

        assertThat(rows.allocate().index()).isEqualTo(ROWS_PER_SEGMENT);
    }

    @Test
    void a_row_no_producer_handed_out_cannot_be_read() {
        new CounterRows(memory(), RING_COUNT, ROWS_PER_SEGMENT).allocate();
        CounterRowsReader reader = new CounterRowsReader(memory(), RING_COUNT);

        assertThatThrownBy(() -> reader.row(ROWS_PER_SEGMENT)).isInstanceOf(UncheckedIOException.class);
    }

    @Test
    void dimensions_no_segment_can_have_are_refused_before_any_counter() {
        assertThatThrownBy(() -> new CounterRows(memory(), RING_COUNT, 12))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new CounterRows(memory(), 0, ROWS_PER_SEGMENT))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private MemoryProvider memory() {
        return new MappedFileMemoryProvider(directory);
    }
}
