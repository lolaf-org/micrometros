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

import static org.lolaf.micrometros.core.ring.FullRingPolicy.OVERWRITE_OLDEST;
import static org.assertj.core.api.Assertions.assertThat;

import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.lolaf.micrometros.core.memory.DirectMemoryProvider;
import org.lolaf.micrometros.core.memory.MappedFileMemoryProvider;
import org.lolaf.micrometros.core.memory.NativeMemory;

class SharedRingTest {

    private static final int WRITERS = 4;

    private static final int SAMPLES_PER_WRITER = 50_000;

    private static final int CAPACITY = 1 << 18;

    @TempDir
    Path directory;

    @Test
    void several_threads_write_it_without_mixing_a_sample_and_count_what_they_drop() throws Exception {
        SharedRing sharedRing =
                RingSet.create(new MappedFileMemoryProvider(directory), 1, CAPACITY, OVERWRITE_OLDEST).sharedRing();
        RingReader reader =
                RingSetReader.open(new MappedFileMemoryProvider(directory), 1, CAPACITY, OVERWRITE_OLDEST).reader(0);
        CyclicBarrier start = new CyclicBarrier(WRITERS);
        List<Thread> writers = new ArrayList<>();
        for (int writer = 0; writer < WRITERS; writer++) {
            int meterIndex = writer;
            writers.add(new Thread(() -> {
                await(start);
                for (int sequence = 0; sequence < SAMPLES_PER_WRITER; sequence++) {
                    sharedRing.write(meterIndex, sequence, (long) meterIndex << 32 | sequence);
                }
            }));
        }

        writers.forEach(Thread::start);
        for (Thread writer : writers) {
            writer.join();
        }
        SequencesByWriter sequences = new SequencesByWriter();
        int drained = reader.drain(sequences);

        assertThat(drained + reader.droppedSamples()).isEqualTo(WRITERS * SAMPLES_PER_WRITER);
        assertThat(sequences.mixedSamples).isZero();
        assertThat(sequences.outOfOrder).isZero();
        assertThat(reader.lostSamples()).isZero();
    }

    @Test
    void a_thread_that_finds_another_writing_drops_its_sample_rather_than_wait() throws Exception {
        ByteBuffer buffer = new DirectMemoryProvider().create("rings", RingLayout.fileSize(1, CAPACITY));
        CountDownLatch writing = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        SharedRing sharedRing = new SharedRing(new SlowRing(writing, release), buffer);
        Thread slowWriter = new Thread(() -> sharedRing.write(0, 0, 1));
        slowWriter.start();
        writing.await();

        sharedRing.write(1, 0, 2);
        sharedRing.write(1, 1, 3);

        release.countDown();
        slowWriter.join();
        assertThat((long) NativeMemory.LONGS.getOpaque(buffer, RingLayout.DROPPED_SAMPLES_OFFSET)).isEqualTo(2);
    }

    private static void await(CyclicBarrier barrier) {
        try {
            barrier.await();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static final class SlowRing implements Ring {

        private final CountDownLatch writing;

        private final CountDownLatch release;

        private SlowRing(CountDownLatch writing, CountDownLatch release) {
            this.writing = writing;
            this.release = release;
        }

        @Override
        public void write(int meterIndex, int sampleTime, long value) {
            writing.countDown();
            try {
                release.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }

        @Override
        public boolean hasRoom() {
            return true;
        }
    }

    /**
     * A writer's sequences may skip what it dropped, never go back.
     */
    private static final class SequencesByWriter implements SampleHandler {

        private final int[] nextSequences;

        private int mixedSamples;

        private int outOfOrder;

        private SequencesByWriter() {
            this.nextSequences = new int[WRITERS];
        }

        @Override
        public void handle(int meterIndex, int sampleTime, long value) {
            if (value != ((long) meterIndex << 32 | sampleTime)) {
                mixedSamples++;
                return;
            }
            if (sampleTime < nextSequences[meterIndex]) {
                outOfOrder++;
            }
            nextSequences[meterIndex] = sampleTime + 1;
        }
    }
}
