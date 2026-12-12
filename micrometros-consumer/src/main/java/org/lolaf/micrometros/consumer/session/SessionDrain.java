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
package org.lolaf.micrometros.consumer.session;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import org.lolaf.micrometros.core.catalog.CatalogHandler;
import org.lolaf.micrometros.core.catalog.CatalogReader;
import org.lolaf.micrometros.core.catalog.MeterDefinition;
import org.lolaf.micrometros.core.ring.RingSetReader;
import org.lolaf.micrometros.core.ring.SampleHandler;

/**
 * Reads a session's catalog and rings, and routes each meter to the recording thread that owns it.
 */
final class SessionDrain implements CatalogHandler, SampleHandler {

    private static final int INITIAL_METERS = 64;
    private static final int NOT_ADDED = -1;
    private static final int REMOVED = -2;

    private final CatalogReader catalog;
    private final RingSetReader rings;
    private final SessionTarget target;
    private final Recording recording;
    private final long startTimeMillis;
    private final long maxSampleAgeMillis;
    private final AtomicLong expiredSamples;
    private final List<Integer> removedMeterIndexes;
    private final BitSet polledMeterIndexes;
    private int[] recorderIndexes;
    private long passTime;

    SessionDrain(
            CatalogReader catalog,
            RingSetReader rings,
            SessionTarget target,
            Recording recording,
            long startTimeMillis,
            long maxSampleAgeMillis) {
        this.catalog = catalog;
        this.rings = rings;
        this.target = target;
        this.recording = recording;
        this.startTimeMillis = startTimeMillis;
        this.maxSampleAgeMillis = maxSampleAgeMillis;
        this.expiredSamples = new AtomicLong();
        this.removedMeterIndexes = new ArrayList<>();
        this.polledMeterIndexes = new BitSet();
        this.recorderIndexes = new int[INITIAL_METERS];
        Arrays.fill(recorderIndexes, NOT_ADDED);
        this.passTime = 0;
    }

    /**
     * Replays the new catalog events before the rings and removes the meters that record last, so that the samples
     * recorded before a removal still count.
     *
     * @param nowMillis the consumer's time, since the epoch
     * @return the catalog events and samples read
     */
    int pass(long nowMillis) {
        passTime = nowMillis - startTimeMillis;
        int read = catalog.read(this) + rings.drain(this);
        removeMeters();
        return read;
    }

    @Override
    public void meterAdded(int meterIndex, MeterDefinition definition) {
        if (meterIndex >= recorderIndexes.length) {
            int previousLength = recorderIndexes.length;
            recorderIndexes = Arrays.copyOf(recorderIndexes, Math.max(meterIndex + 1, 2 * previousLength));
            Arrays.fill(recorderIndexes, previousLength, recorderIndexes.length, NOT_ADDED);
        }
        int recorderIndex = target.recorderIndexOf(definition);
        recorderIndexes[meterIndex] = recorderIndex;
        polledMeterIndexes.set(meterIndex, definition.type().polled());
        recording.meterAdded(target, meterIndex, recorderIndex, definition);
    }

    /**
     * A polled meter has no samples to wait for, and is removed before the one that may come next under its name: that
     * one would otherwise get its Micrometer meter, which reads the cells of the removed one.
     */
    @Override
    public void meterRemoved(int meterIndex) {
        if (polledMeterIndexes.get(meterIndex)) {
            removeMeter(meterIndex);
        } else {
            removedMeterIndexes.add(meterIndex);
        }
    }

    /**
     * A sample too old for its window is discarded rather than recorded in the current one. A sample of a meter not
     * added yet was written after this pass read the catalog, so the catalog holds its meter by now.
     */
    @Override
    public void handle(int meterIndex, int sampleTime, long value) {
        if (passTime - SampleTime.sinceStart(sampleTime, passTime) > maxSampleAgeMillis) {
            expiredSamples.incrementAndGet();
            return;
        }
        int recorderIndex = recorderIndex(meterIndex);
        if (recorderIndex == NOT_ADDED) {
            catalog.read(this);
            recorderIndex = recorderIndex(meterIndex);
        }
        if (recorderIndex >= 0) {
            recording.sample(target, meterIndex, recorderIndex, sampleTime, value);
        }
    }

    long lostSamples() {
        return rings.lostSamples();
    }

    long droppedSamples() {
        return rings.droppedSamples();
    }

    long expiredSamples() {
        return expiredSamples.get();
    }

    private void removeMeters() {
        removedMeterIndexes.forEach(this::removeMeter);
        removedMeterIndexes.clear();
    }

    private void removeMeter(int meterIndex) {
        int recorderIndex = recorderIndex(meterIndex);
        if (recorderIndex >= 0) {
            recording.meterRemoved(target, meterIndex, recorderIndex);
            recorderIndexes[meterIndex] = REMOVED;
        }
    }

    private int recorderIndex(int meterIndex) {
        return meterIndex < recorderIndexes.length ? recorderIndexes[meterIndex] : NOT_ADDED;
    }
}
