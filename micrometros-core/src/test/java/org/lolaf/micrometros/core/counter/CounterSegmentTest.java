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

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.lolaf.micrometros.core.memory.MappedFileMemoryProvider;
import org.lolaf.micrometros.core.memory.UnsupportedFormatException;

class CounterSegmentTest {

    private static final int RING_COUNT = 5;

    private static final int SHARED_RING_INDEX = RING_COUNT - 1;

    private static final int ROW_COUNT = 16;

    private static final int ADDITIONS = 100_000;

    @TempDir
    Path directory;

    @Test
    void a_counter_is_the_sum_of_what_each_ring_added() {
        CounterRow row = createSegment().row(3);

        row.add(0, 1.5);
        row.add(0, 1.5);
        row.add(1, 2);
        row.addAtomically(SHARED_RING_INDEX, 0.25);

        assertThat(row.sum()).isEqualTo(5.25);
    }

    @Test
    void the_consumer_reads_the_counters_through_its_own_mapping() {
        CounterSegment created = createSegment();
        created.row(0).add(2, 7);
        created.row(ROW_COUNT - 1).add(SHARED_RING_INDEX, 9);

        CounterSegment opened = CounterSegment.open(new MappedFileMemoryProvider(directory), 0, RING_COUNT);

        assertThat(opened.rowCount()).isEqualTo(ROW_COUNT);
        assertThat(opened.row(0).sum()).isEqualTo(7);
        assertThat(opened.row(ROW_COUNT - 1).sum()).isEqualTo(9);
    }

    @Test
    void no_two_counters_share_a_cell() {
        CounterSegment segment = createSegment();

        for (int rowIndex = 0; rowIndex < ROW_COUNT; rowIndex++) {
            for (int ringIndex = 0; ringIndex < RING_COUNT; ringIndex++) {
                segment.row(rowIndex).add(ringIndex, rowIndex * 100 + ringIndex);
            }
        }

        for (int rowIndex = 0; rowIndex < ROW_COUNT; rowIndex++) {
            assertThat(segment.row(rowIndex).sum()).isEqualTo(rowIndex * 100 * RING_COUNT + 0 + 1 + 2 + 3 + 4);
        }
    }

    @Test
    void segments_are_separate_files() {
        MappedFileMemoryProvider memory = new MappedFileMemoryProvider(directory);
        CounterSegment.create(memory, 0, RING_COUNT, ROW_COUNT).row(0).add(0, 1);
        CounterSegment.create(memory, 1, RING_COUNT, ROW_COUNT).row(0).add(0, 2);

        assertThat(directory.resolve("counters-0")).exists();
        assertThat(CounterSegment.open(memory, 1, RING_COUNT).row(0).sum()).isEqualTo(2);
    }

    @Test
    void threads_each_adding_through_their_own_ring_lose_nothing() throws Exception {
        CounterRow row = createSegment().row(1);
        List<Thread> owners = new ArrayList<>();
        for (int ring = 0; ring < SHARED_RING_INDEX; ring++) {
            int ringIndex = ring;
            owners.add(new Thread(() -> {
                for (int addition = 0; addition < ADDITIONS; addition++) {
                    row.add(ringIndex, 1);
                }
            }));
        }

        runAll(owners);

        assertThat(row.sum()).isEqualTo((double) SHARED_RING_INDEX * ADDITIONS);
    }

    @Test
    void threads_adding_through_the_shared_ring_lose_nothing() throws Exception {
        CounterRow row = createSegment().row(1);
        List<Thread> writers = new ArrayList<>();
        for (int writer = 0; writer < 4; writer++) {
            writers.add(new Thread(() -> {
                for (int addition = 0; addition < ADDITIONS; addition++) {
                    row.addAtomically(SHARED_RING_INDEX, 1);
                }
            }));
        }

        runAll(writers);

        assertThat(row.sum()).isEqualTo(4.0 * ADDITIONS);
    }

    @Test
    void a_row_outside_the_segment_is_refused() {
        CounterSegment segment = createSegment();

        assertThatThrownBy(() -> segment.row(ROW_COUNT)).isInstanceOf(IndexOutOfBoundsException.class);
        assertThatThrownBy(() -> segment.row(-1)).isInstanceOf(IndexOutOfBoundsException.class);
    }

    @Test
    void rows_that_do_not_fill_whole_cache_lines_are_refused() {
        MappedFileMemoryProvider memory = new MappedFileMemoryProvider(directory);

        assertThatThrownBy(() -> CounterSegment.create(memory, 0, RING_COUNT, 12))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> CounterSegment.create(memory, 0, RING_COUNT, 0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(directory).isEmptyDirectory();
    }

    @Test
    void a_segment_without_a_ring_is_refused() {
        MappedFileMemoryProvider memory = new MappedFileMemoryProvider(directory);
        createSegment();

        assertThatThrownBy(() -> CounterSegment.create(memory, 1, 0, ROW_COUNT))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> CounterSegment.open(memory, 0, 0)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void a_segment_too_large_for_one_buffer_is_refused() {
        MappedFileMemoryProvider memory = new MappedFileMemoryProvider(directory);

        assertThatThrownBy(() -> CounterSegment.create(memory, 0, 1_000, 1 << 20))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("more than one buffer holds");
    }

    @Test
    void a_segment_made_for_another_number_of_rings_is_refused() {
        createSegment();
        MappedFileMemoryProvider memory = new MappedFileMemoryProvider(directory);

        assertThatThrownBy(() -> CounterSegment.open(memory, 0, RING_COUNT + 1))
                .isInstanceOf(UnsupportedFormatException.class);
        assertThatThrownBy(() -> CounterSegment.open(memory, 0, 1_000))
                .isInstanceOf(UnsupportedFormatException.class);
    }

    private CounterSegment createSegment() {
        return CounterSegment.create(new MappedFileMemoryProvider(directory), 0, RING_COUNT, ROW_COUNT);
    }

    private static void runAll(List<Thread> threads) throws InterruptedException {
        threads.forEach(Thread::start);
        for (Thread thread : threads) {
            thread.join();
        }
    }
}
