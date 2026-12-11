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
package org.lolaf.micrometros.consumer.recording;

import java.util.function.Supplier;

import io.micrometer.core.instrument.MeterRegistry;

import org.lolaf.micrometros.consumer.idling.IdleStrategy;
import org.lolaf.micrometros.consumer.session.RecorderProgress;
import org.lolaf.micrometros.consumer.session.Recording;
import org.lolaf.micrometros.consumer.session.SessionTarget;
import org.lolaf.micrometros.consumer.threading.TimeCounter;
import org.lolaf.micrometros.core.catalog.MeterDefinition;
import org.lolaf.micrometros.core.memory.DirectMemoryProvider;
import org.lolaf.micrometros.core.memory.MemoryProvider;
import org.lolaf.micrometros.core.ring.FullRingPolicy;
import org.lolaf.micrometros.core.ring.RingSet;
import org.lolaf.micrometros.core.ring.RingSetReader;

/**
 * The reader thread hands each sample and meter event to the recorder thread that owns the meter, through a
 * dispatch ring per recorder in the consumer's own memory. A full dispatch ring makes the reader wait, so nothing
 * is lost between the two: the producer's full-ring policy applies upstream instead.
 */
public final class DispatchRecording implements Recording {

    private final RecorderProgress progress;
    private final TimeCounter blockedTime;
    private final RecorderThread[] recorderThreads;
    private final RecorderDispatch[] dispatches;

    /**
     * @param dispatchRingCapacity the entries of each dispatch ring, a power of two
     */
    public DispatchRecording(
            int recorderCount,
            int dispatchRingCapacity,
            Supplier<IdleStrategy> idleStrategies,
            MeterRegistry healthRegistry) {
        this.progress = new RecorderProgress(recorderCount);
        this.blockedTime = new TimeCounter(healthRegistry, "micrometros.consumer.reader.blocked",
                "Time the reader thread waited for a recorder thread to make room");
        this.recorderThreads = new RecorderThread[recorderCount];
        this.dispatches = new RecorderDispatch[recorderCount];
        MemoryProvider memory = new DirectMemoryProvider();
        int ringCount = recorderCount + 1;
        RingSet rings = RingSet.create(memory, ringCount, dispatchRingCapacity, FullRingPolicy.DROP_NEWEST);
        RingSetReader readers =
                RingSetReader.open(memory, ringCount, dispatchRingCapacity, FullRingPolicy.DROP_NEWEST);
        for (int recorderIndex = 0; recorderIndex < recorderCount; recorderIndex++) {
            recorderThreads[recorderIndex] = new RecorderThread(recorderIndex, readers.reader(recorderIndex),
                    progress, idleStrategies.get(), healthRegistry);
            dispatches[recorderIndex] = new RecorderDispatch(
                    rings.ring(recorderIndex), recorderThreads[recorderIndex], blockedTime);
        }
    }

    @Override
    public RecorderProgress progress() {
        return progress;
    }

    @Override
    public void start() {
        for (RecorderThread recorderThread : recorderThreads) {
            recorderThread.start();
        }
    }

    @Override
    public boolean isRunning() {
        for (RecorderThread recorderThread : recorderThreads) {
            if (!recorderThread.isRunning()) {
                return false;
            }
        }
        return true;
    }

    @Override
    public void stop() {
        for (RecorderThread recorderThread : recorderThreads) {
            recorderThread.stop();
        }
    }

    @Override
    public void sessionTakenUp(SessionTarget session) {
        for (RecorderDispatch dispatch : dispatches) {
            dispatch.sessionAdded(session);
        }
    }

    @Override
    public void meterAdded(SessionTarget session, int meterIndex, int recorderIndex, MeterDefinition definition) {
        dispatches[recorderIndex].meterAdded(session, meterIndex, definition);
    }

    @Override
    public void sample(SessionTarget session, int meterIndex, int recorderIndex, int sampleTime, long value) {
        dispatches[recorderIndex].sample(session, meterIndex, sampleTime, value);
    }

    @Override
    public void meterRemoved(SessionTarget session, int meterIndex, int recorderIndex) {
        dispatches[recorderIndex].meterRemoved(session, meterIndex);
    }

    @Override
    public void sessionRetired(SessionTarget session) {
        for (RecorderDispatch dispatch : dispatches) {
            dispatch.sessionRetired(session);
        }
    }

    @Override
    public void passEnded(long passTimeMillis) {
        for (RecorderDispatch dispatch : dispatches) {
            dispatch.passEnded(passTimeMillis);
        }
    }

    @Override
    public long blockedNanos() {
        return blockedTime.nanos();
    }
}
