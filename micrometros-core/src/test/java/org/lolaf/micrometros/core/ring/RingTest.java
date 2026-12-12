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
package org.lolaf.micrometros.core.ring;

import static org.lolaf.micrometros.core.ring.FullRingPolicy.DROP_NEWEST;
import static org.lolaf.micrometros.core.ring.FullRingPolicy.OVERWRITE_OLDEST;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.lolaf.micrometros.core.memory.DirectMemoryProvider;
import org.lolaf.micrometros.core.memory.MappedFileMemoryProvider;
import org.lolaf.micrometros.core.memory.UnsupportedFormatException;

/**
 * Every test writes through one mapping of the file and reads through another, as a producer and a consumer do.
 */
class RingTest {

    private static final int RING_COUNT = 3;

    private static final int CAPACITY = 8;

    @TempDir
    Path directory;

    @Test
    void samples_are_drained_in_the_order_written_with_their_three_values() {
        Ring ring = createRings(CAPACITY).ring(0);
        RingReader reader = openRings(CAPACITY).reader(0);
        CollectedSamples samples = new CollectedSamples();

        ring.write(7, 1_000, 123_456_789L);
        ring.write(Integer.MIN_VALUE, -1, Long.MIN_VALUE);
        ring.write(-1, Integer.MIN_VALUE, -1L);

        assertThat(reader.drain(samples)).isEqualTo(3);
        assertThat(samples.meterIndexes()).containsExactly(7, Integer.MIN_VALUE, -1);
        assertThat(samples.sampleTimes()).containsExactly(1_000, -1, Integer.MIN_VALUE);
        assertThat(samples.values()).containsExactly(123_456_789L, Long.MIN_VALUE, -1L);
        assertThat(reader.lostSamples()).isZero();
    }

    @Test
    void a_ring_never_written_drains_nothing() {
        createRings(CAPACITY);
        RingReader reader = openRings(CAPACITY).reader(0);
        CollectedSamples samples = new CollectedSamples();

        assertThat(reader.drain(samples)).isZero();
        assertThat(samples.values()).isEmpty();
        assertThat(reader.readPosition()).isZero();
    }

    @Test
    void a_sample_is_drained_once() {
        Ring ring = createRings(CAPACITY).ring(0);
        RingReader reader = openRings(CAPACITY).reader(0);
        ring.write(1, 1, 1);
        reader.drain(new CollectedSamples());

        assertThat(reader.drain(new CollectedSamples())).isZero();
    }

    @Test
    void a_drain_the_handler_fails_goes_on_with_the_sample_it_failed_on() {
        Ring ring = createRings(CAPACITY).ring(0);
        RingReader reader = openRings(CAPACITY).reader(0);
        CollectedSamples samples = new CollectedSamples();
        for (long value = 1; value <= 4; value++) {
            ring.write(1, 1, value);
        }

        assertThatThrownBy(() -> reader.drain((meterIndex, sampleTime, value) -> {
            if (value == 3) {
                throw new IllegalStateException("Not now");
            }
            samples.handle(meterIndex, sampleTime, value);
        })).isInstanceOf(IllegalStateException.class);
        assertThat(reader.drain(samples)).isEqualTo(2);

        assertThat(samples.values()).containsExactly(1L, 2L, 3L, 4L);
        assertThat(reader.lostSamples()).isZero();
    }

    @Test
    void a_ring_goes_round_as_long_as_the_reader_keeps_up() {
        Ring ring = createRings(CAPACITY).ring(0);
        RingReader reader = openRings(CAPACITY).reader(0);
        CollectedSamples samples = new CollectedSamples();

        for (long value = 0; value < 500; value++) {
            ring.write(1, 1, value);
            if (value % 5 == 4) {
                reader.drain(samples);
            }
        }

        assertThat(samples.values()).hasSize(500).isSorted().doesNotHaveDuplicates();
        assertThat(reader.lostSamples()).isZero();
        assertThat(reader.writePosition()).isEqualTo(500);
        assertThat(reader.readPosition()).isEqualTo(500);
    }

