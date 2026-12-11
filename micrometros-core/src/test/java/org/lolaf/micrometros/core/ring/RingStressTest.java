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

import java.nio.file.Path;
import java.util.concurrent.locks.LockSupport;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.lolaf.micrometros.core.memory.MappedFileMemoryProvider;

class RingStressTest {

    private static final int CAPACITY = 256;

    private static final long SAMPLES = 20_000_000;

    @TempDir
    Path directory;

    /**
     * The writer never stops and the reader pauses between two drains, so the reader is lapped again and again
     * while it copies: every sample it hands over must still be whole, and what it did not hand over is lost.
     */
    @Test
    void a_reader_outrun_by_the_writer_hands_over_whole_samples_only_and_counts_the_rest() throws Exception {
        Ring ring = RingSet.create(new MappedFileMemoryProvider(directory), 2, CAPACITY, OVERWRITE_OLDEST).ring(0);
        RingReader reader =
                RingSetReader.open(new MappedFileMemoryProvider(directory), 2, CAPACITY, OVERWRITE_OLDEST).reader(0);
        Thread writer = new Thread(() -> {
            for (long position = 0; position < SAMPLES; position++) {
                ring.write((int) position, ~(int) position, position);
            }
        });
        WholeSamples samples = new WholeSamples();

        writer.start();
        while (writer.isAlive()) {
            reader.drain(samples);
            LockSupport.parkNanos(1_000);
        }
        writer.join();
        reader.drain(samples);

        assertThat(samples.torn).as("samples mixing two writes").isZero();
        assertThat(samples.outOfOrder).as("samples handed over out of order or twice").isZero();
        assertThat(reader.lostSamples()).as("the writer outran the reader").isPositive();
        assertThat(samples.handedOver).isGreaterThanOrEqualTo(CAPACITY - 1);
        assertThat(samples.handedOver + reader.lostSamples()).isEqualTo(SAMPLES);
        assertThat(samples.lastPosition).isEqualTo(SAMPLES - 1);
        assertThat(reader.readPosition()).isEqualTo(SAMPLES);
    }

    private static final class WholeSamples implements SampleHandler {

        private long handedOver;

        private long torn;

        private long outOfOrder;

        private long lastPosition;

        private WholeSamples() {
            this.handedOver = 0;
            this.torn = 0;
            this.outOfOrder = 0;
            this.lastPosition = -1;
        }

        @Override
        public void handle(int meterIndex, int sampleTime, long value) {
            handedOver++;
            if (meterIndex != (int) value || sampleTime != ~(int) value) {
                torn++;
            }
            if (value <= lastPosition) {
                outOfOrder++;
            }
            lastPosition = value;
        }
    }
}
