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
package org.lolaf.micrometros.registry.ring;

import static org.lolaf.micrometros.core.ring.FullRingPolicy.OVERWRITE_OLDEST;
import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.stream.Collectors;

import com.github.valfirst.slf4jtest.LoggingEvent;
import com.github.valfirst.slf4jtest.TestLoggerFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.lolaf.micrometros.core.counter.CounterRow;
import org.lolaf.micrometros.core.counter.CounterRows;
import org.lolaf.micrometros.core.memory.MappedFileMemoryProvider;
import org.lolaf.micrometros.core.ring.RingSet;
import org.lolaf.micrometros.core.ring.RingSetReader;
import org.slf4j.event.Level;

class RingAssignmentsTest {

    private static final int CAPACITY = 64;

    @TempDir
    Path directory;

    @BeforeEach
    @AfterEach
    void clearLogs() {
        TestLoggerFactory.clearAll();
    }

    @Test
    void a_thread_keeps_the_ring_it_was_given() {
        RingAssignments assignments = assignments(4);

        assertThat(assignments.ofCurrentThread()).isSameAs(assignments.ofCurrentThread());
    }

    @Test
    void threads_running_at_once_each_get_a_ring_of_their_own() throws Exception {
        RingAssignments assignments = assignments(4);
        CountDownLatch allRecorded = new CountDownLatch(3);
        CountDownLatch release = new CountDownLatch(1);
        List<Thread> threads = new ArrayList<>();
        for (int thread = 0; thread < 3; thread++) {
            threads.add(new Thread(() -> {
                assignments.ofCurrentThread().write(1, 1, 1);
                allRecorded.countDown();
                awaitQuietly(release);
            }));
        }

        threads.forEach(Thread::start);
        allRecorded.await();

        assertThat(samplesByRing(4)).containsExactly(1L, 1L, 1L, 0L);
        assertThat(warnings()).isEmpty();
        release.countDown();
    }

    @Test
    void the_ring_of_a_thread_that_ended_goes_to_the_next_thread_asking() throws Exception {
        RingAssignments assignments = assignments(2);

        runToItsEnd(() -> assignments.ofCurrentThread().write(1, 1, 1));
        runToItsEnd(() -> assignments.ofCurrentThread().write(1, 1, 2));
        assignments.ofCurrentThread().write(1, 1, 3);

        assertThat(samplesByRing(2)).as("the only ring of its own, then the shared one").containsExactly(3L, 0L);
        assertThat(warnings()).isEmpty();
    }

    @Test
    void threads_beyond_the_rings_record_through_the_shared_one_and_the_user_is_warned_once() throws Exception {
        RingAssignments assignments = assignments(3);
        CountDownLatch owning = new CountDownLatch(2);
        CountDownLatch release = new CountDownLatch(1);
        for (int owner = 0; owner < 2; owner++) {
            new Thread(() -> {
                assignments.ofCurrentThread().write(1, 1, 1);
                owning.countDown();
                awaitQuietly(release);
            }).start();
        }
        owning.await();

        assignments.ofCurrentThread().write(1, 1, 1);
        runToItsEnd(() -> assignments.ofCurrentThread().write(1, 1, 1));
        runToItsEnd(() -> assignments.ofCurrentThread().write(1, 1, 1));

        assertThat(samplesByRing(3)).containsExactly(1L, 1L, 3L);
        assertThat(warnings()).hasSize(1);
        assertThat(warnings().get(0).getFormattedMessage())
                .contains("The 2 rings")
                .contains(Thread.currentThread().getName())
                .contains("Raise the number of rings");
        release.countDown();
    }

    @Test
    void a_thread_adds_to_a_counter_through_its_ring_whether_its_own_or_shared() throws Exception {
        MappedFileMemoryProvider memory = new MappedFileMemoryProvider(directory);
        RingAssignments assignments = new RingAssignments(RingSet.create(memory, 2, CAPACITY, OVERWRITE_OLDEST));
        CounterRow row = new CounterRows(memory, 2, 8).allocate();

        assignments.ofCurrentThread().add(row, 1.5);
        runToItsEnd(() -> assignments.ofCurrentThread().add(row, 2));

        assertThat(row.sum()).isEqualTo(3.5);
    }

    private RingAssignments assignments(int ringCount) {
        return new RingAssignments(RingSet.create(
                new MappedFileMemoryProvider(directory), ringCount, CAPACITY, OVERWRITE_OLDEST));
    }

    private List<Long> samplesByRing(int ringCount) {
        RingSetReader rings =
                RingSetReader.open(new MappedFileMemoryProvider(directory), ringCount, CAPACITY, OVERWRITE_OLDEST);
        List<Long> samples = new ArrayList<>();
        for (int ringIndex = 0; ringIndex < ringCount; ringIndex++) {
            samples.add(rings.reader(ringIndex).writePosition());
        }
        return samples;
    }

    private static void runToItsEnd(Runnable task) throws InterruptedException {
        Thread thread = new Thread(task);
        thread.start();
        thread.join();
    }

    private static void awaitQuietly(CountDownLatch latch) {
        try {
            latch.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static List<LoggingEvent> warnings() {
        return TestLoggerFactory.getAllLoggingEvents().stream()
                .filter(event -> event.getLevel() == Level.WARN)
                .collect(Collectors.toList());
    }
}