    @Test
    void a_drain_takes_more_samples_than_one_copy_holds() {
        int capacity = 1024;
        Ring ring = createRings(capacity).ring(0);
        RingReader reader = openRings(capacity).reader(0);
        CollectedSamples samples = new CollectedSamples();
        for (long value = 0; value < 300; value++) {
            ring.write(1, 1, value);
        }
        reader.drain(new CollectedSamples());

        for (long value = 300; value < 1_300; value++) {
            ring.write(1, 1, value);
        }

        assertThat(reader.drain(samples)).isEqualTo(1_000);
        assertThat(samples.values()).hasSize(1_000).isSorted().startsWith(300L).endsWith(1_299L);
        assertThat(reader.lostSamples()).isZero();
    }

    @Test
    void a_full_ring_gives_one_sample_less_than_its_capacity() {
        Ring ring = createRings(CAPACITY).ring(0);
        RingReader reader = openRings(CAPACITY).reader(0);
        CollectedSamples samples = new CollectedSamples();

        for (long value = 0; value < CAPACITY; value++) {
            ring.write(1, 1, value);
        }

        assertThat(reader.drain(samples)).isEqualTo(CAPACITY - 1);
        assertThat(samples.values()).containsExactly(1L, 2L, 3L, 4L, 5L, 6L, 7L);
        assertThat(reader.lostSamples()).isEqualTo(1);
    }

    @Test
    void a_lapped_reader_gets_the_newest_samples_and_counts_the_others_as_lost() {
        Ring ring = createRings(CAPACITY).ring(0);
        RingReader reader = openRings(CAPACITY).reader(0);
        CollectedSamples samples = new CollectedSamples();
        ring.write(1, 1, -1);
        reader.drain(new CollectedSamples());

        for (long value = 0; value < 30; value++) {
            ring.write(1, 1, value);
        }

        assertThat(reader.drain(samples)).isEqualTo(7);
        assertThat(samples.values()).containsExactly(23L, 24L, 25L, 26L, 27L, 28L, 29L);
        assertThat(reader.lostSamples()).isEqualTo(23);
        assertThat(reader.readPosition()).isEqualTo(31);
    }

    @Test
    void a_new_reader_goes_on_where_the_last_one_stopped() {
        Ring ring = createRings(CAPACITY).ring(0);
        for (long value = 0; value < 5; value++) {
            ring.write(1, 1, value);
        }
        openRings(CAPACITY).reader(0).drain(new CollectedSamples());
        ring.write(1, 1, 5);
        ring.write(1, 1, 6);

        RingReader restarted = openRings(CAPACITY).reader(0);
        CollectedSamples samples = new CollectedSamples();

        assertThat(restarted.readPosition()).isEqualTo(5);
        assertThat(restarted.drain(samples)).isEqualTo(2);
        assertThat(samples.values()).containsExactly(5L, 6L);
    }

    @Test
    void each_ring_keeps_its_own_samples() {
        RingSet rings = createRings(CAPACITY);
        RingSetReader readers = openRings(CAPACITY);

        rings.ring(0).write(10, 1, 100);
        rings.ring(1).write(11, 1, 101);
        rings.ring(1).write(11, 1, 102);
        rings.sharedRing().write(12, 1, 103);

        assertThat(rings.sharedRingIndex()).isEqualTo(2);
        assertThat(readers.ringCount()).isEqualTo(RING_COUNT);
        assertThat(drained(readers.reader(0))).containsExactly(100L);
        assertThat(drained(readers.reader(1))).containsExactly(101L, 102L);
        assertThat(drained(readers.reader(2))).containsExactly(103L);
    }

    @Test
    void a_set_can_hold_the_shared_ring_alone() {
        RingSet rings = RingSet.create(new MappedFileMemoryProvider(directory), 1, CAPACITY, OVERWRITE_OLDEST);
        RingSetReader readers =
                RingSetReader.open(new MappedFileMemoryProvider(directory), 1, CAPACITY, OVERWRITE_OLDEST);

        rings.sharedRing().write(1, 1, 42);

        assertThat(rings.sharedRingIndex()).isZero();
        assertThat(drained(readers.reader(0))).containsExactly(42L);
    }

