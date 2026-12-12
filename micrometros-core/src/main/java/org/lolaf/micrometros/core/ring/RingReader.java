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

import static org.lolaf.micrometros.core.memory.NativeMemory.LONGS;
import static org.lolaf.micrometros.core.ring.RingLayout.DROPPED_SAMPLES_OFFSET;
import static org.lolaf.micrometros.core.ring.RingLayout.READ_POSITION_OFFSET;
import static org.lolaf.micrometros.core.ring.RingLayout.WRITE_POSITION_OFFSET;

import java.lang.invoke.VarHandle;
import java.nio.ByteBuffer;
import java.nio.LongBuffer;
import java.util.concurrent.atomic.AtomicLong;

/**
 * The reading side of a ring, for one thread. It starts at the read position the ring holds, so a restarted
 * consumer goes on where the last one stopped.
 *
 * <p>Under the overwrite policy the writer does not wait for it. Samples are therefore copied first and trusted
 * only if the write position, read again afterwards, shows that the writer had not come round to them: such a
 * ring gives one sample less than its capacity. Under the drop policy that check never fires.
 */
public final class RingReader {

    private static final int LONGS_PER_SAMPLE = 2;
    private static final int MAX_SAMPLES_PER_COPY = 256;

    private final ByteBuffer buffer;
    private final LongBuffer slots;
    private final int capacity;
    private final int readableSamples;
    private final int slotMask;
    private final long[] copiedSamples;
    private final AtomicLong lostSamples;
    private long readPosition;

    RingReader(ByteBuffer buffer, int capacity, FullRingPolicy policy) {
        this.buffer = buffer;
        this.slots = RingLayout.slots(buffer);
        this.capacity = capacity;
        this.readableSamples = policy == FullRingPolicy.DROP_NEWEST ? capacity : capacity - 1;
        this.slotMask = capacity - 1;
        this.copiedSamples = new long[LONGS_PER_SAMPLE * Math.min(capacity, MAX_SAMPLES_PER_COPY)];
        this.lostSamples = new AtomicLong();
        this.readPosition = (long) LONGS.getAcquire(buffer, READ_POSITION_OFFSET);
    }

    /**
     * Hands over the samples written before the call, oldest first, and stops there: a writer that never pauses
     * cannot keep the reader on one ring. If the handler throws, the next call starts with the sample it failed on.
     *
     * @return the number of samples handed over
     */
    public int drain(SampleHandler handler) {
        long drainEnd = writePosition();
        long position = skipLost(readPosition, drainEnd);
        int drained = 0;
        while (position < drainEnd) {
            int copied = (int) Math.min(drainEnd - position, copiedSamples.length / LONGS_PER_SAMPLE);
            copy(position, copied);
            // The samples must be loaded before the write position that tells which of them were overwritten.
            VarHandle.loadLoadFence();
            long oldestIntact = skipLost(position, writePosition());
            int overwritten = (int) Math.min(oldestIntact - position, copied);
            handOver(position, overwritten, copied, handler);
            drained += copied - overwritten;
            position = Math.max(position + copied, oldestIntact);
            moveTo(position);
        }
        return drained;
    }

    /**
     * @return the samples written to the ring since the session started
     */
    public long writePosition() {
        return (long) LONGS.getAcquire(buffer, WRITE_POSITION_OFFSET);
    }

    /**
     * @return the samples read or lost since the session started
     */
    long readPosition() {
        return readPosition;
    }

    /**
     * @return the samples overwritten before this reader read them; readable from any thread
     */
    public long lostSamples() {
        return lostSamples.get();
    }

    /**
     * @return the samples the writers dropped because the ring was full, or the shared ring busy; readable from
     *         any thread
     */
    public long droppedSamples() {
        return (long) LONGS.getOpaque(buffer, DROPPED_SAMPLES_OFFSET);
    }

    private long skipLost(long position, long writePosition) {
        long oldestIntact = writePosition - readableSamples;
        if (oldestIntact <= position) {
            return position;
        }
        lostSamples.addAndGet(oldestIntact - position);
        return oldestIntact;
    }

    private void copy(long position, int samples) {
        int slot = (int) position & slotMask;
        int beforeRingEnd = Math.min(samples, capacity - slot);
        slots.position(slot * LONGS_PER_SAMPLE).get(copiedSamples, 0, beforeRingEnd * LONGS_PER_SAMPLE);
        slots.position(0).get(
                copiedSamples, beforeRingEnd * LONGS_PER_SAMPLE, (samples - beforeRingEnd) * LONGS_PER_SAMPLE);
    }

    private void handOver(long position, int from, int to, SampleHandler handler) {
        int sample = from;
        try {
            for (; sample < to; sample++) {
                long meterIndexAndTime = copiedSamples[sample * LONGS_PER_SAMPLE];
                handler.handle(
                        RingLayout.meterIndex(meterIndexAndTime),
                        RingLayout.sampleTime(meterIndexAndTime),
                        copiedSamples[sample * LONGS_PER_SAMPLE + 1]);
            }
        } finally {
            moveTo(position + sample);
        }
    }

    private void moveTo(long position) {
        readPosition = position;
        LONGS.setRelease(buffer, READ_POSITION_OFFSET, position);
    }
}