    @Test
    void a_capacity_that_is_not_a_power_of_two_of_four_or_more_is_refused() {
        MappedFileMemoryProvider memory = new MappedFileMemoryProvider(directory);

        assertThatThrownBy(() -> RingSet.create(memory, RING_COUNT, 2, OVERWRITE_OLDEST))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> RingSet.create(memory, RING_COUNT, 12, OVERWRITE_OLDEST))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> RingSet.create(memory, RING_COUNT, -8, OVERWRITE_OLDEST))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(directory).isEmptyDirectory();
    }

    @Test
    void a_set_without_a_ring_is_refused() {
        MappedFileMemoryProvider memory = new MappedFileMemoryProvider(directory);

        assertThatThrownBy(() -> RingSet.create(memory, 0, CAPACITY, OVERWRITE_OLDEST))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rings_too_large_for_one_buffer_are_refused() {
        MappedFileMemoryProvider memory = new MappedFileMemoryProvider(directory);

        assertThatThrownBy(() -> RingSet.create(memory, 1_000, 1 << 20, OVERWRITE_OLDEST))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("more than one buffer holds");
        assertThat(directory).isEmptyDirectory();
    }

    @Test
    void rings_of_other_dimensions_than_announced_are_refused() {
        createRings(CAPACITY);
        MappedFileMemoryProvider memory = new MappedFileMemoryProvider(directory);

        assertThatThrownBy(() -> RingSetReader.open(memory, RING_COUNT, 2 * CAPACITY, OVERWRITE_OLDEST))
                .isInstanceOf(UnsupportedFormatException.class);
        assertThatThrownBy(() -> RingSetReader.open(memory, RING_COUNT + 1, CAPACITY, OVERWRITE_OLDEST))
                .isInstanceOf(UnsupportedFormatException.class);
    }

    @Test
    void under_the_drop_policy_a_full_ring_keeps_its_oldest_samples_and_counts_the_newest_as_dropped() {
        Ring ring = RingSet.create(memory(), RING_COUNT, CAPACITY, DROP_NEWEST).ring(0);
        RingReader reader = RingSetReader.open(memory(), RING_COUNT, CAPACITY, DROP_NEWEST).reader(0);

        for (long value = 0; value < CAPACITY + 2; value++) {
            ring.write(1, 1, value);
        }

        assertThat(drained(reader)).containsExactly(0L, 1L, 2L, 3L, 4L, 5L, 6L, 7L);
        assertThat(reader.droppedSamples()).isEqualTo(2);
        assertThat(reader.lostSamples()).isZero();
    }

    @Test
    void under_the_drop_policy_the_writer_takes_samples_again_once_the_reader_made_room() {
        Ring ring = RingSet.create(memory(), RING_COUNT, CAPACITY, DROP_NEWEST).ring(0);
        RingReader reader = RingSetReader.open(memory(), RING_COUNT, CAPACITY, DROP_NEWEST).reader(0);
        for (long value = 0; value < CAPACITY + 1; value++) {
            ring.write(1, 1, value);
        }
        drained(reader);

        ring.write(1, 1, 100);
        ring.write(1, 1, 101);

        assertThat(drained(reader)).containsExactly(100L, 101L);
        assertThat(reader.droppedSamples()).isEqualTo(1);
    }

    @Test
    void under_the_drop_policy_the_shared_ring_drops_too() {
        SharedRing ring = RingSet.create(memory(), 1, CAPACITY, DROP_NEWEST).sharedRing();
        RingReader reader = RingSetReader.open(memory(), 1, CAPACITY, DROP_NEWEST).reader(0);

        for (long value = 0; value < CAPACITY + 3; value++) {
            ring.write(1, 1, value);
        }

        assertThat(drained(reader)).hasSize(CAPACITY);
        assertThat(reader.droppedSamples()).isEqualTo(3);
    }

    @Test
    void the_rings_of_plain_memory_work_as_the_mapped_ones() {
        DirectMemoryProvider memory = new DirectMemoryProvider();
        Ring ring = RingSet.create(memory, RING_COUNT, CAPACITY, DROP_NEWEST).ring(1);
        RingReader reader = RingSetReader.open(memory, RING_COUNT, CAPACITY, DROP_NEWEST).reader(1);

        ring.write(3, 4, 5);

        assertThat(drained(reader)).containsExactly(5L);
    }

    private MappedFileMemoryProvider memory() {
        return new MappedFileMemoryProvider(directory);
    }

    private RingSet createRings(int capacity) {
        return RingSet.create(new MappedFileMemoryProvider(directory), RING_COUNT, capacity, OVERWRITE_OLDEST);
    }

    private RingSetReader openRings(int capacity) {
        return RingSetReader.open(new MappedFileMemoryProvider(directory), RING_COUNT, capacity, OVERWRITE_OLDEST);
    }

    private static List<Long> drained(RingReader reader) {
        CollectedSamples samples = new CollectedSamples();
        reader.drain(samples);
        return samples.values();
    }
}
